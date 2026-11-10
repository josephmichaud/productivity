package io.github.josephmichaud.productivity.desktop.all

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.desktop.cache.CachedTickets
import io.github.josephmichaud.productivity.desktop.cache.FileTicketCache
import io.github.josephmichaud.productivity.desktop.cache.TicketCache
import io.github.josephmichaud.productivity.desktop.settings.LocalSettings
import io.github.josephmichaud.productivity.desktop.settings.Settings
import io.github.josephmichaud.productivity.desktop.tickets.TicketGroup
import io.github.josephmichaud.productivity.desktop.tickets.groupByCategory
import io.github.josephmichaud.productivity.shared.Nested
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

/** How many of a parent's direct children are Done, out of how many it has. */
data class ChildProgress(val done: Int, val total: Int)

/**
 * Each parent's progress, counted over every ticket loaded, so filters and collapsing don't change
 * it. Tickets without children aren't in the map.
 */
fun childProgress(tickets: List<TicketResponse>): Map<String, ChildProgress> =
    tickets.filter { it.parentKey != null }
        .groupBy { it.parentKey!! }
        .mapValues { (_, children) -> ChildProgress(children.count { it.status == TicketStatus.DONE }, children.size) }

/**
 * Parents whose children are all still in Backlog. Nothing under them is being worked on, so they
 * start out collapsed to keep the table short.
 */
fun backlogOnlyParents(tickets: List<TicketResponse>): Set<String> =
    tickets.filter { it.parentKey != null }
        .groupBy { it.parentKey!! }
        .filterValues { children -> children.all { it.status == TicketStatus.BACKLOG } }
        .keys

/**
 * Ready-made status filters, shown under All in the sidebar. Active is the work at hand: To-Do and
 * In Progress together.
 */
enum class StatusView(val label: String, val shown: Set<TicketStatus>) {
    BACKLOG("Backlog", setOf(TicketStatus.BACKLOG)),
    ACTIVE("Active", setOf(TicketStatus.TODO, TicketStatus.IN_PROGRESS)),
    DONE("Done", setOf(TicketStatus.DONE)),
    ;

    val hidden: Set<TicketStatus> get() = TicketStatus.entries.toSet() - shown
}

/**
 * What's collapsed: a default worked out on each load, which a click on the arrow overrides either
 * way. The overrides last while the app is open.
 */
private class Collapsing {
    var byDefault: Set<String> = emptySet()
    private var collapsedByUser: Set<String> = emptySet()
    private var expandedByUser: Set<String> = emptySet()

    val collapsed: Set<String> get() = byDefault - expandedByUser + collapsedByUser

    fun toggle(key: String) {
        if (key in collapsed) {
            collapsedByUser -= key
            expandedByUser += key
        } else {
            expandedByUser -= key
            collapsedByUser += key
        }
    }
}

/** Saved as status names, e.g. "DONE,BACKLOG"; anything unknown is skipped. */
fun encodeStatuses(statuses: Set<TicketStatus>): String = statuses.joinToString(",") { it.name }

fun decodeStatuses(text: String): Set<TicketStatus> =
    text.split(",").mapNotNull { name -> TicketStatus.entries.firstOrNull { it.name == name } }.toSet()

/**
 * Leaves out the tickets [shows] turns down, except a parent of a ticket that's still shown, so
 * that ticket keeps its place under it.
 */
