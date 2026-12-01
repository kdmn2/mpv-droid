package dev.kdmn.mpvdroid

import android.content.Context

/**
 * The only persisted app state is the last URL. Playlist entries and any
 * credentials embedded in the URL are intentionally not saved elsewhere.
 */
class SavedUrlStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): String = preferences.getString(KEY_URL, null).orEmpty()

    /** Uses commit() so the URL survives an immediate process kill after load. */
    fun save(url: String): Boolean =
        preferences.edit().putString(KEY_URL, url).commit()

    private companion object {
        const val PREFERENCES_NAME = "mpv_droid"
        const val KEY_URL = "url"
    }
}