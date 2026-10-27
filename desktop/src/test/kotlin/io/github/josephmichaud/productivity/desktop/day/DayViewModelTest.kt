package io.github.josephmichaud.productivity.desktop.day

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.coroutines.Dispatchers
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
            ticket("BUFFER-031", "Draft view screen", TicketStatus.IN_PROGRESS),
            ticket("BUFFER-032", "Ticket actions", TicketStatus.TODO),
            ticket("APPLE-002", "Draft a resume", TicketStatus.TODO),
            ticket("APPLE-003", "Apply for unemployment", TicketStatus.DONE),
        ),
        plans = mapOf(
            LocalDate.of(2026, 10, 27) to listOf("BUFFER-031", "APPLE-003"),
            LocalDate.of(2026, 10, 28) to listOf("BUFFER-032"),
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
            listOf("Applying" to listOf("APPLE-003"), "Buffer" to listOf("BUFFER-031")),
            state.picks.keysByCategory(),
        )
        // BUFFER-031 is picked, so it isn't repeated under "up next"
        assertEquals(
            listOf("Applying" to listOf("APPLE-002"), "Buffer" to listOf("BUFFER-032")),
            state.upNext.keysByCategory(),
        )
        assertFalse(state.loading)
        assertNull(state.error)
    }

    @Test
    fun `refresh after midnight moves to the new day`() {
        val viewModel = viewModel()

        today = today.plusDays(1)
        viewModel.refresh()

        val state = viewModel.state.value
        assertEquals(LocalDate.of(2026, 10, 28), state.date)
        assertEquals(listOf("Buffer" to listOf("BUFFER-032")), state.picks.keysByCategory())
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

        viewModel.setStatus("BUFFER-032", TicketStatus.TODO)

        assertNull(api.lastUpdate)
    }

    @Test
    fun `starting a ticket sends the new status and reloads the lists`() {
        val viewModel = viewModel()

        viewModel.setStatus("BUFFER-032", TicketStatus.IN_PROGRESS)

        assertEquals("BUFFER-032" to TicketStatus.IN_PROGRESS, api.lastUpdate)
        val state = viewModel.state.value
        assertEquals(TicketStatus.IN_PROGRESS, state.upNext.ticket("BUFFER-032").status)
        assertTrue(state.updating.isEmpty())
    }

    @Test
    fun `moving a ticket to Backlog takes it out of up next`() {
        val viewModel = viewModel()

        viewModel.setStatus("APPLE-002", TicketStatus.BACKLOG)

        assertFalse("APPLE-002" in viewModel.state.value.upNext.flatMap { it.tickets }.map { it.key })
    }

    @Test
    fun `finishing a pick keeps it in today's picks as Done`() {
        val viewModel = viewModel()

        viewModel.setStatus("BUFFER-031", TicketStatus.DONE)

        assertEquals(TicketStatus.DONE, viewModel.state.value.picks.ticket("BUFFER-031").status)
    }

    @Test
    fun `a failed status change is shown and nothing changes`() {
        val viewModel = viewModel()
        api.failNextUpdate = IOException("offline")

        viewModel.setStatus("BUFFER-032", TicketStatus.DONE)

        val state = viewModel.state.value
        assertEquals("Can't reach the server", state.error)
        assertEquals(TicketStatus.TODO, state.upNext.ticket("BUFFER-032").status)
        assertTrue(state.updating.isEmpty())
    }

    // --- helpers ---

    private fun List<TicketGroup>.keysByCategory() = map { group -> group.categoryName to group.tickets.map { it.key } }

    private fun List<TicketGroup>.ticket(key: String) = flatMap { it.tickets }.single { it.key == key }

    private fun ticket(key: String, name: String, status: TicketStatus) = TicketResponse(
        key = key,
        category = key.substringBefore('-'),
        type = TicketType.TASK,
        status = status,
        name = name,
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

        override suspend fun categories() = listOf(
            CategoryResponse("APPLE", "Applying"),
            CategoryResponse("BUFFER", "Buffer"),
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
