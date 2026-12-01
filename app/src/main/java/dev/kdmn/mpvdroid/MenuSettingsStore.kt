package dev.kdmn.mpvdroid

import android.content.Context
import dev.kdmn.mpvdroid.core.ContextMenuFeature

/**
 * Stores which playback-menu entries the user wants to see.
 *
 * Only one boolean per feature is written, in a dedicated preferences file.
 * The saved stream URL lives elsewhere and is never read or copied here.
 * Android backup is disabled for the whole app, so these flags are local only.
 */
class MenuSettingsStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** Missing values mean visible, which also keeps older installs sensible. */
    fun isVisible(feature: ContextMenuFeature): Boolean =
        preferences.getBoolean(key(feature), true)

    /** Uses commit() so a toggle survives an immediate process kill. */
    fun setVisible(feature: ContextMenuFeature, visible: Boolean): Boolean =
        preferences.edit().putBoolean(key(feature), visible).commit()

    fun hiddenFeatures(): Set<ContextMenuFeature> =
        ContextMenuFeature.entries.filterNot(::isVisible).toSet()

    fun visibleFeatures(): List<ContextMenuFeature> =
        ContextMenuFeature.visible(hiddenFeatures())

    private fun key(feature: ContextMenuFeature): String = KEY_PREFIX + feature.id

    private companion object {
        const val PREFERENCES_NAME = "mpv_droid_menu"
        const val KEY_PREFIX = "visible_"
    }
}