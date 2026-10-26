package io.github.josephmichaud.productivity.api.plan

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface DailyPlanRepository : JpaRepository<DailyPlanEntry, DailyPlanId> {

    @Modifying
    @Query(
        """
        update DailyPlanEntry e set e.completed = :completed
        where e.id.ticketId = :ticketId and e.id.planDate = :planDate
        """
    )
    fun setCompleted(
        @Param("ticketId") ticketId: Int,
        @Param("planDate") planDate: LocalDate,
        @Param("completed") completed: Boolean,
    ): Int
}
