package io.github.josephmichaud.productivity.api.plan

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface DailyPlanRepository : JpaRepository<DailyPlanEntry, DailyPlanId> {

    @Query(
        """
        select e from DailyPlanEntry e
        join fetch e.ticket t
        join fetch t.category c
        left join fetch t.parent
        where e.id.planDate = :planDate
          and t.archivedAt is null
        order by c.categoryKey, t.ticketNumber
        """
    )
    fun findByPlanDate(@Param("planDate") planDate: LocalDate): List<DailyPlanEntry>
}
