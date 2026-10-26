package io.github.josephmichaud.productivity.api.plan

import io.github.josephmichaud.productivity.api.ticket.TicketResponse
import java.time.LocalDate

/** The complete set of tickets picked for a day. Replaces whatever was picked before. */
data class UpdatePlanRequest(
    val tickets: List<String>,
)

data class PlanEntryResponse(
    val date: LocalDate,
    val ticket: TicketResponse,
) {
    companion object {
        fun from(entry: DailyPlanEntry) = PlanEntryResponse(
            date = entry.id.planDate,
            ticket = TicketResponse.from(entry.ticket),
        )
    }
}
