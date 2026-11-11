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
                name = "Practice guitar scales",
                category = "HOME",
                type = TicketType.BUG, // not the default, so it has to be sent
                status = TicketStatus.TODO,
                description = "20 minutes a day",
                estimateMinutes = 30,
            )
        )

        assertEquals("Practice guitar scales", json.getValue("name").jsonPrimitive.content)
        assertEquals("HOME", json.getValue("category").jsonPrimitive.content)
        assertEquals("BUG", json.getValue("type").jsonPrimitive.content)
        assertEquals("TODO", json.getValue("status").jsonPrimitive.content)
        assertEquals("20 minutes a day", json.getValue("description").jsonPrimitive.content)
        assertEquals(30, json.getValue("estimateMinutes").jsonPrimitive.int)
    }
}
