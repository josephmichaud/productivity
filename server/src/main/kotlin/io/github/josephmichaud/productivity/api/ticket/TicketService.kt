package io.github.josephmichaud.productivity.api.ticket

import io.github.josephmichaud.productivity.api.category.Category
import io.github.josephmichaud.productivity.api.category.CategoryRepository
import io.github.josephmichaud.productivity.api.error.InvalidRequestException
import io.github.josephmichaud.productivity.api.error.NotFoundException
import io.github.josephmichaud.productivity.api.history.TicketAction
import io.github.josephmichaud.productivity.api.history.TicketHistory
import io.github.josephmichaud.productivity.api.history.TicketHistoryRepository
import io.github.josephmichaud.productivity.shared.TicketStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant

@Service
@Transactional
class TicketService(
    private val ticketRepository: TicketRepository,
    private val categoryRepository: CategoryRepository,
    private val historyRepository: TicketHistoryRepository,
    private val jdbcClient: JdbcClient,
    private val clock: Clock,
) {

    fun create(request: CreateTicketRequest): TicketResponse {
        val category = categoryRepository.findByCategoryKey(request.category.uppercase())
            ?: throw NotFoundException("Category ${request.category} not found")
        val parent = request.parentKey?.let { findTicket(it) }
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
    fun get(key: String): TicketResponse = TicketResponse.from(findTicket(key))

    @Transactional(readOnly = true)
    fun list(statuses: Collection<TicketStatus>?, categoryKey: String?, archived: Boolean = false): List<TicketResponse> =
        ticketRepository.search(
            statuses = statuses?.takeIf { it.isNotEmpty() } ?: TicketStatus.entries,
            categoryKey = categoryKey?.uppercase(),
            archived = archived,
        ).map(TicketResponse::from)

    /**
     * Hides the ticket and everything under it from normal views. Children go too, so none is left
     * showing without its parent. Already archived tickets are left as they are.
     */
    fun archive(key: String) {
        val now = Instant.now(clock)
        withDescendants(findTicket(key)).filter { it.archivedAt == null }.forEach { ticket ->
            ticket.archivedAt = now
            historyRepository.save(TicketHistory(ticket, TicketAction.ARCHIVED))
        }
    }

    /**
     * Brings back the ticket and everything under it, plus any archived parents above it, so it
     * shows in its place rather than without its parent.
     */
    fun unarchive(key: String) {
        val ticket = findTicket(key)
        (withDescendants(ticket) + ancestors(ticket)).filter { it.archivedAt != null }.forEach {
            it.archivedAt = null
            historyRepository.save(TicketHistory(it, TicketAction.UNARCHIVED))
        }
    }

    /**
     * Adds [minutes] worked to the ticket's running total and records the entry in its history, so the
     * total can always be rebuilt from the entries. Negative minutes correct an earlier entry.
     */
    fun logTime(key: String, minutes: Int): TicketResponse {
        if (minutes == 0) throw InvalidRequestException("Log some time: minutes can't be 0")
        val ticket = findTicket(key)
        val total = ticket.timeSpentMinutes + minutes
        if (total < 0) throw InvalidRequestException("${ticket.key} only has ${ticket.timeSpentMinutes} minutes logged")
        ticket.timeSpentMinutes = total
        historyRepository.save(TicketHistory(ticket, TicketAction.TIME_LOGGED, minutesDelta = minutes))
        ticketRepository.flush() // so updatedAt in the response reflects this change
        return TicketResponse.from(ticket)
    }

    /**
     * Permanently deletes an archived ticket. The database deletes everything under it, and their
     * history and day picks, with it, so it's only allowed once all of that is archived.
     */
    fun delete(key: String) {
        val ticket = findTicket(key)
        val notArchived = withDescendants(ticket).filter { it.archivedAt == null }
        if (notArchived.isNotEmpty()) {
            throw InvalidRequestException("Only archived tickets can be deleted: archive ${notArchived.joinToString { it.key }} first")
        }
        // Straight to the database, whose ON DELETE CASCADE does the rest. Removing it through JPA
        // would trip over history rows already loaded that still point at it.
        ticketRepository.flush()
        jdbcClient.sql("DELETE FROM tickets WHERE ticket_id = :ticketId").param("ticketId", ticket.ticketId).update()
    }

    /**
     * Applies a JSON Merge Patch: a field left out stays the same, a field sent as null is cleared
     * (where that's allowed), and a field with a value is set.
     */
    /** Applies only the fields the request includes; see UpdateTicketRequest for what null means. */
    fun update(key: String, request: UpdateTicketRequest): TicketResponse {
        val ticket = findTicket(key)

        request.name?.let { name -> change(ticket, "name", ticket.name, name.trim()) { ticket.name = it } }
        request.type?.let { type -> change(ticket, "type", ticket.type, type) { ticket.type = it } }
        request.description.ifPresent { description ->
            change(ticket, "description", ticket.description, description) { ticket.description = it }
        }
        request.estimateMinutes.ifPresent { estimate ->
            change(ticket, "estimateMinutes", ticket.estimateMinutes, estimate) { ticket.estimateMinutes = it }
        }
        request.parentKey.ifPresent { parentKey ->
            val newParent = parentKey?.let(::findTicket)
            validateParent(ticket, newParent)
            change(ticket, "parentKey", ticket.parent?.key, newParent?.key) { ticket.parent = newParent }
        }
        request.status?.let { changeStatus(ticket, it) }

        ticketRepository.flush() // so updatedAt in the response reflects this change
        return TicketResponse.from(ticket)
    }

    /** Finds a ticket by its key, e.g. WORK-004 or work-4. Also used by other services. */
    fun findTicket(key: String): Ticket {
        val match = KEY_PATTERN.matchEntire(key.uppercase()) ?: throw InvalidRequestException("Malformed ticket key: $key")
        val (categoryKey, number) = match.destructured
        return ticketRepository.findByKey(categoryKey, number.toInt()) ?: throw NotFoundException("Ticket $key not found")
    }

    /** The ticket, then its children, their children and so on. */
    private fun withDescendants(ticket: Ticket): List<Ticket> =
        listOf(ticket) + ticketRepository.findByParent(ticket).flatMap(::withDescendants)

    /** The ticket's parent, its parent and so on up to the top. */
    private fun ancestors(ticket: Ticket): List<Ticket> = generateSequence(ticket.parent) { it.parent }.toList()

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

        if (newStatus == TicketStatus.DONE) {
            ticket.completedAt = Instant.now(clock)
        } else if (oldStatus == TicketStatus.DONE) {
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
