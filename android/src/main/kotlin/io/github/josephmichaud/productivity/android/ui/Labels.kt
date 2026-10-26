package io.github.josephmichaud.productivity.android.ui

import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType

// Display text for values shown on more than one screen

fun typeLabel(type: TicketType): String = type.name.lowercase().replaceFirstChar(Char::uppercase)

fun statusLabel(status: TicketStatus): String = when (status) {
    TicketStatus.BACKLOG -> "Backlog"
    TicketStatus.TODO -> "To-Do"
    TicketStatus.IN_PROGRESS -> "In Progress"
    TicketStatus.DONE -> "Done"
}

/** e.g. 150 -> "2h 30m", 120 -> "2h", 30 -> "30m". */
fun durationLabel(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> "${rest}m"
        rest == 0 -> "${hours}h"
        else -> "${hours}h ${rest}m"
    }
}
