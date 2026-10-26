package io.github.josephmichaud.productivity.api.plan

import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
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

    var completed: Boolean = false,
)
