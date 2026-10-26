package io.github.josephmichaud.productivity.api.plan

import io.github.josephmichaud.productivity.api.ticket.TicketService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
@Transactional
class PlanService(
    private val planRepository: DailyPlanRepository,
    private val ticketService: TicketService,
) {

    @Transactional(readOnly = true)
    fun get(date: LocalDate): List<PlanEntryResponse> =
        planRepository.findByPlanDate(date).map(PlanEntryResponse::from)

    /**
     * Makes the day's picks exactly the given tickets: new ones are added, missing ones removed,
     * and ones already picked are kept.
     */
    fun replace(date: LocalDate, request: UpdatePlanRequest): List<PlanEntryResponse> {
        // Look up every ticket first, so an unknown key fails before anything changes
        val wanted = request.tickets.map(ticketService::findTicket).distinctBy { it.ticketId }
        val wantedIds = wanted.map { it.ticketId!! }.toSet()

        val existing = planRepository.findByPlanDate(date)
        planRepository.deleteAll(existing.filter { it.id.ticketId !in wantedIds })

        val existingIds = existing.map { it.id.ticketId }.toSet()
        val added = wanted
            .filter { it.ticketId !in existingIds }
            .map { DailyPlanEntry(DailyPlanId(date, it.ticketId!!), it) }
        planRepository.saveAll(added)

        planRepository.flush()
        return get(date)
    }
}
