package io.github.josephmichaud.productivity.desktop.day

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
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

@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModelTest {

    private var today = LocalDate.of(2026, 10, 27)

    private val viewScreen = ticket("BUFFER-031", "Draft view screen", TicketStatus.IN_PROGRESS)
    private val actions = ticket("BUFFER-032", "Ticket actions", TicketStatus.TODO)
    private val resume = ticket("APPLE-002", "Draft a resume", TicketStatus.TODO)
    private val unemployment = ticket("APPLE-003", "Apply for unemployment", TicketStatus.DONE)

    private val api = FakeApi(
        pool = listOf(viewScreen, actions, resume),
        plans = mapOf(
            LocalDate.of(2026, 10, 27) to listOf(viewScreen, unemployment),
            LocalDate.of(2026, 10, 28) to listOf(actions),
        ),
    )

    @BeforeTest
    fun useTestMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher()) // runs viewModelScope work right away

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun viewModel() = DayViewModel(api, today = { today })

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

    private fun List<TicketGroup>.keysByCategory() = map { group -> group.categoryName to group.tickets.map { it.key } }

    private fun ticket(key: String, name: String, status: TicketStatus) = TicketResponse(
        key = key,
        category = key.substringBefore('-'),
        type = TicketType.TASK,
        status = status,
        name = name,
    )

    /** In-memory stand-in for the server. */
    private class FakeApi(
        private val pool: List<TicketResponse>,
        private val plans: Map<LocalDate, List<TicketResponse>>,
    ) : BufferApi {
        var failLoad: Exception? = null

        override suspend fun categories() = listOf(
            CategoryResponse("APPLE", "Applying"),
            CategoryResponse("BUFFER", "Buffer"),
        )

        override suspend fun listTickets(statuses: List<TicketStatus>): List<TicketResponse> {
            failLoad?.let { throw it }
            return pool.filter { it.status in statuses }
        }

        override suspend fun getPlan(date: String): List<PlanEntryResponse> =
            plans[LocalDate.parse(date)].orEmpty().map { PlanEntryResponse(date, it) }
    }
}
