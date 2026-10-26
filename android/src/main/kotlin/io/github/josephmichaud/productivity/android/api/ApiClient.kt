package io.github.josephmichaud.productivity.android.api

import io.github.josephmichaud.productivity.android.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Calls to the Buffer server. Endpoints are added starting with BUFFER-027. */
interface BufferApi

object ApiClient {
    private val json = Json { ignoreUnknownKeys = true }

    val api: BufferApi = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(BufferApi::class.java)
}
