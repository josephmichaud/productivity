package io.github.josephmichaud.productivity.api.error

/** Something the request refers to doesn't exist, e.g. an unknown ticket key or category. */
class NotFoundException(message: String) : RuntimeException(message)

/** The request is understood but breaks a rule, e.g. a blank name or a parent loop. */
class InvalidRequestException(message: String) : RuntimeException(message)
