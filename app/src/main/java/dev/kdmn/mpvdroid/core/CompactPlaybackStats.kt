package dev.kdmn.mpvdroid.core

/**
 * Four pre-formatted live values for the compact on-screen display.
 *
 * Every field is display-safe and already carries its unit. [UNAVAILABLE] means
 * mpv has no usable value yet; it is never rendered as zero.
 */
data class CompactPlaybackStats(
    val resolution: String,
    val videoBitrate: String,
    val audioBitrate: String,
    val transferSpeed: String,
) {
    companion object {
        const val UNAVAILABLE = "\u2014"

        fun unavailable(): CompactPlaybackStats = CompactPlaybackStats(
            resolution = UNAVAILABLE,
            videoBitrate = UNAVAILABLE,
            audioBitrate = UNAVAILABLE,
            transferSpeed = UNAVAILABLE,
        )
    }
}

/**
 * Reads exactly the five mpv properties needed by [CompactPlaybackStats].
 *
 * This deliberately does not reuse [PlaybackDiagnosticsReader.read] because the
 * compact OSD is polled every 500 ms while visible and should not cross JNI for
 * the other diagnostic properties. Missing, non-finite, zero or out-of-range
 * values become [CompactPlaybackStats.UNAVAILABLE]; no value is derived from
 * the current track or any other property.
 *
 * `video-bitrate`/`audio-bitrate` are mpv's bit/s values and `cache-speed` is
 * the demuxer cache read rate in bytes/s, not a device network throughput
 * measurement.
 */
object CompactPlaybackStatsReader {
    fun read(source: DiagnosticPropertySource): CompactPlaybackStats {
        val unavailable = CompactPlaybackStats.UNAVAILABLE
        return CompactPlaybackStats(
            resolution = PlaybackDiagnosticsFormatter.resolution(
                source.long("width"),
                source.long("height"),
            ) ?: unavailable,
            videoBitrate = bitrate(source.double("video-bitrate")),
            audioBitrate = bitrate(source.double("audio-bitrate")),
            transferSpeed = byteRate(source.double("cache-speed")),
        )
    }

    private fun bitrate(value: Double?): String {
        if (value == null || !value.isFinite() || value <= 0.0) {
            return CompactPlaybackStats.UNAVAILABLE
        }
        return PlaybackDiagnosticsFormatter.bitrate(value)
            ?: CompactPlaybackStats.UNAVAILABLE
    }

    private fun byteRate(value: Double?): String {
        if (value == null || !value.isFinite() || value <= 0.0) {
            return CompactPlaybackStats.UNAVAILABLE
        }
        return PlaybackDiagnosticsFormatter.byteRate(value)
            ?: CompactPlaybackStats.UNAVAILABLE
    }
}