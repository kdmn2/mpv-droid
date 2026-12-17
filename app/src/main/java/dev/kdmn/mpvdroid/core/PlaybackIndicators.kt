package dev.kdmn.mpvdroid.core

import java.util.Locale

/** The one-line stream summary under the progress bar; unknown values are left out. */
object PlaybackIndicators {
    fun read(source: DiagnosticPropertySource): String {
        val size = PlaybackDiagnosticsFormatter.resolution(
            source.long("width"),
            source.long("height"),
        )
        val fps = listOf("container-fps", "estimated-vf-fps")
            .firstNotNullOfOrNull { positive(source.double(it)) }
            ?.let { String.format(Locale.US, "%.2f", it).trimEnd('0').trimEnd('.') + " fps" }
        val decoder = source.string("hwdec-current")
            ?.let { if (it.isEmpty() || it == "no") "SW" else "HW" }
        val video = listOfNotNull(
            source.string("video-format")?.uppercase(Locale.US),
            positive(source.double("video-bitrate"))?.let(PlaybackDiagnosticsFormatter::bitrate),
        ).joinToString(" ")
        val audio = listOfNotNull(
            source.string("audio-codec-name")?.uppercase(Locale.US),
            positive(source.double("audio-bitrate"))?.let(PlaybackDiagnosticsFormatter::bitrate),
        ).joinToString(" ")
        val speed = positive(source.double("cache-speed"))
            ?.let(PlaybackDiagnosticsFormatter::byteRate)
        val dropped = source.long("frame-drop-count")?.takeIf { it > 0 }?.let { "$it dropped" }
        return listOfNotNull(size, fps, decoder, video, audio, speed?.let { "↓ $it" }, dropped)
            .filter { it.isNotEmpty() }
            .joinToString("  ·  ")
    }

    private fun positive(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it > 0.0 }
}
