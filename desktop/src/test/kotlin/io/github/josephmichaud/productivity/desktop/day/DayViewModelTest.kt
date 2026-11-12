package io.github.josephmichaud.productivity.desktop.day

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.LogTimeRequest
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.desktop.tickets.TicketGroup
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.IOException
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModelTest {

    private var today = LocalDate.of(2026, 10, 27)

    private val api = FakeApi(
        tickets = listOf(
            ticket("WORK-031", "Write report", TicketStatus.IN_PROGRESS),
            ticket("WORK-032", "Prepare slides", TicketStatus.TODO),
            ticket("HOME-002", "Clean the garage", TicketStatus.TODO),
            ticket("HOME-003", "Pay electric bill", TicketStatus.DONE),
        ),
        plans = mapOf(
            LocalDate.of(2026, 10, 27) to listOf("WORK-031", "HOME-003"),
            LocalDate.of(2026, 10, 28) to listOf("WORK-032"),
        ),
    )

    @BeforeTest
    fun useTestMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher()) // runs viewModelScope work right away

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun viewModel() = DayViewModel(api, today = { today })

    // --- loading ---

    @Test
    fun `shows today's picks, including finished ones, and the rest of the pool as up next, both by category`() {
        val state = viewModel().state.value

        assertEquals(today, state.date)
        assertEquals(
            listOf("Home" to listOf("HOME-003"), "Work" to listOf("WORK-031")),
            state.picks.keysByCategory(),
        )
        // WORK-031 is picked, so it isn't repeated under "up next"
        assertEquals(
            listOf("Home" to listOf("HOME-002"), "Work" to listOf("WORK-032")),
            state.upNext.keysByCategory(),
        )
        assertFalse(state.loading)
        assertNull(state.error)
    }

    @Test
    fun `subtasks come right after their parent, one level in, within each list`() {
        val api = FakeApi(
            tickets = listOf(
                ticket("WORK-033", "Outline the slides", TicketStatus.TODO, parent = "WORK-032"),
                ticket("WORK-034", "Check the numbers", TicketStatus.TODO, parent = "WORK-031"),
                ticket("WORK-031", "Write report", TicketStatus.IN_PROGRESS),
                ticket("WORK-032", "Prepare slides", TicketStatus.TODO),
            ),
            plans = mapOf(today to listOf("WORK-031")),
        )

        val state = DayViewModel(api, today = { today }).state.value

        assertEquals(listOf("WORK-031" to 0), state.picks.single().rows.map { it.item.key to it.depth })
        // WORK-034's parent is a pick, not in up next, so it stays at the top level there
        assertEquals(
            listOf("WORK-034" to 0, "WORK-032" to 0, "WORK-033" to 1),
            state.upNext.single().rows.map { it.item.key to it.depth },
        )
    }

    @Test
    fun `shows the Backlog by category, nested, without today's picks or finished tickets`() {
        val api = FakeApi(
            tickets = listOf(
                ticket("WORK-035", "Sort old files", TicketStatus.BACKLOG),
                ticket("WORK-036", "Label the boxes", TicketStatus.BACKLOG, parent = "WORK-035"),
                ticket("WORK-037", "Book a venue", TicketStatus.BACKLOG),
                ticket("HOME-004", "Fix the shelf", TicketStatus.BACKLOG),
                ticket("HOME-003", "Pay electric bill", TicketStatus.DONE),
            ),
            plans = mapOf(today to listOf("WORK-037")),
        )

        val state = DayViewModel(api, today = { today }).state.value

        assertEquals(listOf("Work" to listOf("WORK-037")), state.picks.keysByCategory())
        assertTrue(state.upNext.isEmpty())
        assertEquals(listOf("Home" to listOf("HOME-004"), "Work" to listOf("WORK-035", "WORK-036")), state.backlog.keysByCategory())
        assertEquals(listOf(0, 1), state.backlog.last().rows.map { it.depth })
    }

    @Test
    fun `refresh after midnight moves to the new day`() {
        val viewModel = viewModel()

        today = today.plusDays(1)
        viewModel.refresh()

        val state = viewModel.state.value
        assertEquals(LocalDate.of(2026, 10, 28), state.date)
        assertEquals(listOf("Work" to listOf("WORK-032")), state.picks.keysByCategory())
    }

    @Test
    fun `a network error is shown`() {
        api.failLoad = IOException("offline")

        val state = viewModel().state.value

        assertEquals("Can't reach the server", state.error)
        assertFalse(state.loading)
    }

    // --- changing status ---

    @Test
    fun `choosing the status a ticket already has sends nothing`() {
        val viewModel = viewModel()

        viewModel.setStatus("WORK-032", TicketStatus.TODO)

        assertNull(api.lastUpdate)
    }

    @Test
    fun `starting a ticket sends the new status and reloads the lists`() {
        val viewModel = viewModel()

        viewModel.setStatus("WORK-032", TicketStatus.IN_PROGRESS)

        assertEquals("WORK-032" to TicketStatus.IN_PROGRESS, api.lastUpdate)
        val state = viewModel.state.value
        assertEquals(TicketStatus.IN_PROGRESS, state.upNext.ticket("WORK-032").status)
        assertTrue(state.updating.isEmpty())
    }

    @Test
    fun `moving a ticket to Backlog takes it from up next to the Backlog`() {
        val viewModel = viewModel()

        viewModel.setStatus("HOME-002", TicketStatus.BACKLOG)

        val state = viewModel.state.value
        assertFalse("HOME-002" in state.upNext.flatMap { it.tickets }.map { it.key })
        assertEquals(TicketStatus.BACKLOG, state.backlog.ticket("HOME-002").status)
    }

    @Test
    fun `moving a ticket out of the Backlog puts it in up next`() {
        val viewModel = viewModel()
        viewModel.setStatus("HOME-002", TicketStatus.BACKLOG)

        viewModel.setStatus("HOME-002", TicketStatus.TODO)

        val state = viewModel.state.value
        assertEquals(TicketStatus.TODO, state.upNext.ticket("HOME-002").status)
        assertTrue(state.backlog.isEmpty())
    }

    @Test
    fun `choosing Backlog for a ticket already there sends nothing`() {
        val viewModel = viewModel()
        viewModel.setStatus("HOME-002", TicketStatus.BACKLOG)
        api.lastUpdate = null

        viewModel.setStatus("HOME-002", TicketStatus.BACKLOG)

        assertNull(api.lastUpdate)
    }

    @Test
    fun `finishing a pick keeps it in today's picks as Done`() {
        val viewModel = viewModel()

        viewModel.setStatus("WORK-031", TicketStatus.DONE)

        assertEquals(TicketStatus.DONE, viewModel.state.value.picks.ticket("WORK-031").status)
    }

    @Test
    fun `a failed status change is shown and nothing changes`() {
        val viewModel = viewModel()
        api.failNextUpdate = IOException("offline")

        viewModel.setStatus("WORK-032", TicketStatus.DONE)

        val state = viewModel.state.value
        assertEquals("Can't reach the server", state.error)
        assertEquals(TicketStatus.TODO, state.upNext.ticket("WORK-032").status)
        assertTrue(state.updating.isEmpty())
    }

    // --- helpers ---

    private fun List<TicketGroup>.keysByCategory() = map { group -> group.categoryName to group.tickets.map { it.key } }

    private fun List<TicketGroup>.ticket(key: String) = flatMap { it.tickets }.single { it.key == key }

    private fun ticket(key: String, name: String, status: TicketStatus, parent: String? = null) = TicketResponse(
        key = key,
        category = key.substringBefore('-'),
        type = if (parent != null) TicketType.SUBTASK else TicketType.TASK,
        status = status,
        name = name,
        parentKey = parent,
    )

    /** In-memory stand-in for the server: status changes are remembered and show up on the next load. */
    private class FakeApi(
        tickets: List<TicketResponse>,
        private val plans: Map<LocalDate, List<String>>,
    ) : BufferApi {
        private val tickets = tickets.associateBy { it.key }.toMutableMap()
        var lastUpdate: Pair<String, TicketStatus>? = null
        var failLoad: Exception? = null
        var failNextUpdate: Exception? = null

        override suspend fun createTicket(request: CreateTicketRequest): TicketResponse =
            error("not used by the day screen")

        override suspend fun updateTicket(key: String, changes: JsonObject): TicketResponse =
            error("not used by the day screen")

        override suspend fun listArchivedTickets(): List<TicketResponse> = error("not used by the day screen")
        override suspend fun archiveTicket(key: String) = error("not used by the day screen")
        override suspend fun unarchiveTicket(key: String) = error("not used by the day screen")
        override suspend fun deleteTicket(key: String) = error("not used by the day screen")

        override suspend fun createCategory(request: CreateCategoryRequest): CategoryResponse = error("not used by the day screen")
        override suspend fun updateCategory(key: String, request: UpdateCategoryRequest): CategoryResponse =
            error("not used by the day screen")

        override suspend fun logTime(key: String, request: LogTimeRequest): TicketResponse = error("not used by the day screen")

        override suspend fun categories() = listOf(
            CategoryResponse("HOME", "Home"),
            CategoryResponse("WORK", "Work"),
        )

        override suspend fun listTickets(statuses: List<TicketStatus>): List<TicketResponse> {
            failLoad?.let { throw it }
            return tickets.values.filter { it.status in statuses }
        }

        override suspend fun getPlan(date: String): List<PlanEntryResponse> =
            plans[LocalDate.parse(date)].orEmpty().map { PlanEntryResponse(date, tickets.getValue(it)) }

        override suspend fun updateStatus(key: String, request: UpdateStatusRequest): TicketResponse {
            failNextUpdate?.let { failNextUpdate = null; throw it }
            lastUpdate = key to request.status
            val updated = tickets.getValue(key).copy(status = request.status)
            tickets[key] = updated
            return updated
        }
    }
}
