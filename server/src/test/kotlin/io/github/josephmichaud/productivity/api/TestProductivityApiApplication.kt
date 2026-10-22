package io.github.josephmichaud.productivity.api

import org.springframework.boot.fromApplication
import org.springframework.boot.with


fun main(args: Array<String>) {
    fromApplication<ProductivityApiApplication>().with(TestcontainersConfiguration::class).run(*args)
}
