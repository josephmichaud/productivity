package io.github.josephmichaud.productivity.api.ticket

import io.github.josephmichaud.productivity.api.category.Category
import io.github.josephmichaud.productivity.api.category.CategoryRepository
import io.github.josephmichaud.productivity.api.error.InvalidRequestException
import io.github.josephmichaud.productivity.api.error.NotFoundException
import io.github.josephmichaud.productivity.api.history.TicketAction
import io.github.josephmichaud.productivity.api.history.TicketHistory
import io.github.josephmichaud.productivity.api.history.TicketHistoryRepository
import io.github.josephmichaud.productivity.api.plan.DailyPlanRepository
import io.github.josephmichaud.productivity.shared.TicketStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

@Service
@Transactional
class TicketService(
    private val ticketRepository: TicketRepository,
    private val categoryRepository: CategoryRepository,
    private val historyRepository: TicketHistoryRepository,
    private val planRepository: DailyPlanRepository,
    private val jdbcClient: JdbcClient,
    private val clock: Clock,
) {

    fun create(request: CreateTicketRequest): TicketResponse {
        val category = categoryRepository.findByCategoryKey(request.category.uppercase())
            ?: throw NotFoundException("Category ${request.category} not found")
        val parent = request.parentKey?.let { findByKey(it) }
        if (parent != null && parent.category.categoryId != category.categoryId) {
            throw InvalidRequestException("Parent ${parent.key} is in a different category")
        }

        val ticket = Ticket(
            category = category,
            ticketNumber = claimNextNumber(category),
            type = request.type,
            name = request.name.trim(),
            status = request.status,
            parent = parent,
            description = request.description,
            estimateMinutes = request.estimateMinutes,
            completedAt = if (request.status == TicketStatus.DONE) Instant.now(clock) else null,
        )
        ticketRepository.save(ticket)
        historyRepository.save(TicketHistory(ticket, TicketAction.CREATED))
        return TicketResponse.from(ticket)
    }

    @Transactional(readOnly = true)
    fun get(key: String): TicketResponse = TicketResponse.from(findByKey(key))

    @Transactional(readOnly = true)
    fun list(statuses: Collection<TicketStatus>?, categoryKey: String?): List<TicketResponse> =
        ticketRepository.search(
            statuses = statuses?.takeIf { it.isNotEmpty() } ?: TicketStatus.entries,
            categoryKey = categoryKey?.uppercase(),
        ).map(TicketResponse::from)

    /**
     * Applies a JSON Merge Patch: a field left out stays the same, a field sent as null is cleared
     * (where that's allowed), and a field with a value is set.
     */
    /** Applies only the fields the request includes; see UpdateTicketRequest for what null means. */
    fun update(key: String, request: UpdateTicketRequest): TicketResponse {
        val ticket = findByKey(key)

        request.name?.let { name -> change(ticket, "name", ticket.name, name.trim()) { ticket.name = it } }
        request.type?.let { type -> change(ticket, "type", ticket.type, type) { ticket.type = it } }
        request.description.ifPresent { description ->
            change(ticket, "description", ticket.description, description) { ticket.description = it }
        }
        request.estimateMinutes.ifPresent { estimate ->
            change(ticket, "estimateMinutes", ticket.estimateMinutes, estimate) { ticket.estimateMinutes = it }
        }
        request.parentKey.ifPresent { parentKey ->
            val newParent = parentKey?.let(::findByKey)
            validateParent(ticket, newParent)
            change(ticket, "parentKey", ticket.parent?.key, newParent?.key) { ticket.parent = newParent }
        }
        request.status?.let { changeStatus(ticket, it) }

        ticketRepository.flush() // so updatedAt in the response reflects this change
        return TicketResponse.from(ticket)
    }

    private fun findByKey(key: String): Ticket {
        val match = KEY_PATTERN.matchEntire(key.uppercase()) ?: throw InvalidRequestException("Malformed ticket key: $key")
        val (categoryKey, number) = match.destructured
        return ticketRepository.findByKey(categoryKey, number.toInt()) ?: throw NotFoundException("Ticket $key not found")
    }

    /** Takes the category's next ticket number in the same transaction as the insert. */
    private fun claimNextNumber(category: Category): Int =
        jdbcClient.sql(
            """
            UPDATE categories SET next_ticket_number = next_ticket_number + 1
            WHERE category_id = :categoryId
            RETURNING next_ticket_number - 1
            """
        )
            .param("categoryId", category.categoryId)
            .query(Int::class.javaObjectType)
            .single()

    private fun changeStatus(ticket: Ticket, newStatus: TicketStatus) {
        val oldStatus = ticket.status
        if (oldStatus == newStatus) return
        val ticketId = ticket.ticketId!!

        if (newStatus == TicketStatus.DONE) {
            val now = Instant.now(clock)
            ticket.completedAt = now
            planRepository.setCompleted(ticketId, LocalDate.ofInstant(now, clock.zone), true)
        } else if (oldStatus == TicketStatus.DONE) {
            ticket.completedAt?.let { planRepository.setCompleted(ticketId, LocalDate.ofInstant(it, clock.zone), false) }
            ticket.completedAt = null
        }

        ticket.status = newStatus
        historyRepository.save(TicketHistory(ticket, TicketAction.STATUS_CHANGED, "status", oldStatus.name, newStatus.name))
    }


    private fun validateParent(ticket: Ticket, newParent: Ticket?) {
        if (newParent == null) return
        if (newParent.category.categoryId != ticket.category.categoryId) {
            throw InvalidRequestException("Parent ${newParent.key} is in a different category")
        }
        // Walk up from the new parent; reaching this ticket means the change would create a loop
        var ancestor: Ticket? = newParent
        while (ancestor != null) {
            if (ancestor.ticketId == ticket.ticketId) {
                throw InvalidRequestException("${newParent.key} can't be the parent of ${ticket.key}: it would create a loop")
            }
            ancestor = ancestor.parent
        }
    }

    /** If the value changed, records it in the history and applies it. */
    private fun <T> change(ticket: Ticket, field: String, oldValue: T, newValue: T, apply: (T) -> Unit) {
        if (oldValue == newValue) return
        historyRepository.save(TicketHistory(ticket, TicketAction.UPDATED, field, oldValue?.toString(), newValue?.toString()))
        apply(newValue)
    }

    private companion object {
        val KEY_PATTERN = Regex("""([A-Z][A-Z0-9]{1,9})-(\d{1,9})""")
    }
}
