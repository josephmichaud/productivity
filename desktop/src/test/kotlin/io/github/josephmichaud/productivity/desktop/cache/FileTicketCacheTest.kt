package io.github.josephmichaud.productivity.desktop.cache

import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class FileTicketCacheTest {

    private val folder: File = createTempDirectory("buffer-cache-test").toFile()
    private val cache = FileTicketCache(File(folder, "server"))

    @AfterTest
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun `a saved copy reads back the same, separately by name`() {
        val saved = CachedTickets(
            savedAt = 1_000L,
            tickets = listOf(TicketResponse("WORK-031", "WORK", TicketType.TASK, TicketStatus.TODO, "Write report", description = "For the team")),
            categories = listOf(CategoryResponse("WORK", "Work", ticketCount = 1)),
        )

        cache.save("all", saved)

        assertEquals(saved, cache.load("all"))
        assertNull(cache.load("archived"))
    }

    @Test
    fun `an unreadable copy is ignored`() {
        File(folder, "server").mkdirs()
        File(folder, "server/all.json").writeText("""{"not": "a cache"}""")

        assertNull(cache.load("all"))
    }

    @Test
    fun `each server gets its own folder`() {
        assertEquals("localhost-8080", FileTicketCache.serverFolderName("http://localhost:8080/"))
        assertNotEquals(
            FileTicketCache.serverFolderName("https://one.example.com/"),
            FileTicketCache.serverFolderName("https://two.example.com/"),
        )
    }
}
