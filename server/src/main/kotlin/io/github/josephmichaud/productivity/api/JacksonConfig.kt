package io.github.josephmichaud.productivity.api

import org.openapitools.jackson.nullable.JsonNullableJackson3Module
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class JacksonConfig {
    /** Lets request classes use JsonNullable to tell a field left out apart from a field sent as null. */
    @Bean
    fun jsonNullableModule() = JsonNullableJackson3Module()
}
