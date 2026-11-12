package io.github.josephmichaud.productivity.desktop.categories

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.LogTimeRequest
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.shared.TicketStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModelTest {

    private val api = FakeApi()

    @BeforeTest
    fun useTestMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher()) // runs viewModelScope work right away

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `lists the categories with their ticket counts`() {
        val state = CategoriesViewModel(api).state.value

        assertEquals(listOf("HOME" to 2, "INBOX" to 0, "WORK" to 5), state.categories.map { it.key to it.ticketCount })
        assertFalse(state.loading)
    }

    @Test
    fun `adding a category sends it and closes the pop-up`() {
        val viewModel = CategoriesViewModel(api)
        viewModel.startAdding()

        viewModel.onKeyChange("garden 1!")
        viewModel.onNameChange(" Garden ")
        assertEquals("GARDEN1", viewModel.state.value.form?.key) // uppercase letters and digits only
        viewModel.save()

        assertEquals(CreateCategoryRequest("GARDEN1", "Garden"), api.created)
        assertNull(viewModel.state.value.form)
        assertTrue(viewModel.state.value.categories.any { it.key == "GARDEN1" })
    }

    @Test
    fun `editing sends only what changed and warns when the key changes`() {
        val viewModel = CategoriesViewModel(api)
        viewModel.startEditing(viewModel.state.value.categories.last())

        viewModel.onKeyChange("JOB")
        assertTrue(viewModel.state.value.form!!.keyChanged)
        viewModel.save()

        assertEquals("WORK" to UpdateCategoryRequest(key = "JOB"), api.updated)
        assertNull(viewModel.state.value.form)
    }

    @Test
    fun `saving an edit with no changes just closes`() {
        val viewModel = CategoriesViewModel(api)
        viewModel.startEditing(viewModel.state.value.categories.first())

        viewModel.save()

        assertNull(api.updated)
        assertNull(viewModel.state.value.form)
    }

    @Test
    fun `a bad key or blank name is caught before sending`() {
        val viewModel = CategoriesViewModel(api)
        viewModel.startAdding()

        viewModel.onKeyChange("1AB")
        viewModel.onNameChange("Numbers")
        viewModel.save()
        assertEquals("The key needs 2 to 10 letters or digits, starting with a letter", viewModel.state.value.form?.error)

        viewModel.onKeyChange("NUM")
        viewModel.onNameChange("  ")
        viewModel.save()
        assertEquals("The name can't be blank", viewModel.state.value.form?.error)
        assertNull(api.created)
    }

    @Test
    fun `the server's reason for refusing is shown, and the pop-up stays open`() {
        val viewModel = CategoriesViewModel(api)
        api.refuseWith = """{"status": 400, "detail": "There's already a category with the key WORK"}"""
        viewModel.startAdding()
        viewModel.onKeyChange("WORK")
        viewModel.onNameChange("Job")

        viewModel.save()

        val form = viewModel.state.value.form!!
        assertEquals("There's already a category with the key WORK", form.error)
        assertFalse(form.saving)
    }

    /** In-memory stand-in for the server. */
    private class FakeApi : BufferApi {
        val categories = mutableListOf(
            CategoryResponse("HOME", "Home", ticketCount = 2),
            CategoryResponse("INBOX", "Inbox"),
            CategoryResponse("WORK", "Work", ticketCount = 5),
        )
        var created: CreateCategoryRequest? = null
        var updated: Pair<String, UpdateCategoryRequest>? = null
        var refuseWith: String? = null // a 400 response body

        override suspend fun logTime(key: String, request: LogTimeRequest): TicketResponse = error("not used by the categories screen")

        override suspend fun categories() = categories.sortedBy { it.key }

        override suspend fun createCategory(request: CreateCategoryRequest): CategoryResponse {
            refuseWith?.let { throw HttpException(Response.error<Any>(400, it.toResponseBody("application/problem+json".toMediaType()))) }
            created = request
            return CategoryResponse(request.key, request.name).also { categories += it }
        }

        override suspend fun updateCategory(key: String, request: UpdateCategoryRequest): CategoryResponse {
            updated = key to request
            return categories.first { it.key == key }
        }

        override suspend fun createTicket(request: CreateTicketRequest): TicketResponse = error("not used by the categories screen")
        override suspend fun listTickets(statuses: List<TicketStatus>): List<TicketResponse> = error("not used by the categories screen")
        override suspend fun listArchivedTickets(): List<TicketResponse> = error("not used by the categories screen")
        override suspend fun getPlan(date: String): List<PlanEntryResponse> = error("not used by the categories screen")
        override suspend fun updateStatus(key: String, request: UpdateStatusRequest): TicketResponse =
            error("not used by the categories screen")
        override suspend fun updateTicket(key: String, changes: JsonObject): TicketResponse = error("not used by the categories screen")
        override suspend fun archiveTicket(key: String) = error("not used by the categories screen")
        override suspend fun unarchiveTicket(key: String) = error("not used by the categories screen")
        override suspend fun deleteTicket(key: String) = error("not used by the categories screen")
    }
}
