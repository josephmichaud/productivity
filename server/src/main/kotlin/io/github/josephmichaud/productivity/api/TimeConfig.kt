package io.github.josephmichaud.productivity.api

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.time.ZoneId

@Configuration
class TimeConfig {

    /**
     * Decides what "today" means. Set buffer.time-zone (or BUFFER_TIME_ZONE) on servers, which
     * usually run on UTC; locally it falls back to the machine's own time zone.
     */
    @Bean
    fun clock(@Value("\${buffer.time-zone:}") timeZone: String): Clock {
        val zone = if (timeZone.isBlank()) ZoneId.systemDefault() else ZoneId.of(timeZone)
        log.info("Using time zone {} for \"today\"", zone)
        return Clock.system(zone)
    }

    private companion object {
        val log = LoggerFactory.getLogger(TimeConfig::class.java)
    }
}
