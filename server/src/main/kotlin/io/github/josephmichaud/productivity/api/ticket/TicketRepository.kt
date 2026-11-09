package io.github.josephmichaud.productivity.api.ticket

import io.github.josephmichaud.productivity.shared.TicketStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface TicketRepository : JpaRepository<Ticket, Int> {

    @Query(
        """
        select t from Ticket t
        join fetch t.category c
        left join fetch t.parent
        where c.categoryKey = :categoryKey and t.ticketNumber = :ticketNumber
        """
    )
    fun findByKey(
        @Param("categoryKey") categoryKey: String,
        @Param("ticketNumber") ticketNumber: Int,
    ): Ticket?

    @Query(
        """
        select t from Ticket t
        join fetch t.category c
        left join fetch t.parent
        where ((:archived = true and t.archivedAt is not null) or (:archived = false and t.archivedAt is null))
          and t.status in :statuses
          and (:categoryKey is null or c.categoryKey = :categoryKey)
        order by c.categoryKey, t.ticketNumber
        """
    )
    fun search(
        @Param("statuses") statuses: Collection<TicketStatus>,
        @Param("categoryKey") categoryKey: String?,
        @Param("archived") archived: Boolean,
    ): List<Ticket>

    fun findByParent(parent: Ticket): List<Ticket>
}
