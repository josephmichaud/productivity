package io.github.josephmichaud.productivity.desktop.quickadd

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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

    @Test
    fun `children default to the type one level down`() {
        assertEquals(TicketType.EPIC, childType(TicketType.PROJECT))
        assertEquals(TicketType.STORY, childType(TicketType.EPIC))
        assertEquals(TicketType.SUBTASK, childType(TicketType.STORY))
        assertEquals(TicketType.SUBTASK, childType(TicketType.TASK))
        assertEquals(TicketType.SUBTASK, childType(TicketType.BUG))
    }

    @Test
    fun `adding under a parent uses its category and sends it as the parent`() {
        val parent = TicketResponse(key = "WORK-031", category = "WORK", type = TicketType.EPIC, status = TicketStatus.TODO, name = "Launch")
        val viewModel = QuickAddViewModel(api, parent = parent)
        assertEquals("WORK", viewModel.state.value.categoryKey)
        assertEquals(TicketType.STORY, viewModel.state.value.type)

        viewModel.onTextChange("Send invites")
        viewModel.submit()

        assertEquals(CreateTicketRequest("Send invites", "WORK", TicketType.STORY, parentKey = "WORK-031"), api.lastRequest)
    }

    @Test
    fun `adding from a category starts in it, and the category can still change`() {
        val viewModel = QuickAddViewModel(api, categoryKey = "WORK")
        assertEquals("WORK", viewModel.state.value.categoryKey)
        assertNull(viewModel.state.value.parent)

        viewModel.onTextChange("Write report")
        viewModel.submit()

        assertEquals(CreateTicketRequest("Write report", "WORK"), api.lastRequest)
    }

    // --- editing ---

    private val original = TicketResponse(
        key = "WORK-031",
        category = "WORK",
        type = TicketType.TASK,
        status = TicketStatus.TODO,
        name = "Write report",
        description = "For the team",
        estimateMinutes = 60,
    )

    @Test
    fun `changes hold only the fields that differ, and null clears`() {
        assertEquals(JsonObject(emptyMap()), ticketChanges(original, "Write report", TicketType.TASK, TicketStatus.TODO, "For the team", 60))
        assertEquals(
            buildJsonObject {
                put("name", "Write the report")
                put("status", "IN_PROGRESS")
                put("description", null as String?)
            },
            ticketChanges(original, "Write the report", TicketType.TASK, TicketStatus.IN_PROGRESS, null, 60),
        )
    }

    @Test
    fun `editing starts from the ticket's values and saves only what changed`() {
        val viewModel = QuickAddViewModel(api, editing = original)
        val start = viewModel.state.value
        assertEquals("Write report", start.text)
        assertEquals("For the team", start.description)
        assertEquals("60", start.estimateText)
        assertTrue(start.showDetails)

        viewModel.onEstimateChange("")
        viewModel.onTypeChange(TicketType.BUG)
        viewModel.submit()

        assertEquals("WORK-031" to buildJsonObject {
            put("type", "BUG")
            put("estimateMinutes", null as Int?)
        }, api.lastUpdate)
        assertTrue(viewModel.state.value.saved)
        assertNull(api.lastRequest) // nothing created
    }

    @Test
    fun `saving an edit with no changes just closes`() {
        val viewModel = QuickAddViewModel(api, editing = original)

        viewModel.submit()

        assertNull(api.lastUpdate)
        assertTrue(viewModel.state.value.saved)
    }

    @Test
    fun `a failed edit is shown and keeps the form open`() {
        val viewModel = QuickAddViewModel(api, editing = original)
        api.failNextUpdate = IOException("offline")
        viewModel.onTextChange("Write the report")

        viewModel.submit()

        val state = viewModel.state.value
        assertEquals("Can't reach the server", state.error)
        assertFalse(state.saved)
        assertEquals("Write the report", state.text)
    }

    /** In-memory stand-in for the server that records what the view model sends. */
    private class FakeApi : BufferApi {
        var lastRequest: CreateTicketRequest? = null
        var failNextCreate: Exception? = null
        var createGate: CompletableDeferred<Unit>? = null
        var lastUpdate: Pair<String, JsonObject>? = null
        var failNextUpdate: Exception? = null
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

        override suspend fun updateTicket(key: String, changes: JsonObject): TicketResponse {
            failNextUpdate?.let { failNextUpdate = null; throw it }
            lastUpdate = key to changes
            return TicketResponse(key = key, category = "WORK", type = TicketType.TASK, status = TicketStatus.TODO, name = "")
        }

        override suspend fun listArchivedTickets(): List<TicketResponse> = error("not used by the quick-add screen")
        override suspend fun archiveTicket(key: String) = error("not used by the quick-add screen")
        override suspend fun unarchiveTicket(key: String) = error("not used by the quick-add screen")
        override suspend fun deleteTicket(key: String) = error("not used by the quick-add screen")

        override suspend fun createCategory(request: CreateCategoryRequest): CategoryResponse = error("not used by the quick-add screen")
        override suspend fun updateCategory(key: String, request: UpdateCategoryRequest): CategoryResponse =
            error("not used by the quick-add screen")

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
