package io.github.josephmichaud.productivity.api

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class TimeConfig {
    /** Decides what "today" means. Uses the machine's time zone until the server is hosted. */
    @Bean
    fun clock(): Clock = Clock.systemDefaultZone()
}
