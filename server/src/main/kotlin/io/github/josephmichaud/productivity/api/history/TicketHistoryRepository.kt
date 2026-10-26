package io.github.josephmichaud.productivity.api.history

import org.springframework.data.jpa.repository.JpaRepository

interface TicketHistoryRepository : JpaRepository<TicketHistory, Int>
