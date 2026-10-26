package io.github.josephmichaud.productivity.api.plan

import jakarta.validation.Valid
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("/api/plan")
class PlanController(private val planService: PlanService) {

    @GetMapping("/{date}")
    fun get(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate): List<PlanEntryResponse> =
        planService.get(date)

    @PutMapping("/{date}")
    fun replace(
        @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate,
        @Valid @RequestBody request: UpdatePlanRequest,
    ): List<PlanEntryResponse> = planService.replace(date, request)
}
