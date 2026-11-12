package io.github.josephmichaud.productivity.desktop.all

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.LogTimeRequest
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.desktop.cache.CachedTickets
import io.github.josephmichaud.productivity.desktop.cache.TicketCache
import io.github.josephmichaud.productivity.desktop.settings.Settings
import io.github.josephmichaud.productivity.desktop.tickets.TicketGroup
import io.github.josephmichaud.productivity.shared.Nested
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AllViewModelTest {

    private val api = FakeApi(
        listOf(
            ticket("WORK-031", "Write report", TicketStatus.IN_PROGRESS),
            ticket("WORK-032", "Prepare slides", TicketStatus.TODO),
            ticket("WORK-033", "Outline the slides", TicketStatus.DONE, parent = "WORK-032"),
            ticket("HOME-002", "Clean the garage", TicketStatus.BACKLOG),
            ticket("HOME-003", "Pay electric bill", TicketStatus.DONE),
        )
    )

    private val settings = InMemorySettings()
    private val cache = InMemoryCache()

    /** Most tests show every status, so they can check them all; [hideDone] gives All's usual filter. */
    private fun viewModel(api: FakeApi = this.api, hideDone: Boolean = false) =
        AllViewModel(api, settings, cache = cache).apply {
            showAllStatuses()
            if (hideDone) toggleStatusShown(TicketStatus.DONE)
        }

    @BeforeTest
    fun useTestMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher()) // runs viewModelScope work right away

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `shows tickets of every status by category, with subtasks under their parent`() {
        val state = viewModel(api).state.value

        assertEquals(TicketStatus.entries, api.requestedStatuses)
        assertEquals(
            listOf(
                "Home" to listOf("HOME-002" to 0, "HOME-003" to 0),
                "Work" to listOf("WORK-031" to 0, "WORK-032" to 0, "WORK-033" to 1),
            ),
            state.sections.keysAndDepths(),
        )
        assertEquals(5, state.ticketCount)
        assertFalse(state.loading)
        assertNull(state.error)
    }

    @Test
    fun `refresh picks up tickets added since`() {
        val viewModel = viewModel(api)
        api.tickets += ticket("HOME-004", "Fix the shelf", TicketStatus.BACKLOG)

        viewModel.refresh()

        assertEquals(listOf("HOME-002", "HOME-003", "HOME-004"), viewModel.state.value.sections.first().tickets.map { it.key })
    }

    @Test
    fun `a network error is shown`() {
        api.failLoad = IOException("offline")

        val state = viewModel(api).state.value

        assertEquals("Can't reach the server", state.error)
        assertFalse(state.loading)
    }

    @Test
    fun `a server error is shown with its code`() {
        api.failLoad = HttpException(Response.error<Any>(500, "".toResponseBody()))

        assertEquals("Server error (500)", viewModel(api).state.value.error)
    }

    // --- filters ---

    @Test
    fun `Done tickets are hidden at first, and the count says how many are shown`() {
        val state = AllViewModel(api, InMemorySettings(), cache = cache).state.value

        assertEquals(setOf(TicketStatus.DONE), state.hiddenStatuses)
        assertEquals(
            listOf("Home" to listOf("HOME-002" to 0), "Work" to listOf("WORK-031" to 0, "WORK-032" to 0)),
            state.sections.keysAndDepths(),
        )
        assertEquals(3, state.ticketCount)
        assertEquals(5, state.totalCount)
        assertTrue(state.filtersOpen)
    }

    @Test
    fun `a Done parent stays while it has an open subtask, and a category with only Done tickets goes`() {
        val api = FakeApi(
            listOf(
                ticket("WORK-040", "Plan the launch", TicketStatus.DONE),
                ticket("WORK-041", "Send invites", TicketStatus.TODO, parent = "WORK-040"),
                ticket("WORK-042", "Book a room", TicketStatus.DONE, parent = "WORK-040"),
                ticket("WORK-043", "Old idea", TicketStatus.DONE),
                ticket("HOME-003", "Pay electric bill", TicketStatus.DONE),
            )
        )

        val state = viewModel(api, hideDone = true).state.value

        assertEquals(listOf("Work" to listOf("WORK-040" to 0, "WORK-041" to 1)), state.sections.keysAndDepths())
    }

    @Test
    fun `unticking a status hides its tickets, Only keeps just one, Show all brings everything back`() {
        val viewModel = viewModel()
        fun keys() = viewModel.state.value.shownTickets.map { it.key }

        viewModel.toggleStatusShown(TicketStatus.DONE)
        viewModel.toggleStatusShown(TicketStatus.BACKLOG)
        assertEquals(listOf("WORK-031", "WORK-032"), keys())

        viewModel.showOnly(TicketStatus.DONE)
        assertEquals(setOf(TicketStatus.BACKLOG, TicketStatus.TODO, TicketStatus.IN_PROGRESS), viewModel.state.value.hiddenStatuses)
        // WORK-032 stays as the parent of the Done WORK-033
        assertEquals(listOf("HOME-003", "WORK-032", "WORK-033"), keys())

        viewModel.toggleStatusShown(TicketStatus.DONE) // nothing ticked: nothing shown
        assertTrue(keys().isEmpty())

        viewModel.showAllStatuses()
        assertEquals(5, keys().size)
    }

    @Test
    fun `filters are remembered next time, separately for All and Archived`() {
        val viewModel = viewModel()
        viewModel.showOnly(TicketStatus.TODO)
        viewModel.toggleFilters()

        val reopened = AllViewModel(api, settings, cache = cache).state.value
        assertEquals(TicketStatus.entries.toSet() - TicketStatus.TODO, reopened.hiddenStatuses)
        assertFalse(reopened.filtersOpen)

        val archived = AllViewModel(api, settings, archived = true, cache = cache).state.value
        assertTrue(archived.hiddenStatuses.isEmpty())
        assertTrue(archived.filtersOpen)
    }

    @Test
    fun `All keeps an earlier Show Done choice until a filter is saved`() {
        val settings = InMemorySettings().apply { putBoolean("all.showDone", true) }

        assertTrue(AllViewModel(api, settings, cache = cache).state.value.hiddenStatuses.isEmpty())
    }

    @Test
    fun `saved statuses read back the same, skipping anything unknown`() {
        val statuses = setOf(TicketStatus.TODO, TicketStatus.IN_PROGRESS)

        assertEquals(statuses, decodeStatuses(encodeStatuses(statuses)))
        assertEquals(emptySet(), decodeStatuses(encodeStatuses(emptySet())))
        assertEquals(setOf(TicketStatus.DONE), decodeStatuses("DONE,SOMEDAY"))
    }

    @Test
    fun `the sidebar views set the filter, and the filter tells which view it is`() {
        val viewModel = viewModel()
        fun keys() = viewModel.state.value.shownTickets.map { it.key }

        viewModel.showView(StatusView.ACTIVE)
        assertEquals(StatusView.ACTIVE, viewModel.state.value.view)
        assertEquals(listOf("WORK-031", "WORK-032"), keys()) // In Progress and To-Do

        viewModel.showView(StatusView.BACKLOG)
        assertEquals(listOf("HOME-002"), keys())

        viewModel.showAllStatuses()
        assertNull(viewModel.state.value.view)
        viewModel.showOnly(TicketStatus.DONE) // the same as the Done view, however it was set
        assertEquals(StatusView.DONE, viewModel.state.value.view)
    }

    // --- the saved copy ---

    @Test
    fun `each load from the server is saved, and the table shows the server's tickets`() {
        val viewModel = viewModel()

        assertNull(viewModel.state.value.savedAt)
        assertEquals(5, cache.saved.getValue("all").tickets.size)
        assertEquals(listOf("HOME", "WORK"), cache.saved.getValue("all").categories.map { it.key })
    }

    @Test
    fun `when the server can't be reached, the saved copy is shown and says when it's from`() {
        cache.saved["all"] = CachedTickets(savedAt = 1_000L, tickets = listOf(ticket("WORK-031", "Write report", TicketStatus.TODO)), categories = api.categoryList)
        api.failLoad = IOException("offline")

        val state = AllViewModel(api, settings, cache = cache).state.value

        assertEquals(listOf("WORK-031"), state.shownTickets.map { it.key })
        assertEquals("Work", state.sections.single().categoryName)
        assertEquals(1_000L, state.savedAt)
        assertEquals("Can't reach the server", state.error)
    }

    @Test
    fun `the saved copy is replaced as soon as the server answers`() {
        cache.saved["all"] = CachedTickets(savedAt = 1_000L, tickets = listOf(ticket("WORK-099", "Old", TicketStatus.TODO)), categories = api.categoryList)

        val state = AllViewModel(api, settings, cache = cache).state.value

        assertFalse("WORK-099" in state.shownTickets.map { it.key })
        assertNull(state.savedAt)
    }

    @Test
    fun `All and Archived keep separate copies`() {
        api.archived += "HOME-003"
        viewModel()
        AllViewModel(api, settings, archived = true, cache = cache)

        assertFalse("HOME-003" in cache.saved.getValue("all").tickets.map { it.key })
        assertEquals(listOf("HOME-003"), cache.saved.getValue("archived").tickets.map { it.key })
    }

    // --- sorting ---

    @Test
    fun `sorting moves top-level tickets within their category and subtasks within their parent`() {
        val api = FakeApi(
            listOf(
                ticket("WORK-031", "Write report", TicketStatus.TODO),
                ticket("WORK-032", "Prepare slides", TicketStatus.TODO),
                ticket("WORK-033", "Outline the slides", TicketStatus.TODO, parent = "WORK-032"),
                ticket("WORK-034", "Check the numbers", TicketStatus.TODO, parent = "WORK-032"),
                ticket("HOME-002", "Clean the garage", TicketStatus.TODO),
                ticket("HOME-003", "Buy paint", TicketStatus.TODO),
            )
        )
        val viewModel = viewModel(api)

        viewModel.sortBy(SortColumn.NAME)

        assertEquals(
            listOf(
                "Home" to listOf("HOME-003" to 0, "HOME-002" to 0),
                "Work" to listOf("WORK-032" to 0, "WORK-034" to 1, "WORK-033" to 1, "WORK-031" to 0),
            ),
            viewModel.state.value.sections.keysAndDepths(),
        )
    }

    @Test
    fun `clicking a heading sorts ascending, then descending, then back to key order`() {
        val viewModel = viewModel(api)
        fun workKeys() = viewModel.state.value.sections.last().tickets.map { it.key }

        viewModel.sortBy(SortColumn.STATUS)
        assertEquals(TableSort(SortColumn.STATUS), viewModel.state.value.sort)
        assertEquals(listOf("WORK-032", "WORK-033", "WORK-031"), workKeys()) // To-Do, its Done subtask, In Progress

        viewModel.sortBy(SortColumn.STATUS)
        assertEquals(TableSort(SortColumn.STATUS, descending = true), viewModel.state.value.sort)
        assertEquals(listOf("WORK-031", "WORK-032", "WORK-033"), workKeys())

        viewModel.sortBy(SortColumn.STATUS)
        assertNull(viewModel.state.value.sort)
        assertEquals(listOf("WORK-031", "WORK-032", "WORK-033"), workKeys())
    }

    @Test
    fun `tickets without an estimate go last in both directions`() {
        val tickets = listOf(
            ticket("WORK-031", "Write report", TicketStatus.TODO),
            ticket("WORK-032", "Prepare slides", TicketStatus.TODO, estimate = 30),
            ticket("WORK-033", "Book a room", TicketStatus.TODO, estimate = 90),
        )

        assertEquals(listOf("WORK-032", "WORK-033", "WORK-031"), sortTickets(tickets, TableSort(SortColumn.ESTIMATE)).map { it.key })
        assertEquals(
            listOf("WORK-033", "WORK-032", "WORK-031"),
            sortTickets(tickets, TableSort(SortColumn.ESTIMATE, descending = true)).map { it.key },
        )
    }

    @Test
    fun `keys sort by number, so 1000 comes after 999`() {
        val tickets = listOf(
            ticket("WORK-1000", "Later", TicketStatus.TODO),
            ticket("WORK-999", "Earlier", TicketStatus.TODO),
        )

        assertEquals(listOf("WORK-999", "WORK-1000"), sortTickets(tickets, TableSort(SortColumn.KEY)).map { it.key })
    }

    @Test
    fun `the sort is kept when the table reloads`() {
        val viewModel = viewModel(api)
        viewModel.sortBy(SortColumn.NAME)
        api.tickets += ticket("HOME-004", "Answer letters", TicketStatus.BACKLOG)

        viewModel.refresh()

        assertEquals(listOf("HOME-004", "HOME-002", "HOME-003"), viewModel.state.value.sections.first().tickets.map { it.key })
    }

    // --- selecting rows ---

    @Test
    fun `a click selects one row, Ctrl+click adds or removes, Shift+click takes the range`() {
        val viewModel = viewModel()
        fun selected() = viewModel.state.value.selected

        viewModel.select("HOME-002")
        assertEquals(setOf("HOME-002"), selected())

        viewModel.toggleSelected("WORK-032")
        assertEquals(setOf("HOME-002", "WORK-032"), selected())
        viewModel.toggleSelected("HOME-002")
        assertEquals(setOf("WORK-032"), selected())

        // Shown order: HOME-002, HOME-003, WORK-031, WORK-032, WORK-033; the range starts at the last click
        viewModel.select("HOME-003")
        viewModel.selectRange("WORK-032")
        assertEquals(setOf("HOME-003", "WORK-031", "WORK-032"), selected())

        viewModel.clearSelection()
        assertTrue(selected().isEmpty())
    }

    @Test
    fun `right-clicking inside the selection acts on all of it, outside it on just that row`() {
        val viewModel = viewModel()
        viewModel.select("WORK-031")
        viewModel.toggleSelected("WORK-032")

        viewModel.selectForMenu("WORK-032")
        assertEquals(listOf("WORK-031", "WORK-032"), viewModel.state.value.menuTargets("WORK-032").map { it.key })

        viewModel.selectForMenu("HOME-002")
        assertEquals(setOf("HOME-002"), viewModel.state.value.selected)
        assertEquals(listOf("HOME-002"), viewModel.state.value.menuTargets("HOME-002").map { it.key })
    }

    @Test
    fun `rows hidden by a filter leave the selection`() {
        val viewModel = viewModel()
        viewModel.select("HOME-002")
        viewModel.toggleSelected("HOME-003") // Done

        viewModel.toggleStatusShown(TicketStatus.DONE)

        assertEquals(setOf("HOME-002"), viewModel.state.value.selected)
    }

    // --- the arrow keys ---

    @Test
    fun `Up and Down move through the shown rows, across categories, and stop at the ends`() {
        val viewModel = viewModel()
        fun cursor() = viewModel.state.value.cursor

        viewModel.moveCursor(1) // no cursor yet: starts at the top
        assertEquals("HOME-002", cursor())
        viewModel.moveCursor(1)
        viewModel.moveCursor(1)
        assertEquals("WORK-031", cursor())
        assertEquals(setOf("WORK-031"), viewModel.state.value.selected)

        viewModel.moveCursorToEnd(last = true)
        viewModel.moveCursor(1)
        assertEquals("WORK-033", cursor())
        viewModel.moveCursorToEnd(last = false)
        viewModel.moveCursor(-1)
        assertEquals("HOME-002", cursor())
    }

    @Test
    fun `Shift with the arrows grows the selection from where it started`() {
        val viewModel = viewModel()
        viewModel.select("HOME-003")

        viewModel.moveCursor(1, extend = true)
        viewModel.moveCursor(1, extend = true)
        assertEquals(setOf("HOME-003", "WORK-031", "WORK-032"), viewModel.state.value.selected)

        viewModel.moveCursor(-1, extend = true)
        assertEquals(setOf("HOME-003", "WORK-031"), viewModel.state.value.selected)
        assertEquals("WORK-031", viewModel.state.value.cursor)
    }

    @Test
    fun `Right expands or steps into the first child, Left collapses or steps out to the parent`() {
        val viewModel = viewModel()
        fun cursor() = viewModel.state.value.cursor
        viewModel.select("WORK-032") // open, with WORK-033 under it

        viewModel.expandOrEnter()
        assertEquals("WORK-033", cursor())
        viewModel.collapseOrLeave() // WORK-033 has no children, so out to its parent
        assertEquals("WORK-032", cursor())
        viewModel.collapseOrLeave()
        assertFalse("WORK-033" in viewModel.state.value.shownTickets.map { it.key })
        viewModel.expandOrEnter()
        assertTrue("WORK-033" in viewModel.state.value.shownTickets.map { it.key })
        assertEquals("WORK-032", cursor())

        viewModel.select("WORK-031") // no children and no parent: nothing to do
        viewModel.expandOrEnter()
        viewModel.collapseOrLeave()
        assertEquals("WORK-031", cursor())
    }

    @Test
    fun `the cursor goes with its row when a collapse or filter hides it`() {
        val viewModel = viewModel()
        viewModel.select("WORK-033")

        viewModel.toggleTicket("WORK-032")

        assertNull(viewModel.state.value.cursor)
        assertNull(viewModel.state.value.cursorTicket)
    }

    // --- changing status ---

    @Test
    fun `changing a status sends it and reloads the table`() {
        val viewModel = viewModel(api)

        viewModel.setStatus("HOME-002", TicketStatus.TODO)

        assertEquals("HOME-002" to TicketStatus.TODO, api.lastUpdate)
        val state = viewModel.state.value
        assertEquals(TicketStatus.TODO, state.ticket("HOME-002").status)
        assertTrue(state.updating.isEmpty())
    }

    @Test
    fun `choosing the status a ticket already has sends nothing`() {
        val viewModel = viewModel(api)

        viewModel.setStatus("WORK-032", TicketStatus.TODO)

        assertNull(api.lastUpdate)
    }

    @Test
    fun `a failed status change is shown and nothing changes`() {
        val viewModel = viewModel(api)
        api.failNextUpdate = IOException("offline")

        viewModel.setStatus("WORK-032", TicketStatus.DONE)

        val state = viewModel.state.value
        assertEquals("Can't reach the server", state.error)
        assertEquals(TicketStatus.TODO, state.ticket("WORK-032").status)
        assertTrue(state.updating.isEmpty())
    }

    // --- progress ---

    @Test
    fun `each parent counts its own Done children, whatever the filter hides`() {
        val viewModel = viewModel(
            FakeApi(
                listOf(
                    ticket("WORK-031", "Launch", TicketStatus.IN_PROGRESS),
                    ticket("WORK-032", "Invites", TicketStatus.DONE, parent = "WORK-031"),
                    ticket("WORK-033", "Venue", TicketStatus.TODO, parent = "WORK-031"),
                    ticket("WORK-034", "Guest list", TicketStatus.DONE, parent = "WORK-033"),
                )
            ),
            hideDone = true,
        )

        val progress = viewModel.state.value.progress
        assertEquals(ChildProgress(done = 1, total = 2), progress["WORK-031"]) // grandchildren aren't counted
        assertEquals(ChildProgress(done = 1, total = 1), progress["WORK-033"])
        assertNull(progress["WORK-032"]) // no children, no badge
    }

    // --- collapsing ---

    @Test
    fun `collapsing a parent hides everything under it, and only parents can collapse`() {
        val rows = listOf(
            Nested(ticket("WORK-031", "Launch", TicketStatus.TODO), 0),
            Nested(ticket("WORK-032", "Invites", TicketStatus.TODO, parent = "WORK-031"), 1),
            Nested(ticket("WORK-033", "Guest list", TicketStatus.TODO, parent = "WORK-032"), 2),
            Nested(ticket("WORK-034", "Venue", TicketStatus.TODO, parent = "WORK-031"), 1),
            Nested(ticket("WORK-035", "Report", TicketStatus.TODO), 0),
        )

        assertEquals(
            listOf(true, true, false, false, false),
            visibleRows(rows, collapsed = emptySet()).map { it.hasChildren },
        )
        assertEquals(
            listOf("WORK-031", "WORK-032", "WORK-034", "WORK-035"),
            visibleRows(rows, collapsed = setOf("WORK-032")).map { it.ticket.key },
        )
        assertEquals(listOf("WORK-031", "WORK-035"), visibleRows(rows, collapsed = setOf("WORK-031", "WORK-032")).map { it.ticket.key })
        // A ticket with nothing under it shows as not collapsed, whatever the set says
        assertFalse(visibleRows(rows, collapsed = setOf("WORK-035")).last().collapsed)
    }

    @Test
    fun `collapsing hides rows from the selection, and expanding brings them back unselected`() {
        val viewModel = viewModel()
        viewModel.select("WORK-033") // under WORK-032
        viewModel.toggleSelected("WORK-031")

        viewModel.toggleTicket("WORK-032")
        assertEquals(listOf("WORK-031", "WORK-032"), viewModel.state.value.shownTickets.filter { it.category == "WORK" }.map { it.key })
        assertEquals(setOf("WORK-031"), viewModel.state.value.selected)

        viewModel.toggleTicket("WORK-032")
        assertEquals(listOf("WORK-031", "WORK-032", "WORK-033"), viewModel.state.value.shownTickets.filter { it.category == "WORK" }.map { it.key })
        assertEquals(setOf("WORK-031"), viewModel.state.value.selected)
    }

    @Test
    fun `collapsing a category hides all its rows, which a Shift+click range then skips`() {
        val viewModel = viewModel()

        viewModel.toggleCategory("Home")
        assertEquals(listOf("WORK-031", "WORK-032", "WORK-033"), viewModel.state.value.shownTickets.map { it.key })
        assertTrue(viewModel.state.value.visibleRows(viewModel.state.value.sections.first()).isEmpty())

        viewModel.toggleCategory("Home")
        assertEquals(5, viewModel.state.value.shownTickets.size)
    }

    @Test
    fun `collapsed rows stay collapsed when the table reloads or is sorted`() {
        val viewModel = viewModel()
        viewModel.toggleTicket("WORK-032")

        viewModel.refresh()
        viewModel.sortBy(SortColumn.NAME)

        assertFalse("WORK-033" in viewModel.state.value.shownTickets.map { it.key })
    }

    @Test
    fun `parents whose children are all in Backlog start collapsed, until expanded`() {
        val viewModel = viewModel(
            FakeApi(
                listOf(
                    ticket("WORK-031", "Launch", TicketStatus.TODO),
                    ticket("WORK-032", "Invites", TicketStatus.BACKLOG, parent = "WORK-031"),
                    ticket("WORK-033", "Venue", TicketStatus.BACKLOG, parent = "WORK-031"),
                    ticket("WORK-034", "Report", TicketStatus.TODO),
                    ticket("WORK-035", "Outline", TicketStatus.BACKLOG, parent = "WORK-034"),
                    ticket("WORK-036", "Draft", TicketStatus.IN_PROGRESS, parent = "WORK-034"),
                )
            )
        )
        fun keys() = viewModel.state.value.shownTickets.map { it.key }

        // WORK-034 has a child in progress, so it stays open
        assertEquals(listOf("WORK-031", "WORK-034", "WORK-035", "WORK-036"), keys())

        viewModel.toggleTicket("WORK-031")
        viewModel.refresh()
        assertEquals(listOf("WORK-031", "WORK-032", "WORK-033", "WORK-034", "WORK-035", "WORK-036"), keys())

        viewModel.toggleTicket("WORK-031")
        assertEquals(listOf("WORK-031", "WORK-034", "WORK-035", "WORK-036"), keys())
    }

    // --- archiving ---

    @Test
    fun `only the topmost of the given tickets are acted on`() {
        val tickets = listOf(
            ticket("WORK-031", "Write report", TicketStatus.TODO),
            ticket("WORK-032", "Outline", TicketStatus.TODO, parent = "WORK-031"),
            ticket("WORK-033", "Check numbers", TicketStatus.TODO, parent = "WORK-032"),
            ticket("HOME-002", "Clean the garage", TicketStatus.TODO),
        )

        assertEquals(listOf("WORK-031", "HOME-002"), topmost(listOf("WORK-033", "WORK-031", "HOME-002"), tickets))
    }

    @Test
    fun `archiving takes the tickets and everything under them out of All`() {
        val viewModel = viewModel()
        viewModel.select("WORK-032")
        viewModel.toggleSelected("WORK-033") // under WORK-032, so archiving the parent covers it

        viewModel.archive(viewModel.state.value.selected)

        assertEquals(listOf("archive WORK-032"), api.calls)
        val state = viewModel.state.value
        assertEquals(listOf("HOME-002", "HOME-003", "WORK-031"), state.shownTickets.map { it.key })
        assertTrue(state.selected.isEmpty())
        assertTrue(state.updating.isEmpty())
    }

    @Test
    fun `the Archived view lists only archived tickets, every status at first, and can be filtered`() {
        api.archived += listOf("WORK-032", "WORK-033", "HOME-003")
        val viewModel = AllViewModel(api, settings, archived = true, cache = cache)

        assertTrue(viewModel.state.value.archived)
        assertEquals(listOf("HOME-003", "WORK-032", "WORK-033"), viewModel.state.value.loadedKeys())

        viewModel.showOnly(TicketStatus.TODO)
        assertEquals(listOf("WORK-032"), viewModel.state.value.loadedKeys())
    }

    @Test
    fun `the Archived view starts with everything collapsed, categories included`() {
        api.archived += listOf("WORK-032", "WORK-033", "HOME-003")
        val viewModel = AllViewModel(api, settings, archived = true, cache = cache)
        assertTrue(viewModel.state.value.shownTickets.isEmpty())

        viewModel.toggleCategory("Work")
        assertEquals(listOf("WORK-032"), viewModel.state.value.shownTickets.map { it.key }) // its subtask stays folded
        viewModel.toggleTicket("WORK-032")
        assertEquals(listOf("WORK-032", "WORK-033"), viewModel.state.value.shownTickets.map { it.key })

        viewModel.refresh() // what was opened stays open
        assertEquals(listOf("WORK-032", "WORK-033"), viewModel.state.value.shownTickets.map { it.key })
    }

    @Test
    fun `restoring and deleting from the Archived view`() {
        api.archived += listOf("WORK-032", "WORK-033", "HOME-003")
        val viewModel = AllViewModel(api, settings, archived = true, cache = cache)

        viewModel.restore(listOf("WORK-032"))
        assertEquals(listOf("HOME-003"), viewModel.state.value.loadedKeys())

        viewModel.delete(listOf("HOME-003"))
        assertTrue(viewModel.state.value.loadedKeys().isEmpty())
        assertTrue(api.tickets.none { it.key == "HOME-003" })
        assertEquals(listOf("unarchive WORK-032", "delete HOME-003"), api.calls)
    }

    @Test
    fun `when one of several fails, the others still go through and the error is shown`() {
        val viewModel = viewModel()
        api.failingKey = "HOME-002"

        viewModel.archive(listOf("HOME-002", "WORK-031"))

        val state = viewModel.state.value
        assertEquals("Couldn't archive HOME-002 (500)", state.error)
        assertEquals(listOf("archive WORK-031"), api.calls)
        assertTrue(state.updating.isEmpty())
    }

    // --- helpers ---

    /** Every row the filter lets through, collapsed or not. */
    private fun AllState.loadedKeys() = sections.flatMap { section -> section.tickets.map { it.key } }

    private fun AllState.ticket(key: String) = sections.flatMap { it.tickets }.single { it.key == key }

    private fun List<TicketGroup>.keysAndDepths() =
        map { group -> group.categoryName to group.rows.map { it.item.key to it.depth } }

    private fun ticket(key: String, name: String, status: TicketStatus, parent: String? = null, estimate: Int? = null) =
        TicketResponse(
            key = key,
            category = key.substringBefore('-'),
            type = if (parent != null) TicketType.SUBTASK else TicketType.TASK,
            status = status,
            name = name,
            parentKey = parent,
            estimateMinutes = estimate,
        )

    private class InMemoryCache : TicketCache {
        val saved = mutableMapOf<String, CachedTickets>()
        override fun load(name: String) = saved[name]
        override fun save(name: String, tickets: CachedTickets) {
            saved[name] = tickets
        }
    }

    private class InMemorySettings : Settings {
        private val values = mutableMapOf<String, Any>()
        override fun getBoolean(key: String, default: Boolean) = values[key] as Boolean? ?: default
        override fun putBoolean(key: String, value: Boolean) {
            values[key] = value
        }
        override fun getString(key: String) = values[key] as String?
        override fun putString(key: String, value: String) {
            values[key] = value
        }
    }

    /** In-memory stand-in for the server, which lists tickets in key order like the real one and remembers status changes. */
    private class FakeApi(tickets: List<TicketResponse>) : BufferApi {
        val tickets = tickets.toMutableList()
        var requestedStatuses: List<TicketStatus>? = null
        var failLoad: Exception? = null
        val updates = mutableListOf<Pair<String, TicketStatus>>()
        val lastUpdate get() = updates.lastOrNull()
        var failNextUpdate: Exception? = null

        // Archiving works like the server: a ticket's whole line goes with it
        val archived = mutableSetOf<String>()
        val calls = mutableListOf<String>() // e.g. "archive WORK-031"
        var failingKey: String? = null      // answers 500 for this ticket

        override suspend fun listTickets(statuses: List<TicketStatus>): List<TicketResponse> {
            failLoad?.let { throw it }
            requestedStatuses = statuses
            return tickets.filter { it.status in statuses && it.key !in archived }.sortedBy { it.key }
        }

        override suspend fun listArchivedTickets() = tickets.filter { it.key in archived }.sortedBy { it.key }

        override suspend fun archiveTicket(key: String) {
            record("archive", key)
            archived += withDescendants(key)
        }

        override suspend fun unarchiveTicket(key: String) {
            record("unarchive", key)
            archived -= withDescendants(key).toSet()
            archived -= generateSequence(parentOf(key)) { parentOf(it) }.toSet()
        }

        override suspend fun deleteTicket(key: String) {
            record("delete", key)
            val gone = withDescendants(key).toSet()
            tickets.removeAll { it.key in gone }
            archived -= gone
        }

        private fun record(action: String, key: String) {
            if (key == failingKey) throw HttpException(Response.error<Any>(500, "".toResponseBody()))
            calls += "$action $key"
        }

        private fun parentOf(key: String) = tickets.firstOrNull { it.key == key }?.parentKey

        private fun withDescendants(key: String): List<String> =
            listOf(key) + tickets.filter { it.parentKey == key }.flatMap { withDescendants(it.key) }

        override suspend fun updateTicket(key: String, changes: JsonObject): TicketResponse =
            error("not used by the All screen")

        override suspend fun createCategory(request: CreateCategoryRequest): CategoryResponse = error("not used by the All screen")
        override suspend fun updateCategory(key: String, request: UpdateCategoryRequest): CategoryResponse =
            error("not used by the All screen")

        val categoryList = listOf(
            CategoryResponse("HOME", "Home"),
            CategoryResponse("WORK", "Work"),
        )

        override suspend fun logTime(key: String, request: LogTimeRequest): TicketResponse = error("not used by the All screen")

        override suspend fun categories() = categoryList

        override suspend fun createTicket(request: CreateTicketRequest): TicketResponse =
            error("not used by the All screen")

        override suspend fun getPlan(date: String): List<PlanEntryResponse> =
            error("not used by the All screen")

        override suspend fun updateStatus(key: String, request: UpdateStatusRequest): TicketResponse {
            failNextUpdate?.let { failNextUpdate = null; throw it }
            updates += key to request.status
            val index = tickets.indexOfFirst { it.key == key }
            tickets[index] = tickets[index].copy(status = request.status)
            return tickets[index]
        }
    }
}
