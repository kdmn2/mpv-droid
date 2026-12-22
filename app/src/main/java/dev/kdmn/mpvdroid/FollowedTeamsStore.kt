package dev.kdmn.mpvdroid

import android.content.Context

/** The teams the user follows; one list shared by every source. */
class FollowedTeamsStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("mpv_droid_teams", Context.MODE_PRIVATE)

    fun load(): Set<String> =
        preferences.getStringSet(KEY, emptySet()).orEmpty().toSortedSet(String.CASE_INSENSITIVE_ORDER)

    fun save(teams: Set<String>): Boolean =
        preferences.edit().putStringSet(KEY, HashSet(teams)).commit()

    private companion object {
        const val KEY = "teams"
    }
}
