package io.github.josephmichaud.productivity.desktop.all

import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateTicketRequest
import io.github.josephmichaud.productivity.desktop.api.PlanEntryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.api.UpdateStatusRequest
import io.github.josephmichaud.productivity.desktop.tickets.TicketGroup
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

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

    @BeforeTest
    fun useTestMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher()) // runs viewModelScope work right away

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `shows tickets of every status by category, with subtasks under their parent`() {
        val state = AllViewModel(api).state.value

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
        val viewModel = AllViewModel(api)
        api.tickets += ticket("HOME-004", "Fix the shelf", TicketStatus.BACKLOG)

        viewModel.refresh()

        assertEquals(listOf("HOME-002", "HOME-003", "HOME-004"), viewModel.state.value.sections.first().tickets.map { it.key })
    }

    @Test
    fun `a network error is shown`() {
        api.failLoad = IOException("offline")

        val state = AllViewModel(api).state.value

        assertEquals("Can't reach the server", state.error)
        assertFalse(state.loading)
    }

    @Test
    fun `a server error is shown with its code`() {
        api.failLoad = HttpException(Response.error<Any>(500, "".toResponseBody()))

        assertEquals("Server error (500)", AllViewModel(api).state.value.error)
    }

    private fun List<TicketGroup>.keysAndDepths() =
        map { group -> group.categoryName to group.rows.map { it.item.key to it.depth } }

    private fun ticket(key: String, name: String, status: TicketStatus, parent: String? = null) = TicketResponse(
        key = key,
        category = key.substringBefore('-'),
        type = if (parent != null) TicketType.SUBTASK else TicketType.TASK,
        status = status,
        name = name,
        parentKey = parent,
    )

    /** In-memory stand-in for the server, which lists tickets in key order like the real one. */
    private class FakeApi(tickets: List<TicketResponse>) : BufferApi {
        val tickets = tickets.toMutableList()
        var requestedStatuses: List<TicketStatus>? = null
        var failLoad: Exception? = null

        override suspend fun listTickets(statuses: List<TicketStatus>): List<TicketResponse> {
            failLoad?.let { throw it }
            requestedStatuses = statuses
            return tickets.filter { it.status in statuses }.sortedBy { it.key }
        }

        override suspend fun categories() = listOf(
            CategoryResponse("HOME", "Home"),
            CategoryResponse("WORK", "Work"),
        )

        override suspend fun createTicket(request: CreateTicketRequest): TicketResponse =
            error("not used by the All screen")

        override suspend fun getPlan(date: String): List<PlanEntryResponse> =
            error("not used by the All screen")

        override suspend fun updateStatus(key: String, request: UpdateStatusRequest): TicketResponse =
            error("not used by the All screen")
    }
}
