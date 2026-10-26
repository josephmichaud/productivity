package io.github.josephmichaud.productivity.android.plan

import io.github.josephmichaud.productivity.android.api.BufferApi
import io.github.josephmichaud.productivity.android.api.CategoryResponse
import io.github.josephmichaud.productivity.android.api.CreateTicketRequest
import io.github.josephmichaud.productivity.android.api.PlanEntryResponse
import io.github.josephmichaud.productivity.android.api.TicketResponse
import io.github.josephmichaud.productivity.android.api.UpdatePlanRequest
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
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
class PlanViewModelTest {

    private val today = LocalDate.of(2026, 10, 26)
    private val tomorrow = today.plusDays(1)

    private val endpoints = ticket("BUFFER-004", "Endpoints", TicketStatus.TODO, estimate = 120)
    private val android = ticket("BUFFER-029", "Plan screen", TicketStatus.IN_PROGRESS, estimate = 120)
    private val resume = ticket("APPLE-002", "Draft a resume", TicketStatus.TODO, estimate = 120)
    private val unemployment = ticket("APPLE-003", "Apply for unemployment", TicketStatus.DONE, estimate = 30)

    private val api = FakeApi(
        pool = listOf(endpoints, android, resume),
        plans = mutableMapOf(tomorrow to listOf(android, unemployment), today to listOf(resume)),
    )

    @BeforeTest
    fun useTestMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher()) // runs viewModelScope work right away

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun viewModel() = PlanViewModel(api, today = { today })

    @Test
    fun `opens on tomorrow with its picks ticked, including picks no longer To-Do`() {
        val state = viewModel().state.value

        assertEquals(PlanDay.TOMORROW, state.day)
        assertEquals(tomorrow, state.date)
        assertEquals(setOf("BUFFER-029", "APPLE-003"), state.selected)
        // APPLE-003 is DONE, so not in the pool, but stays visible because it's picked
        assertEquals(
            listOf("Applying" to listOf("APPLE-002", "APPLE-003"), "Buffer" to listOf("BUFFER-004", "BUFFER-029")),
            state.groups.map { group -> group.categoryName to group.tickets.map { it.key } },
        )
        assertFalse(state.hasChanges)
    }

    @Test
    fun `ticking and unticking tracks whether there's anything to save`() {
        val viewModel = viewModel()

        viewModel.toggle("BUFFER-004")
        assertTrue(viewModel.state.value.hasChanges)
        assertEquals(150 + 120, viewModel.state.value.selectedEstimateMinutes) // 2h + 30m + 2h

        viewModel.toggle("BUFFER-004")
        assertFalse(viewModel.state.value.hasChanges)
    }

    @Test
    fun `save sends exactly the ticked keys for the shown day`() {
        val viewModel = viewModel()
        viewModel.toggle("APPLE-003")  // untick
        viewModel.toggle("BUFFER-004") // tick

        viewModel.save()

        assertEquals(tomorrow.toString(), api.lastSavedDate)
        assertEquals(setOf("BUFFER-029", "BUFFER-004"), api.lastSavedKeys)
        val state = viewModel.state.value
        assertFalse(state.hasChanges)
        assertEquals("Plan saved", state.message)
    }

    @Test
    fun `switching to today loads today's picks`() {
        val viewModel = viewModel()

        viewModel.selectDay(PlanDay.TODAY)

        val state = viewModel.state.value
        assertEquals(today, state.date)
        assertEquals(setOf("APPLE-002"), state.selected)
    }

    @Test
    fun `a failed save keeps the ticks so nothing is lost`() {
        val viewModel = viewModel()
        viewModel.toggle("BUFFER-004")
        api.failNextSave = IOException("offline")

        viewModel.save()

        val state = viewModel.state.value
        assertEquals("Can't reach the server", state.error)
        assertTrue("BUFFER-004" in state.selected)
        assertTrue(state.hasChanges)
        assertNull(state.message)
    }

    @Test
    fun `a server error while loading is shown`() {
        api.failLoad = HttpException(Response.error<Any>(500, "".toResponseBody(null)))

        val state = viewModel().state.value

        assertEquals("Server error (500)", state.error)
        assertFalse(state.loading)
    }

    private fun ticket(key: String, name: String, status: TicketStatus, estimate: Int? = null) = TicketResponse(
        key = key,
        category = key.substringBefore('-'),
        type = TicketType.TASK,
        status = status,
        name = name,
        estimateMinutes = estimate,
    )

    /** In-memory stand-in for the server that records what the view model sends. */
    private class FakeApi(
        private val pool: List<TicketResponse>,
        private val plans: MutableMap<LocalDate, List<TicketResponse>>,
    ) : BufferApi {
        var lastSavedDate: String? = null
        var lastSavedKeys: Set<String>? = null
        var failNextSave: Exception? = null
        var failLoad: Exception? = null

        override suspend fun listTickets(statuses: List<TicketStatus>): List<TicketResponse> {
            failLoad?.let { throw it }
            return pool.filter { it.status in statuses }
        }

        override suspend fun getPlan(date: String): List<PlanEntryResponse> =
            plans[LocalDate.parse(date)].orEmpty().map { PlanEntryResponse(date, it) }

        override suspend fun replacePlan(date: String, request: UpdatePlanRequest): List<PlanEntryResponse> {
            failNextSave?.let { failNextSave = null; throw it }
            lastSavedDate = date
            lastSavedKeys = request.tickets.toSet()
            val all = (pool + plans.values.flatten()).associateBy { it.key }
            return request.tickets.map { PlanEntryResponse(date, all.getValue(it)) }
        }

        override suspend fun categories() = listOf(
            CategoryResponse("APPLE", "Applying"),
            CategoryResponse("BUFFER", "Buffer"),
        )

        override suspend fun createTicket(request: CreateTicketRequest): TicketResponse =
            error("not used by the plan screen")
    }
}