fun filterKeepingParents(tickets: List<TicketResponse>, shows: (TicketResponse) -> Boolean): List<TicketResponse> {
    val byKey = tickets.associateBy { it.key }
    val keep = mutableSetOf<String>()
    tickets.filter(shows).forEach { open ->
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

/** A row the table shows: a ticket, how deep it's nested, and whether it has rows under it to collapse. */
data class VisibleRow(val ticket: TicketResponse, val depth: Int, val hasChildren: Boolean, val collapsed: Boolean)

/**
 * The rows of a nested list that aren't under a collapsed one. A row has children when the next
 * row is nested deeper, which nestUnderParents guarantees for a parent in the list.
 */
fun visibleRows(rows: List<Nested<TicketResponse>>, collapsed: Set<String>): List<VisibleRow> {
    val visible = mutableListOf<VisibleRow>()
    var hiddenBelow: Int? = null // rows deeper than this are under a collapsed row
    rows.forEachIndexed { index, (ticket, depth) ->
        if (hiddenBelow != null && depth > hiddenBelow) return@forEachIndexed
        hiddenBelow = null
        val hasChildren = rows.getOrNull(index + 1)?.let { it.depth > depth } == true
        val isCollapsed = hasChildren && ticket.key in collapsed
        visible += VisibleRow(ticket, depth, hasChildren, isCollapsed)
        if (isCollapsed) hiddenBelow = depth
    }
    return visible
}

data class AllState(
    val archived: Boolean = false,                 // the Archived view instead of All
    val sections: List<TicketGroup> = emptyList(), // every category with tickets shown
    val totalCount: Int = 0,                       // every ticket loaded, shown or not
    val sort: TableSort? = null,                   // null = key order
    val hiddenStatuses: Set<TicketStatus> = emptySet(), // the filter: these statuses' tickets aren't shown
    val progress: Map<String, ChildProgress> = emptyMap(), // by parent key
    val filtersOpen: Boolean = true,               // the filters panel on the right
    val collapsedCategories: Set<String> = emptySet(), // category names
    val collapsedTickets: Set<String> = emptySet(),    // keys of parents whose children are hidden
    val selected: Set<String> = emptySet(),        // keys of the selected rows, all of them shown
    val cursor: String? = null,                    // the row the arrow keys move from: the last one clicked or moved to
    val updating: Set<String> = emptySet(),        // keys of tickets with a status change in flight
    val loading: Boolean = false,
    val error: String? = null,
    val savedAt: Long? = null, // set while the table shows the saved copy, not the server's answer (epoch ms)
) {
    val ticketCount: Int get() = sections.sumOf { it.rows.size }

    /** The tickets a right-click on [key] acts on: the selection if [key] is part of it, else just [key]. */
    fun menuTargets(key: String): List<TicketResponse> {
        val keys = if (key in selected) selected else setOf(key)
        return shownTickets.filter { it.key in keys }
    }

    /** The section's rows that aren't collapsed away, or none when the whole category is collapsed. */
    fun visibleRows(section: TicketGroup): List<VisibleRow> =
        if (section.categoryName in collapsedCategories) emptyList() else visibleRows(section.rows, collapsedTickets)

    /** Every shown ticket, top to bottom, leaving out collapsed ones. */
    val shownTickets: List<TicketResponse> get() = allVisibleRows.map { it.ticket }

    /** The sidebar view the filter matches, if any; otherwise the filter is All or a mix of its own. */
    val view: StatusView? get() = StatusView.entries.firstOrNull { it.hidden == hiddenStatuses }

    /** Every shown row, top to bottom, across categories. */
    val allVisibleRows: List<VisibleRow> get() = sections.flatMap { visibleRows(it) }

    /** The ticket at the cursor, e.g. for Enter to open. */
    val cursorTicket: TicketResponse? get() = cursor?.let { key -> shownTickets.firstOrNull { it.key == key } }
}

/**
 * Every ticket that isn't archived, by category, sortable by any column and filterable by status,
 * with each ticket's status changeable. Rows can be selected like in File Explorer, and archived.
 * The filter choices are remembered between runs.
 *
 * With [archived], the same table lists the archived tickets instead, to restore or delete for
 * good. It keeps its own filters.
 */
class AllViewModel(
    private val api: BufferApi = ApiClient.api,
    private val settings: Settings = LocalSettings,
    private val archived: Boolean = false,
    private val cache: TicketCache = FileTicketCache.forCurrentServer,
) : ViewModel() {

    private val _state = MutableStateFlow(
        AllState(
            archived = archived,
            hiddenStatuses = savedHiddenStatuses(),
            filtersOpen = settings.getBoolean(settingKey("filtersOpen"), true),
        )
    )
    val state: StateFlow<AllState> = _state.asStateFlow()

    // The last load, kept so sorting and filtering don't need the server
    private var tickets: List<TicketResponse> = emptyList()
    private var categoryNames: Map<String, String> = emptyMap()

    // Where a Shift-click range starts: the last row clicked without Shift
    private var anchor: String? = null

    // In All, parents start collapsed when their children are all in Backlog. Archived is for looking
    // things up, so everything there starts collapsed, categories included.
    private val ticketCollapsing = Collapsing()   // by ticket key
    private val categoryCollapsing = Collapsing() // by category name

    private val cacheName = if (archived) "archived" else "all"

    init {
        // The saved copy shows straight away, so opening doesn't wait on the server, which can take
        // about 15 seconds to wake up; the server's answer then replaces it
        cache.load(cacheName)?.let { saved ->
            show(saved.tickets, saved.categories)
            _state.update { it.copy(savedAt = saved.savedAt) }
        }
        refresh()
    }

    /** Loads from the server. If it can't be reached, whatever is showing (e.g. the saved copy) stays. */
    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val (tickets, categories) = coroutineScope {
                    val tickets = async { if (archived) api.listArchivedTickets() else api.listTickets(TicketStatus.entries) }
                    val categories = async { api.categories() }
                    tickets.await() to categories.await()
                }
                show(tickets, categories)
                _state.update { it.copy(loading = false, savedAt = null) }
                cache.save(cacheName, CachedTickets(System.currentTimeMillis(), tickets, categories))
            } catch (e: IOException) {
                _state.update { it.copy(loading = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(loading = false, error = "Server error (${e.code()})") }
            }
        }
    }

    /** Puts a set of tickets in the table, from the server or the saved copy. */
    private fun show(tickets: List<TicketResponse>, categories: List<CategoryResponse>) {
        this.tickets = tickets
        categoryNames = categories.associate { it.key to it.name }
        ticketCollapsing.byDefault = if (archived) tickets.mapNotNull { it.parentKey }.toSet() else backlogOnlyParents(tickets)
        categoryCollapsing.byDefault = if (archived) tickets.map { categoryNames[it.category] ?: it.category }.toSet() else emptySet()
        _state.update {
            it.copy(collapsedTickets = ticketCollapsing.collapsed, collapsedCategories = categoryCollapsing.collapsed)
                .withSections(sections(it.sort, it.hiddenStatuses))
                .copy(totalCount = tickets.size, progress = childProgress(tickets))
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
        _state.update { it.copy(selected = setOf(key), cursor = key) }
    }

    /** Ctrl+click: adds or removes this row. */
    fun toggleSelected(key: String) {
        anchor = key
        _state.update { it.copy(selected = if (key in it.selected) it.selected - key else it.selected + key, cursor = key) }
    }

    /** Shift+click: every shown row from the last plain or Ctrl click to this one. */
    fun selectRange(key: String) {
        val order = _state.value.shownTickets.map { it.key }
        val from = order.indexOf(anchor ?: key).takeIf { it >= 0 } ?: order.indexOf(key)
        val to = order.indexOf(key)
        if (to < 0) return
        _state.update { it.copy(selected = order.subList(minOf(from, to), maxOf(from, to) + 1).toSet(), cursor = key) }
    }

    // --- the arrow keys, like a tree in File Explorer ---

    /**
     * Up/Down: moves the cursor [by] rows and selects just that row, or with [extend] (Shift) grows
     * the selection from where it started. With no cursor yet, Down starts at the top and Up at the bottom.
     */
    fun moveCursor(by: Int, extend: Boolean = false) {
        val rows = _state.value.allVisibleRows
        if (rows.isEmpty()) return
        val current = rows.indexOfFirst { it.ticket.key == _state.value.cursor }
        val target = if (current < 0) (if (by > 0) 0 else rows.lastIndex) else (current + by).coerceIn(0, rows.lastIndex)
        moveCursorTo(rows[target].ticket.key, extend)
    }

    /** Home/End: the first or last shown row. */
    fun moveCursorToEnd(last: Boolean, extend: Boolean = false) {
        val rows = _state.value.allVisibleRows
        if (rows.isEmpty()) return
        moveCursorTo((if (last) rows.last() else rows.first()).ticket.key, extend)
    }

    /** Right: expands a collapsed parent, or steps into an open one's first child. */
    fun expandOrEnter() {
        val row = cursorRow() ?: return
        when {
            row.collapsed -> toggleTicket(row.ticket.key)
            row.hasChildren -> moveCursor(1)
        }
    }

    /** Left: collapses an open parent, or steps out to the row's parent. */
    fun collapseOrLeave() {
        val row = cursorRow() ?: return
        if (row.hasChildren && !row.collapsed) return toggleTicket(row.ticket.key)
        val parent = row.ticket.parentKey?.takeIf { key -> _state.value.shownTickets.any { it.key == key } } ?: return
        moveCursorTo(parent, extend = false)
    }

    private fun moveCursorTo(key: String, extend: Boolean) = if (extend) selectRange(key) else select(key)

    private fun cursorRow(): VisibleRow? = _state.value.let { state -> state.allVisibleRows.firstOrNull { it.ticket.key == state.cursor } }

    /** A right-click on a row outside the selection selects just that row, like File Explorer. */
    fun selectForMenu(key: String) {
        if (key !in _state.value.selected) select(key)
    }

    // --- collapsing ---

    fun toggleCategory(name: String) {
        categoryCollapsing.toggle(name)
        _state.update { it.copy(collapsedCategories = categoryCollapsing.collapsed).withVisibleSelection() }
    }

    /** Collapses or expands the rows under a ticket. */
    fun toggleTicket(key: String) {
        ticketCollapsing.toggle(key)
        _state.update { it.copy(collapsedTickets = ticketCollapsing.collapsed).withVisibleSelection() }
    }

    fun clearSelection() {
        anchor = null
        _state.update { it.copy(selected = emptySet(), cursor = null) }
    }

    /** Clicking a column's heading sorts by it ascending, then descending, then back to key order. */
    fun sortBy(column: SortColumn) {
        _state.update {
            val sort = when {
                it.sort?.column != column -> TableSort(column)
                !it.sort.descending -> TableSort(column, descending = true)
                else -> null
            }
            it.copy(sort = sort, sections = sections(sort, it.hiddenStatuses))
        }
    }

    // --- filtering by status: a ticked status is shown ---

    /** Ticks or unticks a status: shows or hides its tickets. */
    fun toggleStatusShown(status: TicketStatus) {
        val hidden = _state.value.hiddenStatuses
        setHiddenStatuses(if (status in hidden) hidden - status else hidden + status)
    }

    /** Shows just this status's tickets. */
    fun showOnly(status: TicketStatus) = setHiddenStatuses(TicketStatus.entries.toSet() - status)

    /** Switches the filter to one of the sidebar's views. */
    fun showView(view: StatusView) = setHiddenStatuses(view.hidden)

    fun showAllStatuses() = setHiddenStatuses(emptySet())

    private fun setHiddenStatuses(hidden: Set<TicketStatus>) {
        settings.putString(settingKey("hiddenStatuses"), encodeStatuses(hidden))
        _state.update { it.withSections(sections(it.sort, hidden)).copy(hiddenStatuses = hidden) }
    }

    fun toggleFilters() {
        val open = !_state.value.filtersOpen
        settings.putBoolean(settingKey("filtersOpen"), open)
        _state.update { it.copy(filtersOpen = open) }
    }

    /**
     * The statuses hidden last time. At first All hides Done and Archived hides nothing; All's old
     * Show Done checkbox, from before this filter, carries over.
     */
    private fun savedHiddenStatuses(): Set<TicketStatus> {
        settings.getString(settingKey("hiddenStatuses"))?.let { return decodeStatuses(it) }
        val showDone = archived || settings.getBoolean("all.showDone", false)
        return if (showDone) emptySet() else setOf(TicketStatus.DONE)
    }

    /** All and Archived each remember their own filters. */
    private fun settingKey(name: String) = (if (archived) "archived." else "all.") + name

    /** New sections, dropping rows that are no longer shown from the selection. */
    private fun AllState.withSections(sections: List<TicketGroup>): AllState = copy(sections = sections).withVisibleSelection()

    /** Rows hidden by a filter or a collapse can't stay selected, or a right-click would act on them unseen. */
    private fun AllState.withVisibleSelection(): AllState {
        val shown = shownTickets.map { it.key }.toSet()
        return copy(selected = selected intersect shown, cursor = cursor?.takeIf { it in shown })
    }

    private fun sections(sort: TableSort?, hiddenStatuses: Set<TicketStatus>): List<TicketGroup> {
        val shown = if (hiddenStatuses.isEmpty()) tickets else filterKeepingParents(tickets) { it.status !in hiddenStatuses }
        return groupByCategory(sortTickets(shown, sort), categoryNames)
    }

    private fun ticket(key: String): TicketResponse? = tickets.firstOrNull { it.key == key }
}
