package io.github.josephmichaud.productivity.android.api

import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.serialization.Serializable

// The app's own copies of the server's request/response shapes, with only the fields it uses.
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
)

@Serializable
data class TicketResponse(
    val key: String,
    val category: String,
    val type: TicketType,
    val status: TicketStatus,
    val name: String,
    val parentKey: String? = null,
    val estimateMinutes: Int? = null,
)

/** The complete set of ticket keys picked for a day; replaces whatever was picked before. */
@Serializable
data class UpdatePlanRequest(
    val tickets: List<String>,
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
)
