package dev.kdmn.mpvdroid.core

import java.util.Locale
import kotlin.math.abs

/**
 * One read-only row in the diagnostics overlay.
 *
 * Both fields are already display-safe: [label] comes from a fixed whitelist
 * in [PlaybackDiagnosticsReader], and [value] is either a bounded number with
 * a fixed unit or a short sanitised codec/driver token.
 */
data class DiagnosticItem(
    val label: String,
    val value: String,
)

/** Stream metadata and live playback counters, ready to render as-is. */
data class PlaybackDiagnostics(
    val stream: List<DiagnosticItem> = emptyList(),
    val statistics: List<DiagnosticItem> = emptyList(),
)

/**
 * Minimal reader view over mpv properties. Missing properties return null.
 *
 * The controller wraps the prebuilt `MPVLib` getters; host tests supply a fake.
 */
interface DiagnosticPropertySource {
    fun string(name: String): String?
    fun double(name: String): Double?
    fun long(name: String): Long?
}

/**
 * Builds [PlaybackDiagnostics] from a fixed set of mpv properties.
 *
 * Security/privacy invariants:
 * - Only the property names listed below are ever requested. Paths, filenames,
 *   media titles, metadata, URLs, headers and logs are never touched.
 * - Text values are rejected, not partially echoed, when they are too long or
 *   contain anything outside a small codec/driver-friendly character set.
 * - Numeric values must be finite and within a sane range. Counters must be
 *   non-negative. Anything missing or invalid is omitted instead of guessed.
 *
 * `video-codec`/`audio-codec` are not documented mpv properties; the current
 * track is read through the documented `current-tracks/.../codec` paths.
 * `hwdec-current` is the currently active hardware decoder, while `hwdec` is
 * only the requested option.
 */
object PlaybackDiagnosticsReader {

    private const val MAX_TEXT_LENGTH = 40
    private const val MAX_FPS = 1_000.0
    private const val MAX_SAMPLE_RATE = 768_000L
    private const val MAX_CHANNELS = 64L
    private const val MAX_SYNC_SECONDS = 3_600.0
    private const val MAX_CACHE_SECONDS = 86_400.0
    // Well above the 32-bit overflow point, but still a bounded sane count.
    private const val MAX_COUNTER = 1_000_000_000_000L

    fun read(source: DiagnosticPropertySource): PlaybackDiagnostics {
        val stream = ArrayList<DiagnosticItem>(9)
        addText(stream, "Video codec", source.string("current-tracks/video/codec"))
        addResolution(stream, source.long("width"), source.long("height"))
        addText(stream, "Pixel format", source.string("video-params/pixelformat"))
        addFps(stream, "Container FPS", source.double("container-fps"))
        addFps(stream, "Estimated FPS", source.double("estimated-vf-fps"))
        addText(stream, "Hardware decode", source.string("hwdec-current"))
        addText(stream, "Audio codec", source.string("current-tracks/audio/codec"))
        addSampleRate(stream, source.long("audio-params/samplerate"))
        addChannels(stream, source.long("audio-params/channel-count"))

        val statistics = ArrayList<DiagnosticItem>(9)
        addMillis(statistics, "A/V sync", source.double("avsync"))
        addMillis(
            statistics,
            "Total A/V sync change",
            source.double("total-avsync-change"),
        )
        addCounter(
            statistics,
            "Decoder frame drops",
            source.double("decoder-frame-drop-count"),
        )
        addCounter(statistics, "Frame drops", source.double("frame-drop-count"))
        addCounter(statistics, "Mistimed frames", source.double("mistimed-frame-count"))
        addSeconds(statistics, "Cache duration", source.double("demuxer-cache-duration"))
        addByteRate(statistics, "Cache speed", source.double("cache-speed"))
        addBitrate(statistics, "Video bitrate", source.double("video-bitrate"))
        addBitrate(statistics, "Audio bitrate", source.double("audio-bitrate"))

        return PlaybackDiagnostics(stream = stream, statistics = statistics)
    }

    private fun addText(items: MutableList<DiagnosticItem>, label: String, raw: String?) {
        val value = safeText(raw) ?: return
        items.add(DiagnosticItem(label, value))
    }

    private fun addResolution(
        items: MutableList<DiagnosticItem>,
        width: Long?,
        height: Long?,
    ) {
        val value = PlaybackDiagnosticsFormatter.resolution(width, height) ?: return
        items.add(DiagnosticItem("Resolution", value))
    }

    private fun addFps(items: MutableList<DiagnosticItem>, label: String, value: Double?) {
        if (value == null || !value.isFinite() || value <= 0.0 || value > MAX_FPS) return
        items.add(DiagnosticItem(label, "${PlaybackDiagnosticsFormatter.formatDecimal(value, 3)} fps"))
    }

    private fun addSampleRate(items: MutableList<DiagnosticItem>, value: Long?) {
        if (value == null || value !in 1..MAX_SAMPLE_RATE) return
        items.add(DiagnosticItem("Sample rate", "$value Hz"))
    }

    private fun addChannels(items: MutableList<DiagnosticItem>, value: Long?) {
        if (value == null || value !in 1..MAX_CHANNELS) return
        items.add(DiagnosticItem("Channels", "$value ch"))
    }

