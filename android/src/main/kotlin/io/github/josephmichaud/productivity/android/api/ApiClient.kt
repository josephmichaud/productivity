package io.github.josephmichaud.productivity.android.api

import io.github.josephmichaud.productivity.android.BuildConfig
import io.github.josephmichaud.productivity.shared.TicketStatus
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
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

    @GET("api/tickets")
    suspend fun listTickets(@Query("status") statuses: List<TicketStatus>): List<TicketResponse>

    /** [date] is an ISO date, e.g. 2026-10-27. */
    @GET("api/plan/{date}")
    suspend fun getPlan(@Path("date") date: String): List<PlanEntryResponse>

    @PUT("api/plan/{date}")
    suspend fun replacePlan(@Path("date") date: String, @Body request: UpdatePlanRequest): List<PlanEntryResponse>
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
    internal val json = Json { ignoreUnknownKeys = true }

    private var baseUrl = BuildConfig.API_BASE_URL
    private var apiToken = BuildConfig.API_TOKEN
    private val lazyApi = lazy { createBufferApi(baseUrl, json, apiToken) }

    val api: BufferApi by lazyApi

    /** Picks another server; only has an effect before [api] is first used (see DevServer). */
    fun useServer(baseUrl: String, apiToken: String) {
        if (lazyApi.isInitialized()) return
        this.baseUrl = baseUrl
        this.apiToken = apiToken
    }
}
