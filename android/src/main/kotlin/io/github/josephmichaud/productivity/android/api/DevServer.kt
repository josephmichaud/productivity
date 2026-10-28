package io.github.josephmichaud.productivity.android.api

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import io.github.josephmichaud.productivity.android.BuildConfig

/**
 * Lets debug builds ("Buffer Dev") talk to either the local or the hosted server without rebuilding.
 * The IDE's run configurations launch the app with `--es buffer.server local` or `hosted`, and the
 * choice is remembered, so opening the app from the home screen afterwards keeps the same server.
 * Until one is picked, the build's default is used. Release builds always use the hosted server.
 */
object DevServer {
    private const val KEY = "buffer.server"

    /** Call before anything uses [ApiClient.api]. */
    fun choose(context: Context, intent: Intent) {
        if (!BuildConfig.DEBUG) return
        val prefs = context.getSharedPreferences("dev_server", Context.MODE_PRIVATE)
        intent.getStringExtra(KEY)?.let { prefs.edit { putString(KEY, it) } }
        when (prefs.getString(KEY, null)) {
            "local" -> ApiClient.useServer(BuildConfig.LOCAL_API_BASE_URL, BuildConfig.LOCAL_API_TOKEN)
            "hosted" -> ApiClient.useServer(BuildConfig.HOSTED_API_BASE_URL, BuildConfig.HOSTED_API_TOKEN)
        }
    }
}
