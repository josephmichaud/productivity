package io.github.josephmichaud.productivity.api.plan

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
class PlanControllerTests {

    @Autowired
    lateinit var mvc: MockMvcTester

    @Autowired
    lateinit var jdbcClient: JdbcClient

    private val date = "2026-10-24"

    @BeforeEach
    fun setUp() {
        jdbcClient.sql(
            "INSERT INTO categories (category_key, name) VALUES ('INBOX', 'Inbox'), ('WORK', 'Work'), ('HOME', 'Home')"
        ).update()
        createTicket("""{"name": "Write report", "category": "WORK", "status": "TODO"}""")   // WORK-001
        createTicket("""{"name": "Review budget", "category": "WORK", "status": "TODO"}""")     // WORK-002
        createTicket("""{"name": "Pay electric bill", "category": "HOME", "status": "TODO"}""") // HOME-001
    }

    // --- PUT and GET /api/plan/{date} ---

    @Test
    fun `put sets the day's picks and get returns them`() {
        assertThat(putPlan("""{"tickets": ["WORK-001", "HOME-001"]}""")).hasStatusOk()

        assertThat(mvc.get().uri("/api/plan/$date")).hasStatusOk().bodyJson().apply {
            extractingPath("$[*].ticket.key").asArray().containsExactly("HOME-001", "WORK-001")
            extractingPath("$[0].date").isEqualTo(date)
        }
    }

    @Test
    fun `put replaces the picks`() {
        putPlan("""{"tickets": ["WORK-001", "WORK-002"]}""")

        assertThat(putPlan("""{"tickets": ["WORK-002", "HOME-001"]}""")).hasStatusOk()
            .bodyJson().extractingPath("$[*].ticket.key").asArray().containsExactly("HOME-001", "WORK-002")
    }

    @Test
    fun `put ignores duplicate keys, including different spellings of the same key`() {
        assertThat(putPlan("""{"tickets": ["WORK-001", "work-1", "WORK-001"]}""")).hasStatusOk()
            .bodyJson().extractingPath("$[*].ticket.key").asArray().containsExactly("WORK-001")
    }

    @Test
    fun `put with an empty list clears the day`() {
        putPlan("""{"tickets": ["WORK-001"]}""")

        assertThat(putPlan("""{"tickets": []}""")).hasStatusOk()
            .bodyJson().extractingPath("$").asArray().isEmpty()
    }

    @Test
    fun `put with an unknown ticket returns 404 and leaves the plan unchanged`() {
        putPlan("""{"tickets": ["WORK-001"]}""")

        assertThat(putPlan("""{"tickets": ["HOME-001", "WORK-999"]}""")).hasStatus(HttpStatus.NOT_FOUND)
        assertThat(mvc.get().uri("/api/plan/$date")).hasStatusOk()
            .bodyJson().extractingPath("$[*].ticket.key").asArray().containsExactly("WORK-001")
    }

    @Test
    fun `malformed dates and missing tickets are rejected`() {
        assertThat(mvc.get().uri("/api/plan/tomorrow")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(putPlan("""{}""")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    // --- GET /api/categories ---

    @Test
    fun `categories are listed by key`() {
        assertThat(mvc.get().uri("/api/categories")).hasStatusOk().bodyJson().apply {
            extractingPath("$[*].key").asArray().containsExactly("HOME", "INBOX", "WORK")
            extractingPath("$[0].name").isEqualTo("Home")
        }
    }

    // --- helpers ---

    private fun createTicket(json: String) {
        assertThat(
            mvc.post().uri("/api/tickets").contentType(MediaType.APPLICATION_JSON).content(json)
        ).hasStatus(HttpStatus.CREATED)
    }

    private fun putPlan(json: String, planDate: String = date) =
        mvc.put().uri("/api/plan/$planDate").contentType(MediaType.APPLICATION_JSON).content(json).exchange()
}
