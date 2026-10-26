package io.github.josephmichaud.productivity.api.history

import io.github.josephmichaud.productivity.api.ticket.Ticket
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import java.time.Instant

enum class TicketAction { CREATED, UPDATED, STATUS_CHANGED, TIME_LOGGED, ARCHIVED, UNARCHIVED }

@Entity
@Table(name = "ticket_history")
class TicketHistory(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id")
    var ticket: Ticket,

    @Enumerated(EnumType.STRING)
    var action: TicketAction,

    var fieldName: String? = null,
    var oldValue: String? = null,
    var newValue: String? = null,
    var minutesDelta: Int? = null,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var ticketHistoryId: Int? = null

    @CreationTimestamp
    var createdAt: Instant? = null
}
