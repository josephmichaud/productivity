package io.github.josephmichaud.productivity.desktop.api

import io.github.josephmichaud.productivity.shared.TicketStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.time.Duration

/**
 * Calls to the Buffer server.
 *
 * @JvmSuppressWildcards: Kotlin compiles List<TicketStatus> to Java's List<? extends TicketStatus>,
 * and Retrofit rejects wildcard parameter types, so wildcards are turned off for this interface.
 */
@JvmSuppressWildcards
interface BufferApi {
    @POST("api/tickets")
    suspend fun createTicket(@Body request: CreateTicketRequest): TicketResponse

    @GET("api/categories")
    suspend fun categories(): List<CategoryResponse>

    @POST("api/categories")
    suspend fun createCategory(@Body request: CreateCategoryRequest): CategoryResponse

    @PATCH("api/categories/{key}")
    suspend fun updateCategory(@Path("key") key: String, @Body request: UpdateCategoryRequest): CategoryResponse

    @GET("api/tickets")
    suspend fun listTickets(@Query("status") statuses: List<TicketStatus>): List<TicketResponse>

    /** Every archived ticket, whatever its status. */
    @GET("api/tickets?archived=true")
    suspend fun listArchivedTickets(): List<TicketResponse>

    /** [date] is an ISO date, e.g. 2026-10-27. */
    @GET("api/plan/{date}")
    suspend fun getPlan(@Path("date") date: String): List<PlanEntryResponse>

    @PATCH("api/tickets/{key}")
    suspend fun updateStatus(@Path("key") key: String, @Body request: UpdateStatusRequest): TicketResponse

    /**
     * Changes the fields in [changes] and leaves the rest as they are; a field set to null is
     * cleared. A plain JSON object, because a data class can't tell "leave out" from "clear".
     * Build it with ticketChanges().
     */
    @PATCH("api/tickets/{key}")
    suspend fun updateTicket(@Path("key") key: String, @Body changes: JsonObject): TicketResponse

    /** Adds time worked to the ticket's total; the answer has the new total. */
    @POST("api/tickets/{key}/time")
    suspend fun logTime(@Path("key") key: String, @Body request: LogTimeRequest): TicketResponse

    /** Archives the ticket and everything under it. */
    @POST("api/tickets/{key}/archive")
    suspend fun archiveTicket(@Path("key") key: String)

    /** Brings back the ticket, everything under it and any archived parents. */
    @POST("api/tickets/{key}/unarchive")
    suspend fun unarchiveTicket(@Path("key") key: String)

    /** Permanently deletes an archived ticket and everything under it. */
    @DELETE("api/tickets/{key}")
    suspend fun deleteTicket(@Path("key") key: String)
}

/**
 * Builds the API client. Every request carries "Authorization: Bearer <apiToken>", which the server
 * requires. validateEagerly checks every method's signature up front, so a mistake fails here
 * (and in ApiClientTest) instead of on the first call from a screen.
 */
internal fun createBufferApi(baseUrl: String, json: Json, apiToken: String): BufferApi = Retrofit.Builder()
    .baseUrl(baseUrl)
    .client(createHttpClient(apiToken))
    .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
    .validateEagerly(true)
    .build()
    .create(BufferApi::class.java)

/**
 * Waits up to 30 seconds for an answer, not OkHttp's default 10: the hosted server sleeps when
 * unused and takes about 15 seconds to start on the first request.
 */
internal fun createHttpClient(apiToken: String): OkHttpClient = OkHttpClient.Builder()
    .addInterceptor(bearerToken(apiToken))
    .readTimeout(Duration.ofSeconds(30))
    .build()

/** Adds the API token to every outgoing request. */
private fun bearerToken(apiToken: String) = Interceptor { chain ->
    chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $apiToken").build())
}

object ApiClient {
    /** The local server by default; run with -Dbuffer.apiBaseUrl=... to point elsewhere. */
    val baseUrl: String = System.getProperty("buffer.apiBaseUrl") ?: "http://localhost:8080/"

    /** From -Dbuffer.apiToken (set from local.properties by the build), or the BUFFER_API_TOKEN environment variable. */
    private val apiToken: String = System.getProperty("buffer.apiToken") ?: System.getenv("BUFFER_API_TOKEN") ?: ""

    internal val json = Json { ignoreUnknownKeys = true }

    val api: BufferApi = createBufferApi(baseUrl, json, apiToken)
}
