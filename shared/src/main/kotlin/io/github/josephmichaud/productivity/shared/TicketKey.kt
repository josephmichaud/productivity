package io.github.josephmichaud.productivity.shared

/** Formats a ticket's display key, e.g. ("WORK", 1) -> "WORK-001". */
fun ticketKey(categoryKey: String, ticketNumber: Int): String =
    "$categoryKey-${ticketNumber.toString().padStart(3, '0')}"
