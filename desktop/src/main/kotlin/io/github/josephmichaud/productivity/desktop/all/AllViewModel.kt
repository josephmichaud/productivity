package io.github.josephmichaud.productivity.desktop.all

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.desktop.settings.LocalSettings
import io.github.josephmichaud.productivity.desktop.settings.Settings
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

enum class SortColumn { NAME, KEY, TYPE, STATUS, ESTIMATE }

data class TableSort(val column: SortColumn, val descending: Boolean = false)

/**
 * Sorts by [sort], or keeps the given order without one. Grouping and nesting keep this order among
 * siblings, so top-level tickets are sorted within their category and subtasks within their parent.
 * Types and statuses sort in workflow order, not alphabetically. Tickets without an estimate go last
 * either way, and ties keep key order.
 */
fun sortTickets(tickets: List<TicketResponse>, sort: TableSort?): List<TicketResponse> {
    if (sort == null) return tickets
    val byColumn: Comparator<TicketResponse> = when (sort.column) {
        SortColumn.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        SortColumn.KEY -> compareBy<TicketResponse> { it.category }.thenBy { ticketNumber(it) }
        SortColumn.TYPE -> compareBy { it.type }
        SortColumn.STATUS -> compareBy { it.status }
        SortColumn.ESTIMATE -> compareBy { it.estimateMinutes ?: 0 }
    }
    return tickets.sortedWith(
        compareBy<TicketResponse> { sort.column == SortColumn.ESTIMATE && it.estimateMinutes == null }
            .then(if (sort.descending) byColumn.reversed() else byColumn)
            .thenBy { it.category }
            .thenBy { ticketNumber(it) }
    )
}

/** The number in a key like "WORK-031", compared as a number so 1000 comes after 999. */
private fun ticketNumber(ticket: TicketResponse): Int = ticket.key.substringAfterLast('-').toIntOrNull() ?: 0

/**
 * Leaves out Done tickets, except a Done parent of a ticket that's still shown, so open subtasks
 * keep their place under it.
 */
fun withoutDone(tickets: List<TicketResponse>): List<TicketResponse> {
    val byKey = tickets.associateBy { it.key }
    val keep = mutableSetOf<String>()
    tickets.filter { it.status != TicketStatus.DONE }.forEach { open ->
        // The ticket and every listed ancestor; stops at one already kept (or a parent loop)
        var ticket: TicketResponse? = open
        while (ticket != null && keep.add(ticket.key)) ticket = ticket.parentKey?.let(byKey::get)
    }
    return tickets.filter { it.key in keep }
}

/** The keys that aren't under another one in [keys], given every ticket's parent. */
fun topmost(keys: Collection<String>, tickets: List<TicketResponse>): List<String> {
    val parentOf = tickets.associate { it.key to it.parentKey }
    val set = keys.toSet()
    return keys.filter { key -> generateSequence(parentOf[key]) { parentOf[it] }.none { it in set } }
}

data class AllState(
    val archived: Boolean = false,                 // the Archived view instead of All
    val sections: List<TicketGroup> = emptyList(), // every category with tickets shown
    val totalCount: Int = 0,                       // every ticket loaded, shown or not
    val sort: TableSort? = null,                   // null = key order
    val showDone: Boolean = false,
    val filtersOpen: Boolean = true,               // the filters panel on the right
    val selected: Set<String> = emptySet(),        // keys of the selected rows, all of them shown
    val updating: Set<String> = emptySet(),        // keys of tickets with a status change in flight
    val loading: Boolean = false,
    val error: String? = null,
) {
    val ticketCount: Int get() = sections.sumOf { it.rows.size }

    /** The tickets a right-click on [key] acts on: the selection if [key] is part of it, else just [key]. */
    fun menuTargets(key: String): List<TicketResponse> {
        val keys = if (key in selected) selected else setOf(key)
        return shownTickets.filter { it.key in keys }
    }

    /** Every shown ticket, top to bottom. */
    val shownTickets: List<TicketResponse> get() = sections.flatMap { it.tickets }
}

/**
 * Every ticket that isn't archived, by category, sortable by any column and with Done tickets
 * optional, with each ticket's status changeable. Rows can be selected like in File Explorer, and
 * archived. The filter choices are remembered between runs.
 *
 * With [archived], the same table lists the archived tickets instead, whatever their status, to
 * restore or delete for good.
 */
