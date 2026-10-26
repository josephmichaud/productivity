package io.github.josephmichaud.productivity.api.ticket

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
import java.time.Clock
import java.time.LocalDate

@Import(TestcontainersConfiguration::class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional // each test's data is rolled back afterwards
class TicketControllerTests {

    @Autowired
    lateinit var mvc: MockMvcTester

    @Autowired
    lateinit var jdbcClient: JdbcClient

    @Autowired
    lateinit var clock: Clock

    @BeforeEach
    fun setUpCategories() {
        jdbcClient.sql(
            """
            INSERT INTO categories (category_key, name)
            VALUES ('INBOX', 'Inbox'), ('BUFFER', 'Buffer'), ('APPLE', 'Applying')
            """
        ).update()
    }

    // --- POST /api/tickets ---

    @Test
    fun `create uses INBOX, TASK and BACKLOG by default`() {
        val result = post("""{"name": "Buy milk"}""")

        assertThat(result).hasStatus(HttpStatus.CREATED)
            .headers().hasValue("Location", "/api/tickets/INBOX-001")
        assertThat(result).bodyJson().apply {
            extractingPath("$.key").isEqualTo("INBOX-001")
            extractingPath("$.category").isEqualTo("INBOX")
            extractingPath("$.type").isEqualTo("TASK")
            extractingPath("$.status").isEqualTo("BACKLOG")
        }
        assertThat(historyActions("INBOX", 1)).containsExactly("CREATED")
    }

    @Test
    fun `create numbers tickets separately per category`() {
        post("""{"name": "First", "category": "BUFFER"}""")
        post("""{"name": "Second", "category": "BUFFER"}""")
        val result = post("""{"name": "Other", "category": "APPLE"}""")

        assertThat(result).bodyJson().extractingPath("$.key").isEqualTo("APPLE-001")
        assertThat(mvc.get().uri("/api/tickets/BUFFER-002")).hasStatusOk()
    }

    @Test
    fun `create with a parent in the same category`() {
        post("""{"name": "Epic", "category": "BUFFER", "type": "EPIC"}""")
        val result = post("""{"name": "Story", "category": "BUFFER", "type": "STORY", "parentKey": "BUFFER-001"}""")

        assertThat(result).hasStatus(HttpStatus.CREATED)
            .bodyJson().extractingPath("$.parentKey").isEqualTo("BUFFER-001")
    }

    @Test
    fun `create rejects a parent from another category`() {
        post("""{"name": "Epic", "category": "BUFFER", "type": "EPIC"}""")

        assertThat(post("""{"name": "Story", "category": "APPLE", "parentKey": "BUFFER-001"}"""))
            .hasStatus(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `create rejects a missing or blank name`() {
        assertThat(post("""{}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(post("""{"name": "   "}""")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `create returns 404 for an unknown category`() {
        assertThat(post("""{"name": "Thing", "category": "NOPE"}""")).hasStatus(HttpStatus.NOT_FOUND)
    }

    // --- GET /api/tickets/{key} ---

    @Test
    fun `get accepts lowercase and unpadded keys`() {
        post("""{"name": "Thing", "category": "BUFFER"}""")

        assertThat(mvc.get().uri("/api/tickets/buffer-1")).hasStatusOk()
            .bodyJson().extractingPath("$.key").isEqualTo("BUFFER-001")
    }

    @Test
    fun `get returns 404 for an unknown ticket and 400 for a malformed key`() {
        assertThat(mvc.get().uri("/api/tickets/BUFFER-999")).hasStatus(HttpStatus.NOT_FOUND)
        assertThat(mvc.get().uri("/api/tickets/not-a-key")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    // --- GET /api/tickets ---

    @Test
    fun `list filters by status and category`() {
        post("""{"name": "Backlog one", "category": "BUFFER"}""")
        post("""{"name": "To-do one", "category": "BUFFER", "status": "TODO"}""")
        post("""{"name": "Other category", "category": "APPLE", "status": "TODO"}""")

        assertThat(mvc.get().uri("/api/tickets?status=TODO&category=BUFFER")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("BUFFER-002")
        assertThat(mvc.get().uri("/api/tickets?status=TODO")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("APPLE-001", "BUFFER-002")
    }

    @Test
    fun `list hides archived tickets`() {
        post("""{"name": "Visible"}""")
        post("""{"name": "Archived"}""")
        jdbcClient.sql("UPDATE tickets SET archived_at = now() WHERE name = 'Archived'").update()

        assertThat(mvc.get().uri("/api/tickets")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("INBOX-001")
    }

    // --- PATCH /api/tickets/{key} ---

    @Test
    fun `patch changes only the fields sent and records history`() {
        post("""{"name": "Old name", "description": "Keep me", "estimateMinutes": 30}""")

        val result = patch("INBOX-001", """{"name": "New name", "estimateMinutes": 45}""")

        assertThat(result).hasStatusOk().bodyJson().apply {
            extractingPath("$.name").isEqualTo("New name")
            extractingPath("$.estimateMinutes").isEqualTo(45)
            extractingPath("$.description").isEqualTo("Keep me")
        }
        assertThat(historyActions("INBOX", 1)).containsExactly("CREATED", "UPDATED", "UPDATED")
    }

    @Test
    fun `patch with null clears clearable fields and leaves the others unchanged`() {
        post("""{"name": "Thing", "description": "Remove me", "estimateMinutes": 30}""")

        assertThat(patch("INBOX-001", """{"name": null, "description": null, "estimateMinutes": null}""")).hasStatusOk()
            .bodyJson().apply {
                extractingPath("$.name").isEqualTo("Thing")
                extractingPath("$.description").isNull()
                extractingPath("$.estimateMinutes").isNull()
            }
    }

    @Test
    fun `patch with a null parentKey removes the parent`() {
        post("""{"name": "Epic", "category": "BUFFER", "type": "EPIC"}""")
        post("""{"name": "Story", "category": "BUFFER", "type": "STORY", "parentKey": "BUFFER-001"}""")

        assertThat(patch("BUFFER-002", """{"parentKey": null}""")).hasStatusOk()
            .bodyJson().extractingPath("$.parentKey").isNull()
    }

    @Test
    fun `patch to DONE sets completedAt and completes today's plan entry, and moving back undoes both`() {
        post("""{"name": "Thing", "status": "TODO"}""")
        val today = LocalDate.now(clock)
        jdbcClient.sql(
            "INSERT INTO daily_plan (plan_date, ticket_id) SELECT :today, ticket_id FROM tickets WHERE name = 'Thing'"
        ).param("today", today).update()

        assertThat(patch("INBOX-001", """{"status": "DONE"}""")).hasStatusOk()
            .bodyJson().extractingPath("$.completedAt").isNotNull()
        assertThat(planCompleted(today)).isTrue()
        assertThat(historyActions("INBOX", 1)).containsExactly("CREATED", "STATUS_CHANGED")

        assertThat(patch("INBOX-001", """{"status": "TODO"}""")).hasStatusOk()
            .bodyJson().extractingPath("$.completedAt").isNull()
        assertThat(planCompleted(today)).isFalse()
    }

    @Test
    fun `patch rejects unknown fields and a bad status`() {
        post("""{"name": "Thing"}""")

        assertThat(patch("INBOX-001", """{"nmae": "Typo"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(patch("INBOX-001", """{"status": "FINISHED"}""")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    /** CreateTicketRequest and UpdateTicketRequest each declare the rules; this catches them drifting apart. */
    @Test
    fun `create and patch enforce the same rules`() {
        assertThat(post("""{"name": "Thing", "estimateMinutes": -5}""")).hasStatus(HttpStatus.BAD_REQUEST)

        post("""{"name": "Thing"}""")
        assertThat(patch("INBOX-001", """{"estimateMinutes": -5}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(patch("INBOX-001", """{"name": "   "}""")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `patch rejects a parent change that would create a loop`() {
        post("""{"name": "Epic", "category": "BUFFER", "type": "EPIC"}""")
        post("""{"name": "Story", "category": "BUFFER", "type": "STORY", "parentKey": "BUFFER-001"}""")

        assertThat(patch("BUFFER-001", """{"parentKey": "BUFFER-002"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(patch("BUFFER-001", """{"parentKey": "BUFFER-001"}""")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    // --- helpers ---

    private fun post(json: String) =
        mvc.post().uri("/api/tickets").contentType(MediaType.APPLICATION_JSON).content(json).exchange()

    private fun patch(key: String, json: String) =
        mvc.patch().uri("/api/tickets/$key").contentType(MediaType.APPLICATION_JSON).content(json).exchange()

    private fun historyActions(categoryKey: String, ticketNumber: Int): List<String> =
        jdbcClient.sql(
            """
            SELECT h.action FROM ticket_history h
            JOIN tickets t ON t.ticket_id = h.ticket_id
            JOIN categories c ON c.category_id = t.category_id
            WHERE c.category_key = :categoryKey AND t.ticket_number = :ticketNumber
            ORDER BY h.ticket_history_id
            """
        )
            .param("categoryKey", categoryKey)
            .param("ticketNumber", ticketNumber)
            .query(String::class.java)
            .list()
            .filterNotNull()

    private fun planCompleted(date: LocalDate): Boolean =
        jdbcClient.sql("SELECT completed FROM daily_plan WHERE plan_date = :date")
            .param("date", date)
            .query(Boolean::class.javaObjectType)
            .single()
}
