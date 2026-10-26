package io.github.josephmichaud.productivity.android.api

import io.github.josephmichaud.productivity.shared.TicketStatus
import kotlinx.serialization.Serializable

// The app's own copies of the server's request/response shapes, with only the fields it uses.
// Fields the server sends but the app doesn't need are ignored (see ApiClient's Json settings).

@Serializable
data class CreateTicketRequest(
    val name: String,
)

@Serializable
data class TicketResponse(
    val key: String,
    val category: String,
    val status: TicketStatus,
    val name: String,
)
