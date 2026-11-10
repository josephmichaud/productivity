package io.github.josephmichaud.productivity.desktop.cache

import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** A copy of what the server last sent, to show at startup and when it can't be reached. */
@Serializable
data class CachedTickets(
    val savedAt: Long, // epoch milliseconds
    val tickets: List<TicketResponse>,
    val categories: List<CategoryResponse>,
)

/** The last ticket lists each screen loaded, under a name like "all" or "archived". */
interface TicketCache {
    fun load(name: String): CachedTickets?
    fun save(name: String, tickets: CachedTickets)
}

/**
 * Kept as JSON files in %LOCALAPPDATA%\Buffer\cache, a folder per server, so a run against the
 * local server never shows the hosted server's tickets or the other way round. Read and written
 * whole on each load; a few hundred tickets is a small file. A copy that can't be read, e.g. from
 * an older version, is ignored.
 */
class FileTicketCache(private val folder: File) : TicketCache {

    override fun load(name: String): CachedTickets? = try {
        file(name).takeIf { it.exists() }?.readText()?.let { json.decodeFromString<CachedTickets>(it) }
    } catch (e: Exception) {
        null // unreadable or from an older shape: the server's answer replaces it anyway
    }

    override fun save(name: String, tickets: CachedTickets) {
        try {
            folder.mkdirs()
            file(name).writeText(json.encodeToString(tickets))
        } catch (e: IOException) {
            // Only a copy; the app works without it
        }
    }

    private fun file(name: String) = File(folder, "$name.json")

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The cache for the server this run talks to. */
        val forCurrentServer: FileTicketCache by lazy {
            val base = System.getenv("LOCALAPPDATA")?.let(::File) ?: File(System.getProperty("user.home"), ".buffer")
            FileTicketCache(File(base, "Buffer/cache/${serverFolderName(ApiClient.baseUrl)}"))
        }

        /** A short, file-safe name for a server address, e.g. "localhost-8080" or "a1b2c3d4". */
        internal fun serverFolderName(baseUrl: String): String =
            if (baseUrl.contains("localhost")) "localhost-" + baseUrl.substringAfterLast(":").filter(Char::isDigit)
            else MessageDigest.getInstance("SHA-256").digest(baseUrl.toByteArray()).take(4).joinToString("") { "%02x".format(it) }
    }
}
