package io.github.josephmichaud.productivity.desktop.settings

import java.util.prefs.Preferences

/** Small display choices remembered between runs, like whether a panel is open. */
interface Settings {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)

    /** Null when nothing has been saved under [key] yet. */
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

/**
 * Kept with Java's Preferences, which on Windows is the current user's registry
 * (HKEY_CURRENT_USER\Software\JavaSoft\Prefs). Nothing is sent to the server, so each PC has its own.
 */
object LocalSettings : Settings {
    private val preferences = Preferences.userRoot().node("io/github/josephmichaud/buffer/desktop")

    override fun getBoolean(key: String, default: Boolean) = preferences.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) = preferences.putBoolean(key, value)

    override fun getString(key: String): String? = preferences.get(key, null)

    override fun putString(key: String, value: String) = preferences.put(key, value)
}
