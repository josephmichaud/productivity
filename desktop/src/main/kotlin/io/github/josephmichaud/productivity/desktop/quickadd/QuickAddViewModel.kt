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
import retrofit2.HttpException
import java.io.IOException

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

    val categories: List<CategoryResponse> = listOf(CategoryResponse("INBOX", "Inbox")),
    val added: List<TicketResponse> = emptyList(), // newest first
    val saving: Boolean = false,
    val error: String? = null,
)

class QuickAddViewModel(private val api: BufferApi = ApiClient.api) : ViewModel() {

    private val _state = MutableStateFlow(QuickAddState())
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

    /** Creates a ticket from the current fields, then clears the per-ticket ones for the next. */
    fun submit() {
        val current = _state.value
        val name = current.text.trim()
        if (name.isEmpty() || current.saving) return
        val estimate = current.estimateText.takeIf { it.isNotEmpty() }?.toIntOrNull()
        if (current.estimateText.isNotEmpty() && estimate == null) {
            _state.update { it.copy(error = "Estimate is too large") }
            return
        }

        val request = CreateTicketRequest(
            name = name,
            category = current.categoryKey,
            type = current.type,
            status = current.status,
            description = current.description.trim().takeIf { it.isNotEmpty() },
            estimateMinutes = estimate,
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
