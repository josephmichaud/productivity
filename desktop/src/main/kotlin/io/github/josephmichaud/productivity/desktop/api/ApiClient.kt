package io.github.josephmichaud.productivity.desktop.api

import io.github.josephmichaud.productivity.shared.TicketStatus
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Calls to the Buffer server.
 *
 * @JvmSuppressWildcards: Kotlin compiles List<TicketStatus> to Java's List<? extends TicketStatus>,
 * and Retrofit rejects wildcard parameter types, so wildcards are turned off for this interface.
 */
@JvmSuppressWildcards
interface BufferApi {
    @GET("api/categories")
    suspend fun categories(): List<CategoryResponse>

    @GET("api/tickets")
    suspend fun listTickets(@Query("status") statuses: List<TicketStatus>): List<TicketResponse>

    /** [date] is an ISO date, e.g. 2026-10-27. */
    @GET("api/plan/{date}")
    suspend fun getPlan(@Path("date") date: String): List<PlanEntryResponse>

    @PATCH("api/tickets/{key}")
    suspend fun updateStatus(@Path("key") key: String, @Body request: UpdateStatusRequest): TicketResponse
}

/**
 * Builds the API client. validateEagerly checks every method's signature up front, so a mistake
 * fails here (and in ApiClientTest) instead of on the first call from a screen.
 */
internal fun createBufferApi(baseUrl: String, json: Json): BufferApi = Retrofit.Builder()
    .baseUrl(baseUrl)
    .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
    .validateEagerly(true)
    .build()
    .create(BufferApi::class.java)

object ApiClient {
    /** The local server by default; run with -Dbuffer.apiBaseUrl=... to point elsewhere. */
    private val baseUrl: String = System.getProperty("buffer.apiBaseUrl") ?: "http://localhost:8080/"

    internal val json = Json { ignoreUnknownKeys = true }

    val api: BufferApi = createBufferApi(baseUrl, json)
}
