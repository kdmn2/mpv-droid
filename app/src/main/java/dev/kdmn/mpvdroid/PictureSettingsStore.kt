package dev.kdmn.mpvdroid

import android.content.Context
import android.content.SharedPreferences
import dev.kdmn.mpvdroid.core.PictureAspect
import dev.kdmn.mpvdroid.core.PictureScale
import dev.kdmn.mpvdroid.core.PictureSettings
import dev.kdmn.mpvdroid.core.PictureZoom

/**
 * Stores only the picture aspect/scale/zoom choices in a dedicated file.
 *
 * Stable enum ids are persisted, and each unknown or malformed value falls back
 * to its mpv default independently. No URL, playlist or playback state is read
 * or written here. commit() is used so a change survives an immediate process
 * kill.
 */
class PictureSettingsStore internal constructor(
    private val preferences: PictureSettingsPreferences,
) {
    constructor(context: Context) : this(
        SharedPreferencesPictureSettings(
            context.applicationContext.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            ),
        ),
    )

    fun load(): PictureSettings = PictureSettings(
        aspect = PictureAspect.fromId(preferences.getString(KEY_ASPECT))
            ?: PictureAspect.DEFAULT,
        scale = PictureScale.fromId(preferences.getString(KEY_SCALE))
            ?: PictureScale.DEFAULT,
        zoom = PictureZoom.fromId(preferences.getString(KEY_ZOOM))
            ?: PictureZoom.DEFAULT,
    )

    /** Persists three stable ids; returns the checked commit() result. */
    fun save(value: PictureSettings): Boolean =
        preferences.edit()
            .putString(KEY_ASPECT, value.aspect.id)
            .putString(KEY_SCALE, value.scale.id)
            .putString(KEY_ZOOM, value.zoom.id)
            .commit()

    /** Removes only this store's keys; unrelated preferences are untouched. */
    fun reset(): Boolean =
        preferences.edit()
            .remove(KEY_ASPECT)
            .remove(KEY_SCALE)
            .remove(KEY_ZOOM)
            .commit()

    private companion object {
        const val PREFERENCES_NAME = "mpv_droid_picture"
        const val KEY_ASPECT = "aspect"
        const val KEY_SCALE = "scale"
        const val KEY_ZOOM = "zoom"
    }
}

/** Narrow preference surface so host tests can run without an Android Context. */
internal interface PictureSettingsPreferences {
    fun getString(key: String): String?
    fun edit(): Editor

    interface Editor {
        fun putString(key: String, value: String): Editor
        fun remove(key: String): Editor
        fun commit(): Boolean
    }
}

private class SharedPreferencesPictureSettings(
    private val preferences: SharedPreferences,
) : PictureSettingsPreferences {
    override fun getString(key: String): String? =
        preferences.getString(key, null)

    override fun edit(): PictureSettingsPreferences.Editor =
        SharedPreferencesEditor(preferences.edit())
}

private class SharedPreferencesEditor(
    private val editor: SharedPreferences.Editor,
) : PictureSettingsPreferences.Editor {
    override fun putString(
        key: String,
        value: String,
    ): PictureSettingsPreferences.Editor {
        editor.putString(key, value)
        return this
    }

    override fun remove(key: String): PictureSettingsPreferences.Editor {
        editor.remove(key)
        return this
    }

    override fun commit(): Boolean = editor.commit()
}