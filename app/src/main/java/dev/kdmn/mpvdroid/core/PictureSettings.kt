package dev.kdmn.mpvdroid.core

import kotlin.math.log2

private const val MPV_ASPECT_OVERRIDE = "video-aspect-override"
private const val MPV_KEEPASPECT = "keepaspect"
private const val MPV_PANSCAN = "panscan"
private const val MPV_VIDEO_UNSCALED = "video-unscaled"
private const val MPV_VIDEO_ZOOM = "video-zoom"

/**
 * Aspect-ratio override written to `video-aspect-override`.
 *
 * [AUTO] uses mpv's documented `no` value, which keeps mpv's default aspect
 * detection. The older `-1` value is deprecated (it strictly prefers the
 * container aspect ratio) and is deliberately not offered here.
 */
enum class PictureAspect(
    val id: String,
    val label: String,
    val mpvValue: String,
) {
    AUTO("auto", "Auto", "no"),
    RATIO_16_9("16_9", "16:9", "16:9"),
    RATIO_4_3("4_3", "4:3", "4:3"),
    RATIO_21_9("21_9", "21:9", "21:9"),
    SQUARE("1_1", "1:1", "1:1"),
    ;

    companion object {
        val DEFAULT = AUTO

        /** Resolves a persisted id; unknown or missing ids yield null. */
        fun fromId(id: String?): PictureAspect? {
            val value = id?.trim() ?: return null
            return entries.firstOrNull { it.id == value }
        }
    }
}

/**
 * Display scaling mode. Each entry owns the fixed mpv properties in [options].
 *
 * `video-unscaled=yes` is ignored by mpv when `keepaspect=no`, and it also
 * disables panscan, so [ORIGINAL] keeps panscan at 0. `panscan=1` lets the
 * gpu VO zoom until one dimension fills the window and crop the overflow.
 */
enum class PictureScale(
    val id: String,
    val label: String,
    val options: Map<String, String>,
) {
    FIT(
        "fit",
        "Fit",
        mapOf(
            MPV_KEEPASPECT to "yes",
            MPV_PANSCAN to "0",
            MPV_VIDEO_UNSCALED to "no",
        ),
    ),
    FILL(
        "fill",
        "Fill (crop)",
        mapOf(
            MPV_KEEPASPECT to "yes",
            MPV_PANSCAN to "1",
            MPV_VIDEO_UNSCALED to "no",
        ),
    ),
    STRETCH(
        "stretch",
        "Stretch",
        mapOf(
            MPV_KEEPASPECT to "no",
            MPV_PANSCAN to "0",
            MPV_VIDEO_UNSCALED to "no",
        ),
    ),
    ORIGINAL(
        "original",
        "Original pixels",
        mapOf(
            MPV_KEEPASPECT to "yes",
            MPV_PANSCAN to "0",
            MPV_VIDEO_UNSCALED to "yes",
        ),
    ),
    ;

    companion object {
        val DEFAULT = FIT

        /** Resolves a persisted id; unknown or missing ids yield null. */
        fun fromId(id: String?): PictureScale? {
            val value = id?.trim() ?: return null
            return entries.firstOrNull { it.id == value }
        }
    }
}

/**
 * Discrete zoom choices. mpv's `video-zoom` is log2 of the display multiplier,
 * so 100% -> 0, 125% -> log2(1.25), 150% -> log2(1.5), 200% -> 1. Keeping a
 * finite enum means the UI can never send an arbitrary or out-of-range zoom.
 */
enum class PictureZoom(
    val id: String,
    val label: String,
    val percent: Int,
) {
    PERCENT_100("100", "100%", 100),
    PERCENT_125("125", "125%", 125),
    PERCENT_150("150", "150%", 150),
    PERCENT_200("200", "200%", 200),
    ;

    /** Display multiplier, e.g. 1.25 for 125%. */
    val multiplier: Double get() = percent / 100.0

    /** Value written to `video-zoom`; mpv documents this as log2 of the scale. */
    val mpvValue: String = log2(percent / 100.0).toString()

    companion object {
        val DEFAULT = PERCENT_100

        /** Resolves a persisted id; unknown or missing ids yield null. */
        fun fromId(id: String?): PictureZoom? {
            val value = id?.trim() ?: return null
            return entries.firstOrNull { it.id == value }
        }

        /** Converts a positive display multiplier to mpv's log2 value. */
        internal fun zoomForMultiplier(multiplier: Double): Double? =
            if (multiplier.isFinite() && multiplier > 0.0) log2(multiplier) else null
    }
}

/**
 * Complete picture setting, independent of Android and mpv bindings.
 *
 * [properties] is the only place that turns these choices into mpv option
 * names. It always returns exactly the five supported scalar properties and
 * only values derived from the enums, never persisted or user-supplied text.
 */
data class PictureSettings(
    val aspect: PictureAspect = PictureAspect.DEFAULT,
    val scale: PictureScale = PictureScale.DEFAULT,
    val zoom: PictureZoom = PictureZoom.DEFAULT,
) {
    fun properties(): Map<String, String> {
        val result = LinkedHashMap<String, String>(5)
        result[MPV_ASPECT_OVERRIDE] = aspect.mpvValue
        result.putAll(scale.options)
        result[MPV_VIDEO_ZOOM] = zoom.mpvValue
        return result
    }

    companion object {
        val DEFAULT = PictureSettings()
    }
}