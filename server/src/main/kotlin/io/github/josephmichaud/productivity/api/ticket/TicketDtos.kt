package io.github.josephmichaud.productivity.api.ticket

import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.PositiveOrZero
import org.hibernate.validator.constraints.Range
import org.openapitools.jackson.nullable.JsonNullable
import java.time.Instant

// Validation rules live on the request classes and are checked by @Valid in the controller.
// Keep CreateTicketRequest and UpdateTicketRequest in step: the "same rules" test covers both.

data class CreateTicketRequest(
    @field:NotBlank
    val name: String,
    val category: String = "INBOX",
    val type: TicketType = TicketType.TASK,
    val status: TicketStatus = TicketStatus.BACKLOG,
    val parentKey: String? = null,
    val description: String? = null,
    @field:PositiveOrZero
    val estimateMinutes: Int? = null,
)

/**
 * PATCH body. Every field is optional:
 * - Plain nullable fields: left out or null means "leave unchanged".
 * - JsonNullable fields can also be cleared: left out means unchanged, null means clear.
 */
data class UpdateTicketRequest(
    @field:Pattern(regexp = ".*\\S.*", message = "must not be blank")
    val name: String? = null,
    val type: TicketType? = null,
    val status: TicketStatus? = null,
    val description: JsonNullable<String?> = JsonNullable.undefined(),
    @field:PositiveOrZero
    val estimateMinutes: JsonNullable<Int?> = JsonNullable.undefined(),
    val parentKey: JsonNullable<String?> = JsonNullable.undefined(),
)

/**
 * Time worked on a ticket, added to its total. Negative takes time off, to correct a mistake; the
 * total can't go below zero. A day's worth either way at most, so a typo can't add a year.
 */
data class LogTimeRequest(
    @field:NotNull
    @field:Range(min = -MAX_MINUTES_PER_ENTRY, max = MAX_MINUTES_PER_ENTRY)
    val minutes: Int?,
)

const val MAX_MINUTES_PER_ENTRY = 24L * 60

data class TicketResponse(
    val key: String,
    val category: String,
    val type: TicketType,
    val status: TicketStatus,
    val name: String,
    val parentKey: String?,
    val description: String?,
    val estimateMinutes: Int?,
    val timeSpentMinutes: Int,
    val createdAt: Instant?,
    val updatedAt: Instant?,
    val completedAt: Instant?,
) {
    companion object {
        fun from(ticket: Ticket) = TicketResponse(
            key = ticket.key,
            category = ticket.category.categoryKey,
            type = ticket.type,
            status = ticket.status,
            name = ticket.name,
            parentKey = ticket.parent?.key,
            description = ticket.description,
            estimateMinutes = ticket.estimateMinutes,
            timeSpentMinutes = ticket.timeSpentMinutes,
            createdAt = ticket.createdAt,
            updatedAt = ticket.updatedAt,
            completedAt = ticket.completedAt,
        )
    }
}
