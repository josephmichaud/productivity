package io.github.josephmichaud.productivity.android.api

import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Checks the JSON the app sends matches what the server's POST /api/tickets expects. */
class ApiModelsTest {

    private fun encode(request: CreateTicketRequest): JsonObject =
        ApiClient.json.encodeToJsonElement(CreateTicketRequest.serializer(), request).jsonObject

    @Test
    fun `fields left at their defaults are not sent, so the server applies its own`() {
        val json = encode(CreateTicketRequest(name = "Buy milk"))

        assertEquals(setOf("name"), json.keys)
    }

    @Test
    fun `every field set in the form is sent with the server's names and values`() {
        val json = encode(
            CreateTicketRequest(
                name = "Practice wall jumps",
                category = "LOCKET",
                type = TicketType.STORY,
                status = TicketStatus.TODO,
                description = "Sandbox, 20 minutes",
                estimateMinutes = 30,
            )
        )

        assertEquals("Practice wall jumps", json.getValue("name").jsonPrimitive.content)
        assertEquals("LOCKET", json.getValue("category").jsonPrimitive.content)
        assertEquals("STORY", json.getValue("type").jsonPrimitive.content)
        assertEquals("TODO", json.getValue("status").jsonPrimitive.content)
        assertEquals("Sandbox, 20 minutes", json.getValue("description").jsonPrimitive.content)
        assertEquals(30, json.getValue("estimateMinutes").jsonPrimitive.int)
    }
}
