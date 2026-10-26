package io.github.josephmichaud.productivity.api.ticket

import io.github.josephmichaud.productivity.api.category.Category
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import io.github.josephmichaud.productivity.shared.ticketKey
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
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant

@Entity
@Table(name = "tickets")
class Ticket(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    var category: Category,

    var ticketNumber: Int,

    @Enumerated(EnumType.STRING)
    var type: TicketType,

    var name: String,

    @Enumerated(EnumType.STRING)
    var status: TicketStatus = TicketStatus.BACKLOG,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    var parent: Ticket? = null,

    var description: String? = null,
    var estimateMinutes: Int? = null,
    var timeSpentMinutes: Int = 0,
    var completedAt: Instant? = null,
    var archivedAt: Instant? = null,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var ticketId: Int? = null

    @CreationTimestamp
    var createdAt: Instant? = null

    @UpdateTimestamp
    var updatedAt: Instant? = null

    /** Display key, e.g. BUFFER-004. */
    val key: String
        get() = ticketKey(category.categoryKey, ticketNumber)
}
