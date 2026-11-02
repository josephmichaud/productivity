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

    private val report = ticket("WORK-004", "Write report", TicketStatus.TODO, estimate = 120)
    private val budget = ticket("WORK-029", "Review budget", TicketStatus.IN_PROGRESS, estimate = 120)
    private val garage = ticket("HOME-002", "Clean the garage", TicketStatus.TODO, estimate = 120)
    private val bill = ticket("HOME-003", "Pay electric bill", TicketStatus.DONE, estimate = 30)
    private val shelf = ticket("HOME-004", "Fix the shelf", TicketStatus.BACKLOG, estimate = 60)
    private val files = ticket("WORK-035", "Sort old files", TicketStatus.BACKLOG)
    private val boxes = ticket("WORK-036", "Label the boxes", TicketStatus.BACKLOG, parent = "WORK-035")

    private val api = FakeApi(
        pool = listOf(report, budget, garage, shelf, files, boxes),
        plans = mutableMapOf(tomorrow to listOf(budget, bill), today to listOf(garage)),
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
        assertEquals(setOf("WORK-029", "HOME-003"), state.selected)
        // HOME-003 is DONE, so not in the pool, but stays visible because it's picked
        assertEquals(
            listOf("Home" to listOf("HOME-002", "HOME-003"), "Work" to listOf("WORK-004", "WORK-029")),
            state.groups.map { group -> group.categoryName to group.tickets.map { it.key } },
        )
        assertFalse(state.hasChanges)
    }

    @Test
    fun `subtasks come right after their parent, one level in`() {
        val outline = ticket("WORK-030", "Outline the report", TicketStatus.TODO, parent = "WORK-004")
        val notes = ticket("WORK-031", "Gather notes", TicketStatus.TODO, parent = "WORK-099") // parent not To-Do
        val api = FakeApi(pool = listOf(notes, outline, report, budget), plans = mutableMapOf())

        val state = PlanViewModel(api, today = { today }).state.value

        assertEquals(
            listOf("WORK-004" to 0, "WORK-030" to 1, "WORK-029" to 0, "WORK-031" to 0),
            state.groups.single().rows.map { it.item.key to it.depth },
        )
    }

    @Test
    fun `lists the Backlog separately, by category, with subtasks nested`() {
        val state = viewModel().state.value

        assertEquals(
            listOf("Home" to listOf("HOME-004" to 0), "Work" to listOf("WORK-035" to 0, "WORK-036" to 1)),
            state.backlog.map { group -> group.categoryName to group.rows.map { it.item.key to it.depth } },
        )
        assertFalse(state.groups.flatMap { it.tickets }.any { it.status == TicketStatus.BACKLOG })
    }

    @Test
    fun `a Backlog ticket can be ticked, counts toward the estimate and is saved with the plan`() {
        val viewModel = viewModel()
        val before = viewModel.state.value.selectedEstimateMinutes

        viewModel.toggle("HOME-004")
        assertEquals(before + 60, viewModel.state.value.selectedEstimateMinutes)

        viewModel.save()
        assertEquals(setOf("WORK-029", "HOME-003", "HOME-004"), api.lastSavedKeys)
    }

    @Test
    fun `a picked Backlog ticket is listed with the picks, still Backlog, and returns when unpicked`() {
        val api = FakeApi(pool = listOf(report, shelf), plans = mutableMapOf(tomorrow to listOf(shelf)))
        val viewModel = PlanViewModel(api, today = { today })

        val picked = viewModel.state.value
        assertEquals(setOf("HOME-004"), picked.selected)
        assertEquals(TicketStatus.BACKLOG, picked.groups.flatMap { it.tickets }.single { it.key == "HOME-004" }.status)
        assertTrue(picked.backlog.isEmpty())

        viewModel.toggle("HOME-004")
        viewModel.save()
        api.plans[tomorrow] = emptyList()
        viewModel.refresh()

        val unpicked = viewModel.state.value
        assertEquals(listOf("HOME-004"), unpicked.backlog.flatMap { it.tickets }.map { it.key })
        assertFalse("HOME-004" in unpicked.groups.flatMap { it.tickets }.map { it.key })
    }

    @Test
    fun `refreshing keeps an unsaved tick on a Backlog ticket`() {
        val viewModel = viewModel()
        viewModel.toggle("WORK-035")

        viewModel.refresh()

        assertTrue("WORK-035" in viewModel.state.value.selected)
    }

    @Test
    fun `ticking and unticking tracks whether there's anything to save`() {
        val viewModel = viewModel()

        viewModel.toggle("WORK-004")
        assertTrue(viewModel.state.value.hasChanges)
        assertEquals(150 + 120, viewModel.state.value.selectedEstimateMinutes) // 2h + 30m + 2h

        viewModel.toggle("WORK-004")
        assertFalse(viewModel.state.value.hasChanges)
    }

    @Test
    fun `save sends exactly the ticked keys for the shown day`() {
        val viewModel = viewModel()
        viewModel.toggle("HOME-003")  // untick
        viewModel.toggle("WORK-004") // tick

        viewModel.save()

        assertEquals(tomorrow.toString(), api.lastSavedDate)
        assertEquals(setOf("WORK-029", "WORK-004"), api.lastSavedKeys)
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
        assertEquals(setOf("HOME-002"), state.selected)
    }

    @Test
    fun `a failed save keeps the ticks so nothing is lost`() {
        val viewModel = viewModel()
        viewModel.toggle("WORK-004")
        api.failNextSave = IOException("offline")

        viewModel.save()

        val state = viewModel.state.value
        assertEquals("Can't reach the server", state.error)
        assertTrue("WORK-004" in state.selected)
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

    private fun ticket(key: String, name: String, status: TicketStatus, estimate: Int? = null, parent: String? = null) =
        TicketResponse(
            key = key,
            category = key.substringBefore('-'),
            type = if (parent != null) TicketType.SUBTASK else TicketType.TASK,
            status = status,
            name = name,
            parentKey = parent,
            estimateMinutes = estimate,
        )

    /** In-memory stand-in for the server that records what the view model sends. */
    private class FakeApi(
        private val pool: List<TicketResponse>,
        val plans: MutableMap<LocalDate, List<TicketResponse>>,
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
            CategoryResponse("HOME", "Home"),
            CategoryResponse("WORK", "Work"),
        )

        override suspend fun createTicket(request: CreateTicketRequest): TicketResponse =
            error("not used by the plan screen")
    }
}
