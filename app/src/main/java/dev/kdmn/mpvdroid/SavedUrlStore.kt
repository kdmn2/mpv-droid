package dev.kdmn.mpvdroid

import android.content.Context

/**
 * Persists the last URL and the number of the last channel in it. Playlist
 * entries and any credentials embedded in the URL are not saved elsewhere.
 */
class SavedUrlStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): String = preferences.getString(KEY_URL, null).orEmpty()

    /** Uses commit() so the URL survives an immediate process kill after load. */
    fun save(url: String): Boolean {
        val editor = preferences.edit().putString(KEY_URL, url)
        // A channel number only means something within its own source.
        if (url != load()) editor.remove(KEY_CHANNEL)
        return editor.commit()
    }

    fun loadChannel(): Int? = preferences.getInt(KEY_CHANNEL, -1).takeIf { it >= 0 }

    fun saveChannel(index: Int) {
        if (index >= 0) preferences.edit().putInt(KEY_CHANNEL, index).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "mpv_droid"
        const val KEY_URL = "url"
        const val KEY_CHANNEL = "channel"
    }
}