package io.github.josephmichaud.productivity.api.ticket

import io.github.josephmichaud.productivity.shared.TicketStatus
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

@RestController
@RequestMapping("/api/tickets")
class TicketController(private val ticketService: TicketService) {

    @PostMapping
    fun create(@Valid @RequestBody request: CreateTicketRequest): ResponseEntity<TicketResponse> {
        val ticket = ticketService.create(request)
        return ResponseEntity.created(URI.create("/api/tickets/${ticket.key}")).body(ticket)
    }

    @GetMapping
    fun list(
        @RequestParam(required = false) status: List<TicketStatus>?,
        @RequestParam(required = false) category: String?,
    ): List<TicketResponse> = ticketService.list(status, category)

    @GetMapping("/{key}")
    fun get(@PathVariable key: String): TicketResponse = ticketService.get(key)

    @PatchMapping("/{key}", consumes = [MediaType.APPLICATION_JSON_VALUE, "application/merge-patch+json"])
    fun update(@PathVariable key: String, @Valid @RequestBody request: UpdateTicketRequest): TicketResponse =
        ticketService.update(key, request)
}
