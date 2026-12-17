package dev.kdmn.mpvdroid

import android.content.Context

/** Whether the main player sends video straight to the screen. */
class VideoOutputStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("mpv_droid_video", Context.MODE_PRIVATE)

    fun isDirect(): Boolean = preferences.getBoolean(KEY, false)

    fun setDirect(direct: Boolean): Boolean = preferences.edit().putBoolean(KEY, direct).commit()

    private companion object {
        const val KEY = "direct"
    }
}
