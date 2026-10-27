package io.github.josephmichaud.productivity.desktop.api

import kotlinx.serialization.json.Json
import kotlin.test.Test

/**
 * Builds the real Retrofit client, which checks every BufferApi method's signature.
 * Screen tests use a fake API, so without this a signature Retrofit can't handle
 * would only show up as an error in the running app.
 */
class ApiClientTest {

    @Test
    fun `every BufferApi method is one Retrofit can call`() {
        // Throws IllegalArgumentException naming the method if any is invalid
        createBufferApi("http://localhost:8080/", Json { ignoreUnknownKeys = true })
    }
}
