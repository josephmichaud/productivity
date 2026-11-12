package io.github.josephmichaud.productivity.desktop.quickadd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.LogTimeRequest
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

/** The usual type one level down: Epic to Task, anything else to Subtask. */
fun childType(parentType: TicketType): TicketType = when (parentType) {
    TicketType.EPIC -> TicketType.TASK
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

/**
 * Reads time worked as minutes: "1h 30m", "1.5h", "90m", or a plain number of minutes like "45".
 * A leading "-" takes time off, to correct a mistake. Null when it can't be read or comes to nothing.
 */
fun parseDuration(text: String): Int? {
    val compact = text.lowercase().filterNot(Char::isWhitespace)
    val negative = compact.startsWith("-")
    val body = compact.removePrefix("-")
    val minutes = body.toIntOrNull() ?: run {
        val match = DURATION.matchEntire(body) ?: return null
        val (hours, mins) = match.destructured
        if (hours.isEmpty() && mins.isEmpty()) return null
        Math.round((hours.toDoubleOrNull() ?: 0.0) * 60).toInt() + (mins.toIntOrNull() ?: 0)
    }
    if (minutes <= 0) return null
    return if (negative) -minutes else minutes
}

private val DURATION = Regex("""(?:(\d+(?:\.\d+)?)h)?(?:(\d+)m)?""")

data class QuickAddState(
    val text: String = "",
    val description: String = "",
    val estimateText: String = "",
    val timeText: String = "", // editing only: time worked to add to the total
    val categoryKey: String = "INBOX",
    val type: TicketType = TicketType.TASK,
    val status: TicketStatus = TicketStatus.BACKLOG,
    val showDetails: Boolean = false,

    val parent: TicketResponse? = null,  // new tickets go under it, in its category
    val editing: TicketResponse? = null, // changing this ticket instead of adding
    val saved: Boolean = false,          // the add or edit went through, so the form can close

    val categories: List<CategoryResponse> = listOf(CategoryResponse("INBOX", "Inbox")),
    val saving: Boolean = false,
    val error: String? = null,
)

/**
 * Adds a ticket, either anywhere (starting in [categoryKey], if given) or under [parent]. Given
 * [editing] instead, the same form changes that ticket. Either way it's done after one save.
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
    fun onTimeChange(time: String) = _state.update { it.copy(timeText = time, error = null) }
    fun onCategoryChange(categoryKey: String) = _state.update { it.copy(categoryKey = categoryKey) }
    fun onTypeChange(type: TicketType) = _state.update { it.copy(type = type) }
    fun onStatusChange(status: TicketStatus) = _state.update { it.copy(status = status) }
    fun toggleDetails() = _state.update { it.copy(showDetails = !it.showDetails) }

    /** Adding creates a ticket from the fields; editing sends whatever changed. Then the form is saved. */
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
            val time = current.timeText.takeIf { it.isNotBlank() }?.let { text ->
                parseDuration(text) ?: return _state.update { it.copy(error = "Time worked should look like 1h 30m, 1.5h or 45") }
            }
            val changes = ticketChanges(original, name, current.type, current.status, current.description.trim().takeIf { it.isNotEmpty() }, estimate)
            save(original, changes, time)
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
                api.createTicket(request)
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: IOException) {
                // Keep everything typed, so nothing is lost
                _state.update { it.copy(saving = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(saving = false, error = "Server error (${e.code()})") }
            }
        }
    }

    /** Sends the edits, then the time worked, if either; after a failure, Save sends whatever's left. */
    private fun save(original: TicketResponse, changes: JsonObject, minutesWorked: Int?) {
        if (changes.isEmpty() && minutesWorked == null) {
            _state.update { it.copy(saved = true) }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                if (changes.isNotEmpty()) api.updateTicket(original.key, changes)
                if (minutesWorked != null) {
                    api.logTime(original.key, LogTimeRequest(minutesWorked))
                    _state.update { it.copy(timeText = "") } // logged, so trying again won't log it twice
                }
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
