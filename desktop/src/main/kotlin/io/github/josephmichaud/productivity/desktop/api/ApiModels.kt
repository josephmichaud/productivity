package io.github.josephmichaud.productivity.desktop.api

import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.serialization.Serializable

// The desktop app's own copies of the server's response shapes, with only the fields it uses.
// Fields the server sends but the app doesn't need are ignored (see ApiClient's Json settings).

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
)
