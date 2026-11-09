package io.github.josephmichaud.productivity.desktop.all

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.desktop.settings.Settings
import io.github.josephmichaud.productivity.desktop.tickets.TicketGroup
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

    /** Most tests show Done tickets too, so they can check every status. */
    private fun viewModel(api: FakeApi = this.api, showDone: Boolean = true) =
        AllViewModel(api, settings).apply { setShowDone(showDone) }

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
        val state = AllViewModel(api, InMemorySettings()).state.value

        assertFalse(state.showDone)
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

        val state = viewModel(api, showDone = false).state.value

        assertEquals(listOf("Work" to listOf("WORK-040" to 0, "WORK-041" to 1)), state.sections.keysAndDepths())
    }

    @Test
    fun `ticking Show Done brings them back, and the filters are remembered next time`() {
        val viewModel = viewModel(showDone = false)

        viewModel.setShowDone(true)
        viewModel.toggleFilters()

        assertEquals(5, viewModel.state.value.ticketCount)
        val reopened = AllViewModel(api, settings).state.value
        assertTrue(reopened.showDone)
        assertFalse(reopened.filtersOpen)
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

        viewModel.setShowDone(false)

        assertEquals(setOf("HOME-002"), viewModel.state.value.selected)
    }

    // --- changing status ---

    @Test
    fun `the statuses to move to start with the next ones, then wrap around`() {
        assertEquals(listOf(TicketStatus.TODO, TicketStatus.IN_PROGRESS, TicketStatus.DONE), nextStatuses(TicketStatus.BACKLOG))
        assertEquals(listOf(TicketStatus.IN_PROGRESS, TicketStatus.DONE, TicketStatus.BACKLOG), nextStatuses(TicketStatus.TODO))
        assertEquals(listOf(TicketStatus.DONE, TicketStatus.BACKLOG, TicketStatus.TODO), nextStatuses(TicketStatus.IN_PROGRESS))
        assertEquals(listOf(TicketStatus.BACKLOG, TicketStatus.TODO, TicketStatus.IN_PROGRESS), nextStatuses(TicketStatus.DONE))
    }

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
    fun `the Archived view lists only archived tickets, Done included, with no filters`() {
        api.archived += listOf("WORK-032", "WORK-033", "HOME-003")

        val state = AllViewModel(api, settings, archived = true).state.value

        assertTrue(state.archived)
        assertEquals(listOf("HOME-003", "WORK-032", "WORK-033"), state.shownTickets.map { it.key })
        assertFalse(state.filtersOpen)
    }

    @Test
    fun `restoring and deleting from the Archived view`() {
        api.archived += listOf("WORK-032", "WORK-033", "HOME-003")
        val viewModel = AllViewModel(api, settings, archived = true)

        viewModel.restore(listOf("WORK-032"))
        assertEquals(listOf("HOME-003"), viewModel.state.value.shownTickets.map { it.key })

        viewModel.delete(listOf("HOME-003"))
        assertTrue(viewModel.state.value.shownTickets.isEmpty())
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

    private class InMemorySettings : Settings {
        private val values = mutableMapOf<String, Boolean>()
        override fun getBoolean(key: String, default: Boolean) = values[key] ?: default
        override fun putBoolean(key: String, value: Boolean) {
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

        override suspend fun categories() = listOf(
            CategoryResponse("HOME", "Home"),
            CategoryResponse("WORK", "Work"),
        )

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