    private fun addMillis(
        items: MutableList<DiagnosticItem>,
        label: String,
        seconds: Double?,
    ) {
        if (seconds == null || !seconds.isFinite()) return
        if (abs(seconds) > MAX_SYNC_SECONDS) return

        val milliseconds = seconds * 1_000.0
        val magnitude = PlaybackDiagnosticsFormatter.formatDecimal(abs(milliseconds), 2)
        val value = if (magnitude == "0") {
            "0 ms"
        } else {
            val sign = if (milliseconds < 0.0) "-" else "+"
            "$sign$magnitude ms"
        }
        items.add(DiagnosticItem(label, value))
    }

    private fun addSeconds(
        items: MutableList<DiagnosticItem>,
        label: String,
        seconds: Double?,
    ) {
        if (seconds == null || !seconds.isFinite()) return
        if (seconds < 0.0 || seconds > MAX_CACHE_SECONDS) return
        items.add(DiagnosticItem(label, "${PlaybackDiagnosticsFormatter.formatDecimal(seconds, 2)} s"))
    }

    /**
     * Counters arrive as doubles because `getPropertyInt` truncates int64.
     * Require an exact, non-negative integer so a fractional or out-of-range
     * value is never rounded into a plausible-looking count.
     */
    private fun addCounter(
        items: MutableList<DiagnosticItem>,
        label: String,
        value: Double?,
    ) {
        if (value == null || !value.isFinite()) return
        if (value < 0.0 || value > MAX_COUNTER.toDouble()) return
        val whole = value.toLong()
        if (whole.toDouble() != value) return
        items.add(DiagnosticItem(label, whole.toString()))
    }

    private fun addBitrate(
        items: MutableList<DiagnosticItem>,
        label: String,
        bitsPerSecond: Double?,
    ) {
        val value = PlaybackDiagnosticsFormatter.bitrate(bitsPerSecond) ?: return
        items.add(DiagnosticItem(label, value))
    }

    private fun addByteRate(
        items: MutableList<DiagnosticItem>,
        label: String,
        bytesPerSecond: Double?,
    ) {
        val value = PlaybackDiagnosticsFormatter.byteRate(bytesPerSecond) ?: return
        items.add(DiagnosticItem(label, value))
    }

    /**
     * Accepts only short codec/driver tokens: ASCII letters, digits, spaces,
     * and `-_.()`. Long or free-form values (URLs, paths, metadata) are
     * rejected outright so nothing can be partially echoed.
     */
    private fun safeText(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed.length > MAX_TEXT_LENGTH) return null

        val allowed = trimmed.all { character ->
            (character in 'a'..'z') ||
                (character in 'A'..'Z') ||
                (character in '0'..'9') ||
                character == ' ' ||
                character == '-' ||
                character == '_' ||
                character == '.' ||
                character == '(' ||
                character == ')'
        }
        return trimmed.takeIf { allowed }
    }
}

/**
 * Shared, bounded formatting for the full diagnostics overlay and the compact
 * on-screen display.
 *
 * Missing, non-finite and out-of-range values return null so callers can omit
 * the row or show their own "unavailable" marker instead of inventing a value.
 */
internal object PlaybackDiagnosticsFormatter {
    private const val MAX_DIMENSION = 16_384L
    private const val MAX_BITRATE = 100_000_000_000.0
    private const val MAX_BYTE_RATE = 1_000_000_000_000L

    fun resolution(width: Long?, height: Long?): String? {
        if (width == null || height == null) return null
        if (width !in 1..MAX_DIMENSION || height !in 1..MAX_DIMENSION) return null
        return "${width}x$height"
    }

    fun bitrate(bitsPerSecond: Double?): String? {
        if (bitsPerSecond == null || !bitsPerSecond.isFinite()) return null
        if (bitsPerSecond <= 0.0 || bitsPerSecond > MAX_BITRATE) return null

        return when {
            bitsPerSecond >= 1_000_000.0 ->
                "${formatDecimal(bitsPerSecond / 1_000_000.0, 1)} Mbit/s"

            bitsPerSecond >= 1_000.0 ->
                "${formatDecimal(bitsPerSecond / 1_000.0, 0)} kbit/s"

            else -> "${formatDecimal(bitsPerSecond, 0)} bit/s"
        }
    }

    /** Keeps existing diagnostics behavior: zero is formatted, negatives are not. */
    fun byteRate(bytesPerSecond: Double?): String? {
        if (bytesPerSecond == null || !bytesPerSecond.isFinite()) return null
        if (bytesPerSecond < 0.0 || bytesPerSecond > MAX_BYTE_RATE.toDouble()) return null

        return when {
            bytesPerSecond >= 1_048_576.0 ->
                "${formatDecimal(bytesPerSecond / 1_048_576.0, 1)} MiB/s"

            bytesPerSecond >= 1_024.0 ->
                "${formatDecimal(bytesPerSecond / 1_024.0, 1)} KiB/s"

            else -> "${formatDecimal(bytesPerSecond, 0)} B/s"
        }
    }

    /** Locale-independent fixed formatting with trailing zeros trimmed. */
    fun formatDecimal(value: Double, fractionDigits: Int): String {
        val fixed = String.format(Locale.ROOT, "%.${fractionDigits}f", value)
        if (!fixed.contains('.')) return fixed
        val trimmed = fixed.trimEnd('0').trimEnd('.')
        return if (trimmed == "-0") "0" else trimmed
    }
}