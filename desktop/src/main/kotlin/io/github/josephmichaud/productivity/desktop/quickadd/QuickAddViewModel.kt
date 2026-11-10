package io.github.josephmichaud.productivity.desktop.quickadd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import retrofit2.HttpException
import java.io.IOException

/** The usual type one level down: Project to Epic, Epic to Story, anything else to Subtask. */
fun childType(parentType: TicketType): TicketType = when (parentType) {
    TicketType.PROJECT -> TicketType.EPIC
    TicketType.EPIC -> TicketType.STORY
    else -> TicketType.SUBTASK
}

/**
 * The PATCH body for changing [original] to these values: only the fields that differ, with null
 * clearing a description or estimate. Empty when nothing changed.
 */
fun ticketChanges(
    original: TicketResponse,
    name: String,
    type: TicketType,
    status: TicketStatus,
    description: String?,
    estimateMinutes: Int?,
): JsonObject = buildJsonObject {
    if (name != original.name) put("name", name)
    if (type != original.type) put("type", type.name)
    if (status != original.status) put("status", status.name)
    if (description != original.description) put("description", description)
    if (estimateMinutes != original.estimateMinutes) put("estimateMinutes", estimateMinutes)
}

data class QuickAddState(
    // Cleared after each ticket
    val text: String = "",
    val description: String = "",
    val estimateText: String = "",

    // Kept between tickets, for adding several of the same kind in a row
    val categoryKey: String = "INBOX",
    val type: TicketType = TicketType.TASK,
    val status: TicketStatus = TicketStatus.BACKLOG,
    val showDetails: Boolean = false,

    val parent: TicketResponse? = null,  // new tickets go under it, in its category
    val editing: TicketResponse? = null, // changing this ticket instead of adding
    val saved: Boolean = false,          // the edit went through, so the form can close

    val categories: List<CategoryResponse> = listOf(CategoryResponse("INBOX", "Inbox")),
    val added: List<TicketResponse> = emptyList(), // newest first
    val saving: Boolean = false,
    val error: String? = null,
)

/**
 * Adds tickets one after another, either anywhere (starting in [categoryKey], if given) or all under
 * one [parent]. Given [editing] instead, the same form changes that ticket and is done after one save.
 */
class QuickAddViewModel(
    private val api: BufferApi = ApiClient.api,
    parent: TicketResponse? = null,
    editing: TicketResponse? = null,
    categoryKey: String? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(
        when {
            editing != null -> QuickAddState(
                text = editing.name,
                description = editing.description.orEmpty(),
                estimateText = editing.estimateMinutes?.toString().orEmpty(),
                categoryKey = editing.category,
                type = editing.type,
                status = editing.status,
                showDetails = true, // the description and estimate are part of what's being edited
                editing = editing,
            )
            parent != null -> QuickAddState(parent = parent, categoryKey = parent.category, type = childType(parent.type))
            categoryKey != null -> QuickAddState(categoryKey = categoryKey)
            else -> QuickAddState()
        }
    )
    val state: StateFlow<QuickAddState> = _state.asStateFlow()

    init {
        loadCategories()
    }

    fun onTextChange(text: String) = _state.update { it.copy(text = text, error = null) }
    fun onDescriptionChange(description: String) = _state.update { it.copy(description = description) }
    fun onEstimateChange(estimate: String) = _state.update { it.copy(estimateText = estimate.filter(Char::isDigit), error = null) }
    fun onCategoryChange(categoryKey: String) = _state.update { it.copy(categoryKey = categoryKey) }
    fun onTypeChange(type: TicketType) = _state.update { it.copy(type = type) }
    fun onStatusChange(status: TicketStatus) = _state.update { it.copy(status = status) }
    fun toggleDetails() = _state.update { it.copy(showDetails = !it.showDetails) }

    /**
     * Adding: creates a ticket from the current fields, then clears the per-ticket ones for the next.
     * Editing: sends whatever changed, then marks the form saved.
     */
    fun submit() {
        val current = _state.value
        val name = current.text.trim()
        if (name.isEmpty() || current.saving) return
        val estimate = current.estimateText.takeIf { it.isNotEmpty() }?.toIntOrNull()
        if (current.estimateText.isNotEmpty() && estimate == null) {
            _state.update { it.copy(error = "Estimate is too large") }
            return
        }
        current.editing?.let { original ->
            save(original, ticketChanges(original, name, current.type, current.status, current.description.trim().takeIf { it.isNotEmpty() }, estimate))
            return
        }

        val request = CreateTicketRequest(
            name = name,
            category = current.categoryKey,
            type = current.type,
            status = current.status,
            description = current.description.trim().takeIf { it.isNotEmpty() },
            estimateMinutes = estimate,
            parentKey = current.parent?.key,
        )
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val ticket = api.createTicket(request)
                _state.update {
                    // The server can take a while to wake up, so the next name may already be typed
                    val text = if (it.text == current.text) "" else it.text
                    it.copy(text = text, description = "", estimateText = "", added = listOf(ticket) + it.added, saving = false)
                }
            } catch (e: IOException) {
                // Keep everything typed, so nothing is lost
                _state.update { it.copy(saving = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(saving = false, error = "Server error (${e.code()})") }
            }
        }
    }

    private fun save(original: TicketResponse, changes: JsonObject) {
        if (changes.isEmpty()) {
            _state.update { it.copy(saved = true) }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                api.updateTicket(original.key, changes)
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: IOException) {
                _state.update { it.copy(saving = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(saving = false, error = "Couldn't save ${original.key} (${e.code()})") }
            }
        }
    }

    private fun loadCategories() {
        viewModelScope.launch {
            try {
                val categories = api.categories()
                if (categories.isNotEmpty()) _state.update { it.copy(categories = categories) }
            } catch (e: IOException) {
                _state.update { it.copy(error = "Can't reach the server") } // Inbox still works once it's back
            } catch (e: HttpException) {
                _state.update { it.copy(error = "Couldn't load categories (${e.code()})") }
            }
        }
    }
}
