package io.github.josephmichaud.productivity.desktop.all

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.desktop.tickets.TicketGroup
import io.github.josephmichaud.productivity.desktop.tickets.groupByCategory
import io.github.josephmichaud.productivity.shared.TicketStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

/**
 * The statuses a ticket can move to, the ones after [current] first, then wrapping around:
 * In Progress gives Done, Backlog, To-Do.
 */
fun nextStatuses(current: TicketStatus): List<TicketStatus> {
    val all = TicketStatus.entries
    return List(all.size - 1) { all[(current.ordinal + 1 + it) % all.size] }
}

data class AllState(
    val sections: List<TicketGroup> = emptyList(), // every category with tickets, Done included
    val updating: Set<String> = emptySet(),        // keys of tickets with a status change in flight
    val loading: Boolean = false,
    val error: String? = null,
) {
    val ticketCount: Int get() = sections.sumOf { it.rows.size }
}

/** Every ticket that isn't archived, whatever its status, by category, with each ticket's status changeable. */
class AllViewModel(private val api: BufferApi = ApiClient.api) : ViewModel() {

    private val _state = MutableStateFlow(AllState())
    val state: StateFlow<AllState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val (tickets, categories) = coroutineScope {
                    val tickets = async { api.listTickets(TicketStatus.entries) }
                    val categories = async { api.categories() }
                    tickets.await() to categories.await()
                }
                val categoryNames = categories.associate { it.key to it.name }
                _state.update { it.copy(sections = groupByCategory(tickets, categoryNames), loading = false) }
            } catch (e: IOException) {
                _state.update { it.copy(loading = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(loading = false, error = "Server error (${e.code()})") }
            }
        }
    }

    /** Changes a ticket's status on the server, then reloads so the table reflects it. */
    fun setStatus(key: String, status: TicketStatus) {
        if (key in _state.value.updating || ticket(key)?.status == status) return
        _state.update { it.copy(updating = it.updating + key, error = null) }
        viewModelScope.launch {
            try {
                api.updateStatus(key, UpdateStatusRequest(status))
                _state.update { it.copy(updating = it.updating - key) }
                refresh()
            } catch (e: IOException) {
                _state.update { it.copy(updating = it.updating - key, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(updating = it.updating - key, error = "Couldn't update $key (${e.code()})") }
            }
        }
    }

    private fun ticket(key: String): TicketResponse? =
        _state.value.sections.flatMap { it.tickets }.firstOrNull { it.key == key }
}
