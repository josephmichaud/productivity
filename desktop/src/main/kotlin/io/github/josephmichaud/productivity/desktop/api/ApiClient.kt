package io.github.josephmichaud.productivity.desktop.api

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Calls to the Buffer server. Endpoints are added starting with BUFFER-031. */
interface BufferApi

object ApiClient {
    /** The local server by default; run with -Dbuffer.apiBaseUrl=... to point elsewhere. */
    private val baseUrl: String = System.getProperty("buffer.apiBaseUrl") ?: "http://localhost:8080/"

    internal val json = Json { ignoreUnknownKeys = true }

    val api: BufferApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(BufferApi::class.java)
}
