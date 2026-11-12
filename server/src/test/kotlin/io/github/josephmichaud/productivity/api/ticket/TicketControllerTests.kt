package io.github.josephmichaud.productivity.api.ticket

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
class TicketControllerTests {

    @Autowired
    lateinit var mvc: MockMvcTester

    @Autowired
    lateinit var jdbcClient: JdbcClient

    @BeforeEach
    fun setUpCategories() {
        jdbcClient.sql(
            """
            INSERT INTO categories (category_key, name)
            VALUES ('INBOX', 'Inbox'), ('WORK', 'Work'), ('HOME', 'Home')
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
    fun `create accepts the BUG type, which the database allows`() {
        val result = post("""{"name": "Fix login crash", "category": "WORK", "type": "BUG"}""")

        assertThat(result).hasStatus(HttpStatus.CREATED)
            .bodyJson().extractingPath("$.type").isEqualTo("BUG")
    }

    @Test
    fun `create numbers tickets separately per category`() {
        post("""{"name": "First", "category": "WORK"}""")
        post("""{"name": "Second", "category": "WORK"}""")
        val result = post("""{"name": "Other", "category": "HOME"}""")

        assertThat(result).bodyJson().extractingPath("$.key").isEqualTo("HOME-001")
        assertThat(mvc.get().uri("/api/tickets/WORK-002")).hasStatusOk()
    }

    @Test
    fun `create with a parent in the same category`() {
        post("""{"name": "Epic", "category": "WORK", "type": "EPIC"}""")
        val result = post("""{"name": "Story", "category": "WORK", "type": "TASK", "parentKey": "WORK-001"}""")

        assertThat(result).hasStatus(HttpStatus.CREATED)
            .bodyJson().extractingPath("$.parentKey").isEqualTo("WORK-001")
    }

    @Test
    fun `create rejects a parent from another category`() {
        post("""{"name": "Epic", "category": "WORK", "type": "EPIC"}""")

        assertThat(post("""{"name": "Story", "category": "HOME", "parentKey": "WORK-001"}"""))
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
        post("""{"name": "Thing", "category": "WORK"}""")

        assertThat(mvc.get().uri("/api/tickets/work-1")).hasStatusOk()
            .bodyJson().extractingPath("$.key").isEqualTo("WORK-001")
    }

    @Test
    fun `get returns 404 for an unknown ticket and 400 for a malformed key`() {
        assertThat(mvc.get().uri("/api/tickets/WORK-999")).hasStatus(HttpStatus.NOT_FOUND)
        assertThat(mvc.get().uri("/api/tickets/not-a-key")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    // --- GET /api/tickets ---

    @Test
    fun `list filters by status and category`() {
        post("""{"name": "Backlog one", "category": "WORK"}""")
        post("""{"name": "To-do one", "category": "WORK", "status": "TODO"}""")
        post("""{"name": "Other category", "category": "HOME", "status": "TODO"}""")

        assertThat(mvc.get().uri("/api/tickets?status=TODO&category=WORK")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("WORK-002")
        assertThat(mvc.get().uri("/api/tickets?status=TODO")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("HOME-001", "WORK-002")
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
        post("""{"name": "Epic", "category": "WORK", "type": "EPIC"}""")
        post("""{"name": "Story", "category": "WORK", "type": "TASK", "parentKey": "WORK-001"}""")

        assertThat(patch("WORK-002", """{"parentKey": null}""")).hasStatusOk()
            .bodyJson().extractingPath("$.parentKey").isNull()
    }

    @Test
    fun `patch to DONE sets completedAt, and moving back clears it`() {
        post("""{"name": "Thing", "status": "TODO"}""")

        assertThat(patch("INBOX-001", """{"status": "DONE"}""")).hasStatusOk()
            .bodyJson().extractingPath("$.completedAt").isNotNull()
        assertThat(historyActions("INBOX", 1)).containsExactly("CREATED", "STATUS_CHANGED")

        assertThat(patch("INBOX-001", """{"status": "TODO"}""")).hasStatusOk()
            .bodyJson().extractingPath("$.completedAt").isNull()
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
        post("""{"name": "Epic", "category": "WORK", "type": "EPIC"}""")
        post("""{"name": "Story", "category": "WORK", "type": "TASK", "parentKey": "WORK-001"}""")

        assertThat(patch("WORK-001", """{"parentKey": "WORK-002"}""")).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(patch("WORK-001", """{"parentKey": "WORK-001"}""")).hasStatus(HttpStatus.BAD_REQUEST)
    }

    // --- logging time ---

    @Test
    fun `logged time adds up, and each entry is in the history`() {
        post("""{"name": "Write report", "category": "WORK"}""")

        assertThat(logTime("WORK-001", 90)).hasStatusOk().bodyJson().extractingPath("$.timeSpentMinutes").isEqualTo(90)
        assertThat(logTime("WORK-001", 45)).hasStatusOk().bodyJson().extractingPath("$.timeSpentMinutes").isEqualTo(135)
        assertThat(logTime("WORK-001", -15)).hasStatusOk().bodyJson().extractingPath("$.timeSpentMinutes").isEqualTo(120)

        assertThat(historyActions("WORK", 1)).containsExactly("CREATED", "TIME_LOGGED", "TIME_LOGGED", "TIME_LOGGED")
        val deltas = jdbcClient.sql("SELECT minutes_delta FROM ticket_history WHERE action = 'TIME_LOGGED' ORDER BY ticket_history_id")
            .query(Int::class.javaObjectType).list()
        assertThat(deltas).containsExactly(90, 45, -15)
    }

    @Test
    fun `logging time rejects zero, more than a day, a total below zero and an unknown ticket`() {
        post("""{"name": "Write report", "category": "WORK"}""")
        logTime("WORK-001", 30)

        assertThat(logTime("WORK-001", 0)).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(logTime("WORK-001", 24 * 60 + 1)).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(logTime("WORK-001", -31)).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(mvc.post().uri("/api/tickets/WORK-001/time").contentType(MediaType.APPLICATION_JSON).content("{}").exchange())
            .hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(logTime("WORK-999", 30)).hasStatus(HttpStatus.NOT_FOUND)

        assertThat(mvc.get().uri("/api/tickets/WORK-001")).bodyJson().extractingPath("$.timeSpentMinutes").isEqualTo(30)
    }

    // --- archiving and deleting ---

    @Test
    fun `archive hides a ticket and everything under it, which archived=true lists`() {
        post("""{"name": "Epic", "category": "WORK", "type": "EPIC"}""")
        post("""{"name": "Story", "category": "WORK", "type": "TASK", "parentKey": "WORK-001"}""")
        post("""{"name": "Subtask", "category": "WORK", "type": "SUBTASK", "parentKey": "WORK-002"}""")
        post("""{"name": "Other", "category": "WORK"}""")

        assertThat(mvc.post().uri("/api/tickets/WORK-001/archive").exchange()).hasStatus(HttpStatus.NO_CONTENT)

        assertThat(mvc.get().uri("/api/tickets")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("WORK-004")
        assertThat(mvc.get().uri("/api/tickets?archived=true")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("WORK-001", "WORK-002", "WORK-003")
        assertThat(historyActions("WORK", 3)).containsExactly("CREATED", "ARCHIVED")
    }

    @Test
    fun `archiving twice records it once`() {
        post("""{"name": "Report"}""")

        mvc.post().uri("/api/tickets/INBOX-001/archive").exchange()
        assertThat(mvc.post().uri("/api/tickets/INBOX-001/archive").exchange()).hasStatus(HttpStatus.NO_CONTENT)

        assertThat(historyActions("INBOX", 1)).containsExactly("CREATED", "ARCHIVED")
    }

    @Test
    fun `unarchive brings back a ticket, everything under it and its archived parents`() {
        post("""{"name": "Epic", "category": "WORK", "type": "EPIC"}""")
        post("""{"name": "Story", "category": "WORK", "type": "TASK", "parentKey": "WORK-001"}""")
        post("""{"name": "Subtask", "category": "WORK", "type": "SUBTASK", "parentKey": "WORK-002"}""")
        post("""{"name": "Sibling", "category": "WORK", "type": "TASK", "parentKey": "WORK-001"}""")
        mvc.post().uri("/api/tickets/WORK-001/archive").exchange()

        assertThat(mvc.post().uri("/api/tickets/WORK-002/unarchive").exchange()).hasStatus(HttpStatus.NO_CONTENT)

        // The sibling stays archived: only the story's own line up and down comes back
        assertThat(mvc.get().uri("/api/tickets")).hasStatusOk()
            .bodyJson().extractingPath("$[*].key").asArray().containsExactly("WORK-001", "WORK-002", "WORK-003")
        assertThat(historyActions("WORK", 1)).containsExactly("CREATED", "ARCHIVED", "UNARCHIVED")
    }

    @Test
    fun `delete removes an archived ticket and everything under it`() {
        post("""{"name": "Story", "category": "WORK", "type": "TASK"}""")
        post("""{"name": "Subtask", "category": "WORK", "type": "SUBTASK", "parentKey": "WORK-001"}""")
        mvc.post().uri("/api/tickets/WORK-001/archive").exchange()

        assertThat(mvc.delete().uri("/api/tickets/WORK-001").exchange()).hasStatus(HttpStatus.NO_CONTENT)

        assertThat(mvc.get().uri("/api/tickets/WORK-001")).hasStatus(HttpStatus.NOT_FOUND)
        assertThat(mvc.get().uri("/api/tickets/WORK-002")).hasStatus(HttpStatus.NOT_FOUND)
        assertThat(historyActions("WORK", 2)).isEmpty()
    }

    @Test
    fun `delete refuses a ticket that isn't archived, or has something under it that isn't`() {
        post("""{"name": "Story", "category": "WORK", "type": "TASK"}""")
        post("""{"name": "Subtask", "category": "WORK", "type": "SUBTASK", "parentKey": "WORK-001"}""")

        assertThat(mvc.delete().uri("/api/tickets/WORK-001").exchange()).hasStatus(HttpStatus.BAD_REQUEST)

        jdbcClient.sql("UPDATE tickets SET archived_at = now() WHERE name = 'Story'").update()
        assertThat(mvc.delete().uri("/api/tickets/WORK-001").exchange()).hasStatus(HttpStatus.BAD_REQUEST)
        assertThat(mvc.get().uri("/api/tickets/WORK-002")).hasStatusOk()
    }

    @Test
    fun `archived tickets drop out of day plans`() {
        post("""{"name": "Kept"}""")
        post("""{"name": "Archived"}""")
        mvc.put().uri("/api/plan/2026-10-27").contentType(MediaType.APPLICATION_JSON)
            .content("""{"tickets": ["INBOX-001", "INBOX-002"]}""").exchange()

        mvc.post().uri("/api/tickets/INBOX-002/archive").exchange()

        assertThat(mvc.get().uri("/api/plan/2026-10-27")).hasStatusOk()
            .bodyJson().extractingPath("$[*].ticket.key").asArray().containsExactly("INBOX-001")
    }

    // --- helpers ---

    private fun post(json: String) =
        mvc.post().uri("/api/tickets").contentType(MediaType.APPLICATION_JSON).content(json).exchange()

    private fun patch(key: String, json: String) =
        mvc.patch().uri("/api/tickets/$key").contentType(MediaType.APPLICATION_JSON).content(json).exchange()

    private fun logTime(key: String, minutes: Int) =
        mvc.post().uri("/api/tickets/$key/time").contentType(MediaType.APPLICATION_JSON).content("""{"minutes": $minutes}""").exchange()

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

}
