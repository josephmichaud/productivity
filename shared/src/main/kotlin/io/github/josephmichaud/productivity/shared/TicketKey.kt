package io.github.josephmichaud.productivity.shared

/** Formats a ticket's display key, e.g. ("BUFFER", 1) -> "BUFFER-001". */
fun ticketKey(categoryKey: String, ticketNumber: Int): String =
    "$categoryKey-${ticketNumber.toString().padStart(3, '0')}"
