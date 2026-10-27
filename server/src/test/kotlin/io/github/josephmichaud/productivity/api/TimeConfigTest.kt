package io.github.josephmichaud.productivity.api

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.time.Clock
import java.time.ZoneId

/** Just TimeConfig on its own, without starting the whole app or a database. */
class TimeConfigTest {

    private val runner = ApplicationContextRunner().withUserConfiguration(TimeConfig::class.java)

    @Test
    fun `buffer time-zone sets what today means`() {
        runner.withPropertyValues("buffer.time-zone=America/New_York").run {
            assertThat(it.getBean(Clock::class.java).zone).isEqualTo(ZoneId.of("America/New_York"))
        }
    }

    @Test
    fun `without a setting, the machine's time zone is used`() {
        runner.run {
            assertThat(it.getBean(Clock::class.java).zone).isEqualTo(ZoneId.systemDefault())
        }
    }
}
