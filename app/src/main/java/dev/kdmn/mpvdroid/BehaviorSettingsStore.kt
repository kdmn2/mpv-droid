package dev.kdmn.mpvdroid

import android.content.Context
import android.content.SharedPreferences

/**
 * Stores user playback-behaviour toggles in a dedicated preferences file.
 *
 * This is deliberately separate from [MenuSettingsStore] (menu visibility) and
 * [GroupSettingsStore] (group visibility): a behaviour flag can never be
 * confused with a visibility flag, and neither store has to change shape.
 * Only booleans are written; no URL, playlist, channel or playback state is
 * stored here.
 */
class BehaviorSettingsStore internal constructor(
    private val preferences: BehaviorSettingsPreferences,
) {
    constructor(context: Context) : this(
        SharedPreferencesBehaviorSettings(
            context.applicationContext.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            ),
        ),
    )

    /**
     * True when a bare-playback double Down swaps the main and inset streams.
     *
     * Defaults to true so the feature is visible after upgrading; an explicit
     * false keeps the previous "last two main channels" recall even while the
     * inset is open.
     */
    fun doubleDownSwapsStreams(): Boolean =
        preferences.getBoolean(KEY_DOUBLE_DOWN_SWAP, true)

    /** Uses commit() so a toggle survives an immediate process kill. */
    fun setDoubleDownSwapsStreams(enabled: Boolean): Boolean =
        preferences.edit()
            .putBoolean(KEY_DOUBLE_DOWN_SWAP, enabled)
            .commit()

    private companion object {
        const val PREFERENCES_NAME = "mpv_droid_behavior"
        const val KEY_DOUBLE_DOWN_SWAP = "double_down_swap_streams"
    }
}

/** Narrow preference surface so host tests can run without an Android Context. */
internal interface BehaviorSettingsPreferences {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun edit(): Editor

    interface Editor {
        fun putBoolean(key: String, value: Boolean): Editor
        fun commit(): Boolean
    }
}

private class SharedPreferencesBehaviorSettings(
    private val preferences: SharedPreferences,
) : BehaviorSettingsPreferences {
    override fun getBoolean(key: String, default: Boolean): Boolean =
        preferences.getBoolean(key, default)

    override fun edit(): BehaviorSettingsPreferences.Editor =
        SharedPreferencesBehaviorEditor(preferences.edit())
}

private class SharedPreferencesBehaviorEditor(
    private val editor: SharedPreferences.Editor,
) : BehaviorSettingsPreferences.Editor {
    override fun putBoolean(
        key: String,
        value: Boolean,
    ): BehaviorSettingsPreferences.Editor {
        editor.putBoolean(key, value)
        return this
    }

    override fun commit(): Boolean = editor.commit()
}
