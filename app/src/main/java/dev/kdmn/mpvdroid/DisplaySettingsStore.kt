package dev.kdmn.mpvdroid

import android.content.Context
import dev.kdmn.mpvdroid.core.DisplaySettings
import dev.kdmn.mpvdroid.core.ListSpacing
import dev.kdmn.mpvdroid.core.PanelSide
import dev.kdmn.mpvdroid.core.ProgrammeDisplay

/** Keeps [DisplaySettings]; anything missing or unknown falls back to the default. */
class DisplaySettingsStore(context: Context) {

    private val preferences = context.applicationContext
        .getSharedPreferences("mpv_droid_display", Context.MODE_PRIVATE)

    fun load(): DisplaySettings {
        val default = DisplaySettings()
        fun number(key: String, allowed: List<Int>, fallback: Int): Int =
            preferences.getInt(key, fallback).takeIf { it in allowed } ?: fallback
        fun <T : Enum<T>> choice(key: String, allowed: List<T>, fallback: T): T {
            val name = preferences.getString(key, null)
            return allowed.firstOrNull { it.name == name } ?: fallback
        }
        return DisplaySettings(
            channelTextSp = number(TEXT, DisplaySettings.TEXT_SIZES, default.channelTextSp),
            spacing = choice(SPACING, ListSpacing.entries, default.spacing),
            programme = choice(PROGRAMME, ProgrammeDisplay.entries, default.programme),
            channelNumbers = preferences.getBoolean(NUMBERS, default.channelNumbers),
            panelWidthPercent = number(WIDTH, DisplaySettings.PANEL_WIDTHS, default.panelWidthPercent),
            panelSide = choice(SIDE, PanelSide.entries, default.panelSide),
            panelOpacityPercent =
                number(OPACITY, DisplaySettings.PANEL_OPACITIES, default.panelOpacityPercent),
            bannerSeconds = number(BANNER, DisplaySettings.BANNER_SECONDS, default.bannerSeconds),
            controlsSeconds =
                number(CONTROLS, DisplaySettings.CONTROLS_SECONDS, default.controlsSeconds),
        )
    }

    fun save(settings: DisplaySettings): Boolean =
        preferences.edit()
            .putInt(TEXT, settings.channelTextSp)
            .putString(SPACING, settings.spacing.name)
            .putString(PROGRAMME, settings.programme.name)
            .putBoolean(NUMBERS, settings.channelNumbers)
            .putInt(WIDTH, settings.panelWidthPercent)
            .putString(SIDE, settings.panelSide.name)
            .putInt(OPACITY, settings.panelOpacityPercent)
            .putInt(BANNER, settings.bannerSeconds)
            .putInt(CONTROLS, settings.controlsSeconds)
            .commit()

    private companion object {
        const val TEXT = "channel_text_sp"
        const val SPACING = "spacing"
        const val PROGRAMME = "programme"
        const val NUMBERS = "channel_numbers"
        const val WIDTH = "panel_width"
        const val SIDE = "panel_side"
        const val OPACITY = "panel_opacity"
        const val BANNER = "banner_seconds"
        const val CONTROLS = "controls_seconds"
    }
}