class AllViewModel(
    private val api: BufferApi = ApiClient.api,
    private val settings: Settings = LocalSettings,
    private val archived: Boolean = false,
) : ViewModel() {

    private val _state = MutableStateFlow(
        if (archived) AllState(archived = true, showDone = true, filtersOpen = false)
        else AllState(
            showDone = settings.getBoolean(SHOW_DONE, false),
            filtersOpen = settings.getBoolean(FILTERS_OPEN, true),
        )
    )
    val state: StateFlow<AllState> = _state.asStateFlow()

    // The last load, kept so sorting and filtering don't need the server
    private var tickets: List<TicketResponse> = emptyList()
    private var categoryNames: Map<String, String> = emptyMap()

    // Where a Shift-click range starts: the last row clicked without Shift
    private var anchor: String? = null

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val (tickets, categories) = coroutineScope {
                    val tickets = async { if (archived) api.listArchivedTickets() else api.listTickets(TicketStatus.entries) }
                    val categories = async { api.categories() }
                    tickets.await() to categories.await()
                }
                this@AllViewModel.tickets = tickets
                categoryNames = categories.associate { it.key to it.name }
                _state.update { it.withSections(sections(it.sort, it.showDone)).copy(totalCount = tickets.size, loading = false) }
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

    // --- archiving ---

    /** Archives the tickets; the server takes everything under them too. */
    fun archive(keys: Collection<String>) = forEach(keys, "archive", api::archiveTicket)

    /** Brings the tickets back, with everything under them and any archived parents. */
    fun restore(keys: Collection<String>) = forEach(keys, "restore", api::unarchiveTicket)

    /** Permanently deletes archived tickets and everything under them. */
    fun delete(keys: Collection<String>) = forEach(keys, "delete", api::deleteTicket)

    /**
     * Runs [action] on each of [keys] one at a time, then reloads. A ticket under another one in
     * [keys] is skipped, since acting on the parent covers it. Stops at the first network error.
     */
    private fun forEach(keys: Collection<String>, verb: String, action: suspend (String) -> Unit) {
        val targets = topmost(keys, tickets).filter { it !in _state.value.updating }
        if (targets.isEmpty()) return
        _state.update { it.copy(updating = it.updating + targets, error = null) }
        viewModelScope.launch {
            var error: String? = null
            for (key in targets) {
                try {
                    action(key)
                } catch (e: IOException) {
                    error = "Can't reach the server"
                    break // the rest would fail the same way
                } catch (e: HttpException) {
                    error = "Couldn't $verb $key (${e.code()})"
                }
            }
            _state.update { it.copy(updating = it.updating - targets.toSet()) }
            refresh()
            // After refresh(), which clears the error when it starts
            if (error != null) _state.update { it.copy(error = error) }
        }
    }

    // --- selecting rows, like File Explorer ---

    /** A plain click: just this row. */
    fun select(key: String) {
        anchor = key
        _state.update { it.copy(selected = setOf(key)) }
    }

    /** Ctrl+click: adds or removes this row. */
    fun toggleSelected(key: String) {
        anchor = key
        _state.update { it.copy(selected = if (key in it.selected) it.selected - key else it.selected + key) }
    }

    /** Shift+click: every shown row from the last plain or Ctrl click to this one. */
    fun selectRange(key: String) {
        val order = _state.value.shownTickets.map { it.key }
        val from = order.indexOf(anchor ?: key).takeIf { it >= 0 } ?: order.indexOf(key)
        val to = order.indexOf(key)
        if (to < 0) return
        _state.update { it.copy(selected = order.subList(minOf(from, to), maxOf(from, to) + 1).toSet()) }
    }

    /** A right-click on a row outside the selection selects just that row, like File Explorer. */
    fun selectForMenu(key: String) {
        if (key !in _state.value.selected) select(key)
    }

    fun clearSelection() {
        anchor = null
        _state.update { it.copy(selected = emptySet()) }
    }

    /** Clicking a column's heading sorts by it ascending, then descending, then back to key order. */
    fun sortBy(column: SortColumn) {
        _state.update {
            val sort = when {
                it.sort?.column != column -> TableSort(column)
                !it.sort.descending -> TableSort(column, descending = true)
                else -> null
            }
            it.copy(sort = sort, sections = sections(sort, it.showDone))
        }
    }

    fun setShowDone(show: Boolean) {
        if (archived) return // the Archived view always shows every status
        settings.putBoolean(SHOW_DONE, show)
        _state.update { it.withSections(sections(it.sort, show)).copy(showDone = show) }
    }

    fun toggleFilters() {
        if (archived) return // nothing to filter there yet
        val open = !_state.value.filtersOpen
        settings.putBoolean(FILTERS_OPEN, open)
        _state.update { it.copy(filtersOpen = open) }
    }

    /** New sections, dropping rows that are no longer shown from the selection. */
    private fun AllState.withSections(sections: List<TicketGroup>): AllState {
        val shown = sections.flatMap { it.tickets }.map { it.key }.toSet()
        return copy(sections = sections, selected = selected intersect shown)
    }

    private fun sections(sort: TableSort?, showDone: Boolean): List<TicketGroup> {
        val shown = if (showDone) tickets else withoutDone(tickets)
        return groupByCategory(sortTickets(shown, sort), categoryNames)
    }

    private fun ticket(key: String): TicketResponse? = tickets.firstOrNull { it.key == key }

    private companion object {
        // Settings keys
        const val SHOW_DONE = "all.showDone"
        const val FILTERS_OPEN = "all.filtersOpen"
    }
}
