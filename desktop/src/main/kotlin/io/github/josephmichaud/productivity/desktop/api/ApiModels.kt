package io.github.josephmichaud.productivity.desktop.api

import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.serialization.Serializable

// The desktop app's own copies of the server's request/response shapes, with only the fields it uses.
// Fields the server sends but the app doesn't need are ignored (see ApiClient's Json settings).

/** Fields left at their defaults aren't sent, so the server applies its own defaults. */
@Serializable
data class CreateTicketRequest(
    val name: String,
    val category: String = "INBOX",
    val type: TicketType = TicketType.TASK,
    val status: TicketStatus = TicketStatus.BACKLOG,
    val description: String? = null,
    val estimateMinutes: Int? = null,
    val parentKey: String? = null, // must be in the same category
)

@Serializable
data class TicketResponse(
    val key: String,
    val category: String,
    val type: TicketType,
    val status: TicketStatus,
    val name: String,
    val parentKey: String? = null,
    val description: String? = null,
    val estimateMinutes: Int? = null,
    val timeSpentMinutes: Int = 0, // the running total of time logged
)

/** Time worked to add to a ticket; negative takes time off. */
@Serializable
data class LogTimeRequest(
    val minutes: Int,
)

/** PATCH body that changes only a ticket's status; the server leaves every other field as it is. */
@Serializable
data class UpdateStatusRequest(
    val status: TicketStatus,
)

@Serializable
data class PlanEntryResponse(
    val date: String, // ISO date, e.g. 2026-10-27
    val ticket: TicketResponse,
)

@Serializable
data class CategoryResponse(
    val key: String,
    val name: String,
    val ticketCount: Int = 0, // tickets that aren't archived
)

@Serializable
data class CreateCategoryRequest(
    val key: String,
    val name: String,
)

/** Fields left null aren't sent, so they stay as they are. A new key changes every ticket key in the category. */
@Serializable
data class UpdateCategoryRequest(
    val key: String? = null,
    val name: String? = null,
)
