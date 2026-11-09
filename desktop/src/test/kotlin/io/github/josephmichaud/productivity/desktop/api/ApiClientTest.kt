package io.github.josephmichaud.productivity.desktop.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiClientTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val server = MockWebServer()

    @AfterTest
    fun stopServer() = server.shutdown()

    /**
     * Builds the real Retrofit client, which checks every BufferApi method's signature.
     * Screen tests use a fake API, so without this a signature Retrofit can't handle
     * would only show up as an error in the running app.
     */
    @Test
    fun `every BufferApi method is one Retrofit can call`() {
        // Throws IllegalArgumentException naming the method if any is invalid
        createBufferApi("http://localhost:8080/", json, "token")
    }

    @Test
    fun `every request carries the API token`() = runTest {
        server.enqueue(MockResponse().setBody("[]").setHeader("Content-Type", "application/json"))
        val api = createBufferApi(server.url("/").toString(), json, "secret-token")

        api.categories()

        assertEquals("Bearer secret-token", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `a new ticket is posted with only the fields that differ from the defaults`() = runTest {
        server.enqueue(
            MockResponse()
                .setBody("""{"key":"WORK-001","category":"WORK","type":"TASK","status":"BACKLOG","name":"Write report"}""")
                .setHeader("Content-Type", "application/json")
        )
        val api = createBufferApi(server.url("/").toString(), json, "token")

        val ticket = api.createTicket(CreateTicketRequest(name = "Write report", category = "WORK"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/tickets", request.path)
        assertEquals("""{"name":"Write report","category":"WORK"}""", request.body.readUtf8())
        assertEquals("WORK-001", ticket.key)
    }

    @Test
    fun `an edit sends only its changes, with null to clear a field`() = runTest {
        server.enqueue(
            MockResponse()
                .setBody("""{"key":"WORK-001","category":"WORK","type":"TASK","status":"TODO","name":"Write report"}""")
                .setHeader("Content-Type", "application/json")
        )
        val api = createBufferApi(server.url("/").toString(), json, "token")

        api.updateTicket("WORK-001", buildJsonObject {
            put("name", "Write report")
            put("description", null as String?)
        })

        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("/api/tickets/WORK-001", request.path)
        assertEquals("""{"name":"Write report","description":null}""", request.body.readUtf8())
    }

    @Test
    fun `waits long enough for the hosted server to wake up`() {
        assertEquals(30_000, createHttpClient("token").readTimeoutMillis)
    }
}
