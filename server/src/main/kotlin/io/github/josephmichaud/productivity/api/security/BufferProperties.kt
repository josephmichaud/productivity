package io.github.josephmichaud.productivity.api.security

import jakarta.validation.constraints.NotBlank
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

/**
 * App settings under "buffer.*".
 *
 * [apiToken] comes from buffer.api-token, or the BUFFER_API_TOKEN environment variable. It's never
 * committed: locally it lives in the git-ignored server/config/application.properties, and on the
 * host in the platform's secret settings. The server refuses to start without one.
 */
@Validated
@ConfigurationProperties("buffer")
data class BufferProperties(
    @field:NotBlank(message = "must be set (buffer.api-token or the BUFFER_API_TOKEN environment variable)")
    val apiToken: String = "",
)
