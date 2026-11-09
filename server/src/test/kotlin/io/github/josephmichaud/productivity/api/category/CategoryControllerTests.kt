package io.github.josephmichaud.productivity.api.category

import io.github.josephmichaud.productivity.api.ApiTokenTestConfiguration
import io.github.josephmichaud.productivity.api.TestcontainersConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.assertj.MockMvcTester
import org.springframework.transaction.annotation.Transactional

@Import(TestcontainersConfiguration::class, ApiTokenTestConfiguration::class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional // each test's data is rolled back afterwards
class CategoryControllerTests {

    @Autowired
    lateinit var mvc: MockMvcTester

    @Autowired
    lateinit var jdbcClient: JdbcClient

    @BeforeEach
    fun setUpCategories() {
        jdbcClient.sql("INSERT INTO categories (category_key, name) VALUES ('INBOX', 'Inbox'), ('WORK', 'Work')").update()
    }

    @Test
    fun `list includes how many tickets each category has, leaving out archived ones`() {
        createTicket("""{"name": "Write report", "category": "WORK"}""")
        createTicket("""{"name": "Old report", "category": "WORK"}""")
        jdbcClient.sql("UPDATE tickets SET archived_at = now() WHERE name = 'Old report'").update()

        assertThat(mvc.get().uri("/api/categories")).hasStatusOk().bodyJson().apply {
            extractingPath("$[*].key").asArray().containsExactly("INBOX", "WORK")
            extractingPath("$[*].ticketCount").asArray().containsExactly(0, 1)
        }
    }

    @Test
    fun `create stores the key in uppercase, and new tickets can use it`() {
        val result = post("""{"key": "home", "name": "Home"}""")

        assertThat(result).hasStatus(HttpStatus.CREATED).headers().hasValue("Location", "/api/categories/HOME")
        assertThat(result).bodyJson().extractingPath("$.key").isEqualTo("HOME")
        assertThat(createTicket("""{"name": "Fix the shelf", "category": "HOME"}"""))
            .bodyJson().extractingPath("$.key").isEqualTo("HOME-001")
    }

    @Test
    fun `create rejects a bad or taken key and a taken name`() {
        assertThat(post("""{"key": "1AB", "name": "Starts with a digit"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(post("""{"key": "A", "name": "Too short"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(post("""{"key": "work", "name": "Job"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(post("""{"key": "JOB", "name": "work"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(post("""{"key": "JOB", "name": " "}""")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `changing the key changes every ticket key in the category`() {
        createTicket("""{"name": "Write report", "category": "WORK"}""")

        val result = patch("WORK", """{"key": "job", "name": "Job"}""")

        assertThat(result).hasStatusOk().bodyJson().apply {
            extractingPath("$.key").isEqualTo("JOB")
            extractingPath("$.name").isEqualTo("Job")
            extractingPath("$.ticketCount").isEqualTo(1)
        }
        assertThat(mvc.get().uri("/api/tickets/JOB-001")).hasStatusOk()
        assertThat(mvc.get().uri("/api/tickets/WORK-001")).hasStatus(HttpStatus.NOT_FOUND)
    }

    @Test
    fun `update rejects a taken key, a new Inbox key and an unknown category`() {
        assertThat(patch("WORK", """{"key": "INBOX"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(patch("INBOX", """{"key": "IN"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(patch("NOPE", """{"name": "Nope"}""")).hasStatus(HttpStatus.NOT_FOUND)

        // Renaming the Inbox is fine, and so is only changing a name's capitals
        assertThat(patch("INBOX", """{"name": "To sort"}""")).hasStatusOk()
        assertThat(patch("WORK", """{"name": "WORK"}""")).hasStatusOk()
    }

    private fun post(json: String) =
        mvc.post().uri("/api/categories").contentType(MediaType.APPLICATION_JSON).content(json).exchange()

    private fun patch(key: String, json: String) =
        mvc.patch().uri("/api/categories/$key").contentType(MediaType.APPLICATION_JSON).content(json).exchange()

    private fun createTicket(json: String) =
        mvc.post().uri("/api/tickets").contentType(MediaType.APPLICATION_JSON).content(json).exchange()
}
