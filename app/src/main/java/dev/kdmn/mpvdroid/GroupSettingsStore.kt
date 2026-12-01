package dev.kdmn.mpvdroid

import android.content.Context
import dev.kdmn.mpvdroid.core.GroupVisibility

/**
 * Stores only the user's hidden-group choices.
 *
 * The dedicated preferences file never contains playlist contents, URLs,
 * channel lists or file-cache data. Ungrouped visibility has its own boolean
 * key, so a real group literally named "Ungrouped" can never collide with the
 * synthetic ungrouped section.
 */
class GroupSettingsStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** Actual group labels only; the ungrouped section is not stored here. */
    fun hiddenGroups(): Set<String> {
        val stored = preferences.getStringSet(KEY_HIDDEN_GROUPS, emptySet())
            ?: return emptySet()
        return stored.mapNotNullTo(LinkedHashSet()) { group ->
            GroupVisibility.sanitize(group)
        }
    }

    /**
     * Shows or hides one named group. Unsafe/empty group labels are rejected.
     * Uses commit() so the choice survives an immediate process kill.
     */
    fun setVisible(group: String, visible: Boolean): Boolean {
        val updated = GroupVisibility.withVisible(hiddenGroups(), group, visible)
            ?: return false
        return preferences.edit()
            .putStringSet(KEY_HIDDEN_GROUPS, HashSet(updated))
            .commit()
    }

    /** Ungrouped entries are visible by default. */
    fun isUngroupedVisible(): Boolean =
        preferences.getBoolean(KEY_UNGROUPED_VISIBLE, true)

    /** Uses commit() so the choice survives an immediate process kill. */
    fun setUngroupedVisible(visible: Boolean): Boolean =
        preferences.edit()
            .putBoolean(KEY_UNGROUPED_VISIBLE, visible)
            .commit()

    private companion object {
        const val PREFERENCES_NAME = "mpv_droid_groups"
        const val KEY_HIDDEN_GROUPS = "hidden_groups"
        const val KEY_UNGROUPED_VISIBLE = "ungrouped_visible"
    }
}