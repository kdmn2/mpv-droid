package dev.kdmn.mpvdroid

import android.content.Context
import dev.kdmn.mpvdroid.core.MpvConf
import dev.kdmn.mpvdroid.core.MpvOptionCatalog

/** The user's mpv option choices and advanced text, in private preferences. */
class MpvOptionsStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("mpv_droid_options", Context.MODE_PRIVATE)

    fun value(name: String): String? = preferences.getString(PREFIX + name, null)

    /** A null [value] returns the option to its default. */
    fun setValue(name: String, value: String?): Boolean {
        val editor = preferences.edit()
        if (value == null) editor.remove(PREFIX + name) else editor.putString(PREFIX + name, value)
        return editor.commit()
    }

    fun advancedText(): String = preferences.getString(KEY_ADVANCED, null).orEmpty()

    fun setAdvancedText(text: String): Boolean =
        preferences.edit().putString(KEY_ADVANCED, text).commit()

    fun reset(): Boolean = preferences.edit().clear().commit()

    /** Everything to hand to mpv; advanced lines override the menu choices. */
    fun options(): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (option in MpvOptionCatalog.all) {
            value(option.name)?.let { result[option.name] = it }
        }
        result.putAll(MpvConf.parse(advancedText()).options)
        return result
    }

    private companion object {
        const val PREFIX = "o."
        const val KEY_ADVANCED = "advanced"
    }
}
