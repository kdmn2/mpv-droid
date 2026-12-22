package dev.kdmn.mpvdroid

import android.content.Context
import dev.kdmn.mpvdroid.core.RefreshInterval

/**
 * Persists the playlist sources: for each, its URL, an optional EPG URL and the
 * number of the last channel. Playlist entries and any credentials embedded in
 * a URL are not saved elsewhere.
 */
class SavedUrlStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(source: Int): String = preferences.getString(key(KEY_URL, source), null).orEmpty()

    fun loadEpg(source: Int): String = preferences.getString(key(KEY_EPG, source), null).orEmpty()

    /** Minutes between background refreshes of the channel list; 0 is never. */
    fun loadRefreshMinutes(source: Int): Int =
        preferences.getInt(key(KEY_REFRESH, source), RefreshInterval.DEFAULT_MINUTES)

    fun saveRefreshMinutes(source: Int, minutes: Int) {
        preferences.edit().putInt(key(KEY_REFRESH, source), minutes).apply()
    }

    /** Whether a stream-bridge source also lists games that have not started yet. */
    fun loadUpcoming(source: Int): Boolean = preferences.getBoolean(key(KEY_UPCOMING, source), false)

    fun saveUpcoming(source: Int, enabled: Boolean) {
        preferences.edit().putBoolean(key(KEY_UPCOMING, source), enabled).apply()
    }

    /** The source that was playing last; falls back to the first one. */
    fun activeSource(): Int =
        preferences.getInt(KEY_ACTIVE, 0).takeIf { source ->
            if (source == ALL) {
                (0 until SOURCES).all { load(it).isNotBlank() }
            } else {
                source in 0 until SOURCES && load(source).isNotBlank()
            }
        } ?: 0

    fun setActiveSource(source: Int) {
        preferences.edit().putInt(KEY_ACTIVE, source).apply()
    }

    /** Uses commit() so the URLs survive an immediate process kill after load. */
    fun save(source: Int, url: String, epgUrl: String): Boolean {
        val editor = preferences.edit()
            .putString(key(KEY_URL, source), url)
            .putString(key(KEY_EPG, source), epgUrl)
        // A channel number only means something within its own source.
        if (url != load(source)) {
            editor.remove(key(KEY_CHANNEL, source)).remove(key(KEY_CHANNEL, ALL))
        }
        return editor.commit()
    }

    fun loadChannel(source: Int): Int? =
        preferences.getInt(key(KEY_CHANNEL, source), -1).takeIf { it >= 0 }

    fun saveChannel(source: Int, index: Int) {
        if (index >= 0) preferences.edit().putInt(key(KEY_CHANNEL, source), index).apply()
    }

    // The first source keeps the keys used before there was a second one.
    private fun key(name: String, source: Int): String =
        if (source == 0) name else "${name}_${source + 1}"

    companion object {
        const val SOURCES = 2

        /** The combined list of every source; it has no URL of its own. */
        const val ALL = SOURCES
        private const val PREFERENCES_NAME = "mpv_droid"
        private const val KEY_URL = "url"
        private const val KEY_EPG = "epg"
        private const val KEY_CHANNEL = "channel"
        private const val KEY_ACTIVE = "source"
        private const val KEY_REFRESH = "refresh"
        private const val KEY_UPCOMING = "upcoming"
    }
}
