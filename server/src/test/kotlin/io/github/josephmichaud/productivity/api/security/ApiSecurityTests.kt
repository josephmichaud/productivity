package io.github.josephmichaud.productivity.api.security

import io.github.josephmichaud.productivity.api.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.test.web.servlet.assertj.MockMvcTester

/** Without ApiTokenTestConfiguration, so each request sends exactly the header the test gives it. */
@Import(TestcontainersConfiguration::class)
@SpringBootTest
@AutoConfigureMockMvc
class ApiSecurityTests {

    @Autowired
    lateinit var mvc: MockMvcTester

    @Value("\${buffer.api-token}")
    lateinit var apiToken: String

    @Test
    fun `a request without a token is rejected with 401 and asked for a bearer token`() {
        val result = mvc.get().uri("/api/categories").exchange()

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED)
            .bodyJson().apply {
                extractingPath("$.status").isEqualTo(401)
                extractingPath("$.detail").isEqualTo("Missing or invalid API token")
            }
        // e.g. `Bearer resource_metadata="…"`; no error, since no token was sent
        assertThat(result.response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
            .startsWith("Bearer")
            .doesNotContain("error=")
    }

    @Test
    fun `a wrong token is rejected as an invalid token`() {
        val result = mvc.get().uri("/api/categories").header(HttpHeaders.AUTHORIZATION, "Bearer wrong-token").exchange()

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED)
        assertThat(result.response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
            .startsWith("Bearer")
            .contains("error=\"invalid_token\"")
    }

    @Test
    fun `the right token without Bearer, or a malformed header, is rejected`() {
        assertThat(mvc.get().uri("/api/categories").header(HttpHeaders.AUTHORIZATION, apiToken))
            .hasStatus(HttpStatus.UNAUTHORIZED)
        assertThat(mvc.get().uri("/api/categories").header(HttpHeaders.AUTHORIZATION, "Bearer has spaces!"))
            .hasStatus(HttpStatus.UNAUTHORIZED)
    }

    @Test
    fun `the right token is let through`() {
        assertThat(mvc.get().uri("/api/categories").header(HttpHeaders.AUTHORIZATION, "Bearer $apiToken"))
            .hasStatusOk()
    }

    @Test
    fun `writes are protected too`() {
        assertThat(
            mvc.post().uri("/api/tickets").contentType("application/json").content("""{"name": "Sneaky"}""")
        ).hasStatus(HttpStatus.UNAUTHORIZED)
    }

    @Test
    fun `the health check works without a token, for hosting platforms`() {
        assertThat(mvc.get().uri("/actuator/health")).hasStatusOk()
    }
}
