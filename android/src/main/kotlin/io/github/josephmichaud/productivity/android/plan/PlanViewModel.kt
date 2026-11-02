package io.github.josephmichaud.productivity.android.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.android.api.ApiClient
import io.github.josephmichaud.productivity.android.api.BufferApi
import io.github.josephmichaud.productivity.android.api.TicketResponse
import io.github.josephmichaud.productivity.android.api.UpdatePlanRequest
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

enum class PlanDay { TODAY, TOMORROW }

/** One category's tickets, for a section of the list, each under its parent when that's listed too. */
data class TicketGroup(val categoryName: String, val rows: List<Nested<TicketResponse>>) {
    val tickets: List<TicketResponse> get() = rows.map { it.item }
}

data class PlanState(
    val day: PlanDay = PlanDay.TOMORROW,
    val date: LocalDate,
    val groups: List<TicketGroup> = emptyList(),  // To-Do and In Progress, plus the day's picks
    val backlog: List<TicketGroup> = emptyList(), // Backlog, minus the day's picks
    val selected: Set<String> = emptySet(), // ticked ticket keys
    val saved: Set<String> = emptySet(),    // keys the server has for this day
    val loading: Boolean = false,
    val saving: Boolean = false,
    val message: String? = null,
    val error: String? = null,
) {
    val hasChanges: Boolean get() = selected != saved

    val selectedEstimateMinutes: Int
        get() = (groups + backlog).flatMap { it.tickets }.filter { it.key in selected }.sumOf { it.estimateMinutes ?: 0 }
}

/**
 * Pick the tickets for a day and save them in one go. Shows every To-Do and In Progress ticket,
 * plus anything already picked for the day, so a pick can always be unticked, with the Backlog
 * below to pick from too. Picking doesn't change a ticket's status.
 */
class PlanViewModel(
    private val api: BufferApi = ApiClient.api,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private val _state = MutableStateFlow(PlanState(date = dateFor(PlanDay.TOMORROW)))
    val state: StateFlow<PlanState> = _state.asStateFlow()

    init {
        load()
    }

    fun selectDay(day: PlanDay) {
        if (day == _state.value.day) return
        // Unsaved ticks belong to the other day, so they're dropped
        _state.update { PlanState(day = day, date = dateFor(day)) }
        load()
    }

    fun toggle(key: String) = _state.update {
        val selected = if (key in it.selected) it.selected - key else it.selected + key
        it.copy(selected = selected, message = null)
    }

    /** Reloads from the server, keeping any unsaved ticks. */
    fun refresh() = load()

    fun save() {
        val current = _state.value
        if (!current.hasChanges || current.saving) return
        _state.update { it.copy(saving = true, message = null, error = null) }
        viewModelScope.launch {
            try {
                val entries = api.replacePlan(current.date.toString(), UpdatePlanRequest(current.selected.toList()))
                val saved = entries.map { it.ticket.key }.toSet()
                _state.update { it.copy(saved = saved, selected = saved, saving = false, message = "Plan saved") }
            } catch (e: IOException) {
                _state.update { it.copy(saving = false, error = "Can't reach the server") } // ticks are kept
            } catch (e: HttpException) {
                _state.update { it.copy(saving = false, error = "Server error (${e.code()})") }
            }
        }
    }

    private fun load() {
        val date = _state.value.date
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val (open, plan, categories) = coroutineScope {
                    val open = async { api.listTickets(listOf(TicketStatus.BACKLOG, TicketStatus.TODO, TicketStatus.IN_PROGRESS)) }
                    val plan = async { api.getPlan(date.toString()) }
                    val categories = async { api.categories() }
                    Triple(open.await(), plan.await(), categories.await())
                }
                val picked = plan.map { it.ticket }
                val pickedKeys = picked.map { it.key }.toSet()
                val categoryNames = categories.associate { it.key to it.name }
                val (backlog, pool) = open.partition { it.status == TicketStatus.BACKLOG }

                // Picked tickets come first so they win over pool duplicates; distinct by key
                val tickets = (picked + pool).distinctBy { it.key }

                _state.update {
                    if (it.date != date) return@update it // the day changed while loading
                    it.copy(
                        groups = groupByCategory(tickets, categoryNames),
                        backlog = groupByCategory(backlog.filter { ticket -> ticket.key !in pickedKeys }, categoryNames),
                        saved = pickedKeys,
                        selected = if (it.hasChanges) it.selected else pickedKeys,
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

    private fun groupByCategory(tickets: List<TicketResponse>, categoryNames: Map<String, String>): List<TicketGroup> =
        tickets
            .groupBy { it.category }
            .map { (category, list) ->
                val rows = nestUnderParents(list.sortedBy(::ticketNumber), TicketResponse::key, TicketResponse::parentKey)
                TicketGroup(categoryNames[category] ?: category, rows)
            }
            .sortedBy { it.categoryName }

    private fun dateFor(day: PlanDay): LocalDate = when (day) {
        PlanDay.TODAY -> today()
        PlanDay.TOMORROW -> today().plusDays(1)
    }

    private fun ticketNumber(ticket: TicketResponse): Int = ticket.key.substringAfterLast('-').toIntOrNull() ?: 0
}
