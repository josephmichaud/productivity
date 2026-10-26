package io.github.josephmichaud.productivity.android.api

import io.github.josephmichaud.productivity.android.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST

/** Calls to the Buffer server. */
interface BufferApi {
    @POST("api/tickets")
    suspend fun createTicket(@Body request: CreateTicketRequest): TicketResponse
}

object ApiClient {
    private val json = Json { ignoreUnknownKeys = true }

    val api: BufferApi = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(BufferApi::class.java)
}
