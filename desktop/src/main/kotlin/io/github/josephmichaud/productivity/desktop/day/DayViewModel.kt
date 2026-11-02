package io.github.josephmichaud.productivity.desktop.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.shared.Nested
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.nestUnderParents
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalDate

/** One category's tickets, for a section of a list, each under its parent when that's listed too. */
data class TicketGroup(val categoryName: String, val rows: List<Nested<TicketResponse>>) {
    val tickets: List<TicketResponse> get() = rows.map { it.item }
}

data class DayState(
    val date: LocalDate,
    val picks: List<TicketGroup> = emptyList(),   // today's plan
    val upNext: List<TicketGroup> = emptyList(),  // To-Do and In Progress, minus today's picks
    val backlog: List<TicketGroup> = emptyList(), // Backlog, minus today's picks
    val updating: Set<String> = emptySet(),       // keys of tickets with a status change in flight
    val loading: Boolean = false,
    val error: String? = null,
)

/** Today's picks, the To-Do and In Progress pool as "up next", and the Backlog, with each ticket's status changeable. */
class DayViewModel(
    private val api: BufferApi = ApiClient.api,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private val _state = MutableStateFlow(DayState(date = today()))
    val state: StateFlow<DayState> = _state.asStateFlow()

    init {
        refresh()
    }

    /** Reloads everything, also picking up a new day if the date changed since opening. */
    fun refresh() {
        val date = today()
        _state.update { it.copy(date = date, loading = true, error = null) }
        viewModelScope.launch {
            try {
                val (plan, open, categories) = coroutineScope {
                    val plan = async { api.getPlan(date.toString()) }
                    val open = async { api.listTickets(listOf(TicketStatus.BACKLOG, TicketStatus.TODO, TicketStatus.IN_PROGRESS)) }
                    val categories = async { api.categories() }
                    Triple(plan.await(), open.await(), categories.await())
                }
                val picks = plan.map { it.ticket }
                val pickedKeys = picks.map { it.key }.toSet()
                val categoryNames = categories.associate { it.key to it.name }
                val (backlog, upNext) = open.filter { it.key !in pickedKeys }.partition { it.status == TicketStatus.BACKLOG }

                _state.update {
                    it.copy(
                        picks = groupByCategory(picks, categoryNames),
                        upNext = groupByCategory(upNext, categoryNames),
                        backlog = groupByCategory(backlog, categoryNames),
                        loading = false,
                    )
                }
            } catch (e: IOException) {
                _state.update { it.copy(loading = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(loading = false, error = "Server error (${e.code()})") }
            }
        }
    }

    /** Changes a ticket's status on the server, then reloads so both lists reflect it. */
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
        _state.value.let { it.picks + it.upNext + it.backlog }.flatMap { it.tickets }.firstOrNull { it.key == key }

    /** Sections by category name, keeping the server's ticket order within each apart from nesting. */
    private fun groupByCategory(tickets: List<TicketResponse>, categoryNames: Map<String, String>): List<TicketGroup> =
        tickets
            .groupBy { it.category }
            .map { (category, list) ->
                TicketGroup(categoryNames[category] ?: category, nestUnderParents(list, TicketResponse::key, TicketResponse::parentKey))
            }
            .sortedBy { it.categoryName }
}
