package dev.kdmn.mpvdroid.core

import java.util.Locale

/**
 * Pure playback-control models shared by the player UI.
 *
 * This file has no Android dependencies so it can be exercised by host unit
 * tests. The Activity/controller layer supplies mpv properties through
 * [TrackPropertySource] and writes [TrackChoice.propertyValue] to the mpv
 * property named by [TrackKind.mpvProperty].
 */

/** Kinds of mpv track, with the property used to select them. */
enum class TrackKind(
    val mpvType: String,
    val mpvProperty: String,
    val displayName: String,
) {
    AUDIO("audio", "aid", "Audio"),
    VIDEO("video", "vid", "Video"),
    SUBTITLE("sub", "sid", "Subtitle");

    companion object {
        /** Maps a `track-list/N/type` value; null for unknown types. */
        fun fromMpvType(raw: String?): TrackKind? {
            val type = raw?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.mpvType == type }
        }
    }
}

/** One selectable mpv track. */
data class TrackInfo(
    val id: Int,
    val kind: TrackKind,
    val label: String,
    val selected: Boolean,
)

/** Minimal reader view over mpv properties; missing properties return null. */
interface TrackPropertySource {
    fun int(name: String): Int?
    fun string(name: String): String?
    fun boolean(name: String): Boolean?
}

/**
 * Reads `track-list` into stable, safe [TrackInfo] values.
 *
 * A malformed count yields an empty list. At most [MAX_TRACKS] entries are
 * inspected, so a bad count cannot make the caller loop forever. Entries are
 * skipped when they are not audio/video/sub, are cover art (`image` or
 * `albumart`), have a missing or non-positive id, or repeat an id of the same
 * kind.
 *
 * Labels use [ChannelLabels.safeTitle] for the track title. When there is no
 * safe title, the stable fallback is `"<kind> <id>"`, with sanitised language
 * and codec appended as `"<kind> <id> (<lang>, <codec>)"`.
 */
object TrackListReader {
    const val MAX_TRACKS = 256

    private const val MAX_LABEL_LENGTH = 200
    private const val MAX_TAG_LENGTH = 40

    fun read(source: TrackPropertySource): List<TrackInfo> {
        val count = source.int("track-list/count") ?: return emptyList()
        if (count <= 0) return emptyList()

        val limit = minOf(count, MAX_TRACKS)
        val tracks = ArrayList<TrackInfo>(limit)
        val idsByKind = HashMap<TrackKind, MutableSet<Int>>()

        for (index in 0 until limit) {
            val prefix = "track-list/$index"
            val kind = TrackKind.fromMpvType(source.string("$prefix/type")) ?: continue
            if (source.boolean("$prefix/image") == true) continue
            if (source.boolean("$prefix/albumart") == true) continue

            val id = source.int("$prefix/id") ?: continue
            if (id <= 0) continue
            val seen = idsByKind.getOrPut(kind) { HashSet() }
            if (!seen.add(id)) continue

            val label = labelFor(
                kind = kind,
                id = id,
                title = ChannelLabels.safeTitle(source.string("$prefix/title"))
                    ?.take(MAX_LABEL_LENGTH),
                language = sanitizeTag(source.string("$prefix/lang")),
                codec = sanitizeTag(source.string("$prefix/codec")),
            )
            tracks.add(
                TrackInfo(
                    id = id,
                    kind = kind,
                    label = label,
                    selected = source.boolean("$prefix/selected") == true,
                ),
            )
        }
        return tracks
    }

    private fun labelFor(
        kind: TrackKind,
        id: Int,
        title: String?,
        language: String?,
        codec: String?,
    ): String {
        if (title != null) return title
        val name = languageName(language) ?: "${kind.displayName} $id"
        return listOfNotNull(name, codec?.uppercase(Locale.ROOT)).joinToString(" · ")
    }

    /** "eng" or "en" becomes "English"; unknown tags are shown as they are. */
    private fun languageName(tag: String?): String? {
        if (tag == null || tag.equals("und", ignoreCase = true)) return null
        val code = tag.lowercase(Locale.ROOT)
        val locale = Locale.getISOLanguages()
            .map { Locale(it) }
            .firstOrNull { it.language == Locale(code).language || it.isO3Language == code }
        return locale?.getDisplayLanguage(Locale.ENGLISH) ?: tag
    }

    /**
     * Accepts only short, conservative tag text. URLs, credentials and
     * anything outside letters/digits/spaces/`-_().` are rejected rather than
     * partially echoed into the UI.
     */
    private fun sanitizeTag(raw: String?): String? {
        val safe = ChannelLabels.safeTitle(raw) ?: return null
        if (safe.length > MAX_TAG_LENGTH) return null
        val allowed = safe.all { character ->
            character.isLetterOrDigit() ||
                character == ' ' ||
                character == '-' ||
                character == '_' ||
                character == '.' ||
                character == '(' ||
                character == ')'
        }
        return safe.takeIf { allowed }
    }
}

/**
 * What to write to [TrackKind.mpvProperty]: `"auto"`, `"no"`, or a track id.
 * The Activity can build the menu from [TrackListReader] results directly.
 */
sealed interface TrackChoice {
    val propertyValue: String

    data object Auto : TrackChoice {
        override val propertyValue: String get() = "auto"
    }

    data object Off : TrackChoice {
        override val propertyValue: String get() = "no"
    }

    data class Track(val id: Int) : TrackChoice {
        override val propertyValue: String get() = id.toString()
    }
}

/** Snapshot of mpv playback state; null positions mean "not known yet". */
data class PlaybackStatus(
    val positionSeconds: Double? = null,
    val durationSeconds: Double? = null,
    val paused: Boolean = false,
    val seekable: Boolean = false,
)

/** Formats playback times for the overlay. */
object TimeFormat {
    const val UNKNOWN = "--:--"

    /**
     * Returns `M:SS` or `H:MM:SS`, or [UNKNOWN] for a missing/non-finite value.
     * Negative positions are clamped to `0:00`; hours are not capped.
     */
    fun clock(seconds: Double?): String {
        if (seconds == null || !seconds.isFinite()) return UNKNOWN
        if (seconds <= 0.0) return "0:00"

        val total = seconds.toLong()
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val remainder = total % 60
        return if (hours > 0) {
            "$hours:${pad(minutes)}:${pad(remainder)}"
        } else {
            "$minutes:${pad(remainder)}"
        }
    }

    private fun pad(value: Long): String = value.toString().padStart(2, '0')
}

/**
 * Tracks one OK/center press so short and long press cannot both fire.
 *
 * - [begin] starts a press. Repeated calls while pressed are ignored.
 * - [longPress] marks the active press as long; a later release is consumed.
 * - [release] returns true exactly once for a short press, false for a long
 *   press or when no press is active, and always resets the state.
 * - [cancel] abandons the press with no toggle; a later release returns false.
 */
class CenterPressTracker {
    private var pressed = false
    private var longPressHandled = false

    fun begin() {
        if (!pressed) {
            pressed = true
            longPressHandled = false
        }
    }

    fun longPress() {
        if (pressed) longPressHandled = true
    }

    fun release(): Boolean {
        if (!pressed) return false
        val shortPress = !longPressHandled
        pressed = false
        longPressHandled = false
        return shortPress
    }

    fun cancel() {
        pressed = false
        longPressHandled = false
    }
}