package io.github.josephmichaud.productivity.desktop.tickets

import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.shared.Nested
import io.github.josephmichaud.productivity.shared.nestUnderParents

/** One category's tickets, for a section of a list, each under its parent when that's listed too. */
data class TicketGroup(val categoryKey: String, val categoryName: String, val rows: List<Nested<TicketResponse>>) {
    val tickets: List<TicketResponse> get() = rows.map { it.item }
}

/** Sections by category name, keeping the server's ticket order within each apart from nesting. */
fun groupByCategory(tickets: List<TicketResponse>, categoryNames: Map<String, String>): List<TicketGroup> =
    tickets
        .groupBy { it.category }
        .map { (category, list) ->
            TicketGroup(category, categoryNames[category] ?: category, nestUnderParents(list, TicketResponse::key, TicketResponse::parentKey))
        }
        .sortedBy { it.categoryName }
