package io.github.josephmichaud.productivity.android.quickadd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.android.api.ApiClient
import io.github.josephmichaud.productivity.android.api.BufferApi
import io.github.josephmichaud.productivity.android.api.CreateTicketRequest
import io.github.josephmichaud.productivity.android.api.TicketResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

data class QuickAddState(
    val text: String = "",
    val added: List<TicketResponse> = emptyList(), // newest first
    val saving: Boolean = false,
    val error: String? = null,
)

class QuickAddViewModel(private val api: BufferApi = ApiClient.api) : ViewModel() {

    private val _state = MutableStateFlow(QuickAddState())
    val state: StateFlow<QuickAddState> = _state.asStateFlow()

    fun onTextChange(text: String) {
        _state.update { it.copy(text = text, error = null) }
    }

    /** Creates a ticket from the current text, then clears the field for the next one. */
    fun submit() {
        val name = _state.value.text.trim()
        if (name.isEmpty() || _state.value.saving) return

        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val ticket = api.createTicket(CreateTicketRequest(name))
                _state.update { it.copy(text = "", added = listOf(ticket) + it.added, saving = false) }
            } catch (e: IOException) {
                // Keep the text, so nothing typed is lost
                _state.update { it.copy(saving = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(saving = false, error = "Server error (${e.code()})") }
            }
        }
    }
}
