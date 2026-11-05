package io.github.josephmichaud.productivity.desktop.quickadd

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class QuickAddViewModelTest {

    private val api = FakeApi()

    @BeforeTest
    fun useTestMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher()) // runs viewModelScope work right away

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `loads the categories to choose from, starting on Inbox`() {
        val state = QuickAddViewModel(api).state.value

        assertEquals(listOf("INBOX", "WORK"), state.categories.map { it.key })
        assertEquals("INBOX", state.categoryKey)
    }

    @Test
    fun `adding sends every field, then clears the per-ticket ones and keeps the rest`() {
        val viewModel = QuickAddViewModel(api)
        viewModel.onTextChange("  Write report ")
        viewModel.onDescriptionChange(" For the team ")
        viewModel.onEstimateChange("90")
        viewModel.onCategoryChange("WORK")
        viewModel.onTypeChange(TicketType.BUG)
        viewModel.onStatusChange(TicketStatus.TODO)

        viewModel.submit()

        assertEquals(
            CreateTicketRequest("Write report", "WORK", TicketType.BUG, TicketStatus.TODO, "For the team", 90),
            api.lastRequest,
        )
        val state = viewModel.state.value
        assertEquals("", state.text)
        assertEquals("", state.description)
        assertEquals("", state.estimateText)
        assertEquals("WORK", state.categoryKey)
        assertEquals(TicketType.BUG, state.type)
        assertEquals(TicketStatus.TODO, state.status)
        assertFalse(state.saving)
    }

    @Test
    fun `tickets added are listed newest first`() {
        val viewModel = QuickAddViewModel(api)

        viewModel.onTextChange("Write report")
        viewModel.submit()
        viewModel.onTextChange("Prepare slides")
        viewModel.submit()

        assertEquals(listOf("Prepare slides", "Write report"), viewModel.state.value.added.map { it.name })
    }

    @Test
    fun `a blank name sends nothing`() {
        val viewModel = QuickAddViewModel(api)
        viewModel.onTextChange("   ")

        viewModel.submit()

        assertNull(api.lastRequest)
    }

    @Test
    fun `an estimate too large to store is shown and sends nothing`() {
        val viewModel = QuickAddViewModel(api)
        viewModel.onTextChange("Write report")
        viewModel.onEstimateChange("99999999999")

        viewModel.submit()

        assertEquals("Estimate is too large", viewModel.state.value.error)
        assertNull(api.lastRequest)
    }

    @Test
    fun `the estimate only takes digits`() {
        val viewModel = QuickAddViewModel(api)

        viewModel.onEstimateChange("1h 30")

        assertEquals("130", viewModel.state.value.estimateText)
    }

    @Test
    fun `a failed add is shown and keeps everything typed`() {
        val viewModel = QuickAddViewModel(api)
        viewModel.onTextChange("Write report")
        viewModel.onDescriptionChange("For the team")
        api.failNextCreate = IOException("offline")

        viewModel.submit()

        val state = viewModel.state.value
        assertEquals("Can't reach the server", state.error)
        assertEquals("Write report", state.text)
        assertEquals("For the team", state.description)
        assertTrue(state.added.isEmpty())
        assertFalse(state.saving)
    }

    @Test
    fun `a name typed while the last add is saving is kept, and can't be sent until it finishes`() {
        val viewModel = QuickAddViewModel(api)
        val gate = CompletableDeferred<Unit>()
        api.createGate = gate
        viewModel.onTextChange("Write report")
        viewModel.submit()

        viewModel.onTextChange("Prepare slides")
        viewModel.submit()
        assertEquals("Write report", api.lastRequest?.name)

        gate.complete(Unit)

        val state = viewModel.state.value
        assertEquals("Prepare slides", state.text)
        assertEquals(listOf("Write report"), state.added.map { it.name })
    }

    /** In-memory stand-in for the server that records what the view model sends. */
    private class FakeApi : BufferApi {
        var lastRequest: CreateTicketRequest? = null
        var failNextCreate: Exception? = null
        var createGate: CompletableDeferred<Unit>? = null
        private var nextNumber = 1

        override suspend fun createTicket(request: CreateTicketRequest): TicketResponse {
            failNextCreate?.let { failNextCreate = null; throw it }
            lastRequest = request
            createGate?.await()
            return TicketResponse(
                key = "${request.category}-${nextNumber++}",
                category = request.category,
                type = request.type,
                status = request.status,
                name = request.name,
            )
        }

        override suspend fun categories() = listOf(
            CategoryResponse("INBOX", "Inbox"),
            CategoryResponse("WORK", "Work"),
        )

        override suspend fun listTickets(statuses: List<TicketStatus>): List<TicketResponse> =
            error("not used by the quick-add screen")

        override suspend fun getPlan(date: String): List<PlanEntryResponse> =
            error("not used by the quick-add screen")

        override suspend fun updateStatus(key: String, request: UpdateStatusRequest): TicketResponse =
            error("not used by the quick-add screen")
    }
}
