package io.github.josephmichaud.productivity.api

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class ProductivityApiApplication

fun main(args: Array<String>) {
    runApplication<ProductivityApiApplication>(*args)
}
