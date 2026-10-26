package io.github.josephmichaud.productivity.api.plan

import io.github.josephmichaud.productivity.api.ticket.Ticket
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.MapsId
import jakarta.persistence.Table
import java.io.Serializable
import java.time.LocalDate

@Embeddable
data class DailyPlanId(
    var planDate: LocalDate,
    var ticketId: Int,
) : Serializable

@Entity
@Table(name = "daily_plan")
class DailyPlanEntry(
    @EmbeddedId
    var id: DailyPlanId,

    // Shares the ticket_id column with id.ticketId, so the entry can load its ticket
    @MapsId("ticketId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id")
    var ticket: Ticket,
)
