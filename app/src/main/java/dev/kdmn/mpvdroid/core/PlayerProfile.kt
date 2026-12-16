package dev.kdmn.mpvdroid.core

/**
 * Which of the app's libmpv instances an `MpvController` drives.
 *
 * [MAIN] is the existing player and keeps its published option set unchanged.
 * [SECONDARY] is the experimental in-app second stream: it must never produce
 * audio, must not fall back to CPU video decoding, and must not interfere with
 * the main player's state.
 */
enum class PlayerRole { MAIN, SECONDARY }

/**
 * Fixed mpv option values that differ between the two player roles.
 *
 * A null field means the option is not written at all, which is what keeps the
 * main player's option set byte-for-byte identical to the pre-second-stream
 * behaviour.
 */
data class PlayerOptions(
    val audioOutput: String,
    val audioTrack: String?,
    val audioSetMediaRole: String,
    val hwdec: String,
    val hwdecSoftwareFallback: String?,
    /** Extra mpv options (cache caps, lighter rendering), written before init. */
    val tuning: Map<String, String> = emptyMap(),
)

/**
 * Cheap rendering for both players: with two streams on a small TV GPU, mpv's
 * default scalers, dithering and linear-light passes cost frames.
 */
private val LIGHT_RENDERING = mapOf(
    "scale" to "bilinear",
    "cscale" to "bilinear",
    "dscale" to "bilinear",
    "dither-depth" to "no",
    "correct-downscaling" to "no",
    "linear-downscaling" to "no",
    "sigmoid-upscaling" to "no",
    "hdr-compute-peak" to "no",
    "deband" to "no",
)

/**
 * Demuxer cache caps. mpv's default is 150 MiB forward per instance; two
 * instances on a small TV device should not each reserve that much.
 */
private val MAIN_TUNING = LIGHT_RENDERING + mapOf(
    "demuxer-max-bytes" to "64MiB",
    "demuxer-max-back-bytes" to "16MiB",
)

private val SECONDARY_TUNING = LIGHT_RENDERING + mapOf(
    "demuxer-max-bytes" to "16MiB",
    "demuxer-max-back-bytes" to "4MiB",
)

/** Typed role profiles; [PlayerRole.MAIN] is the default for every player. */
object PlayerProfile {
    fun options(role: PlayerRole): PlayerOptions = when (role) {
        PlayerRole.MAIN -> PlayerOptions(
            audioOutput = "audiotrack,opensles",
            audioTrack = null,
            audioSetMediaRole = "yes",
            hwdec = "mediacodec,mediacodec-copy",
            hwdecSoftwareFallback = null,
            tuning = MAIN_TUNING,
        )
        PlayerRole.SECONDARY -> PlayerOptions(
            // Audio is disabled before init so the second stream never takes
            // an audio focus, mixes with the main stream or emits sound.
            audioOutput = "null",
            audioTrack = "no",
            audioSetMediaRole = "no",
            // Hardware decode only: if MediaCodec cannot handle the stream the
            // secondary player fails visibly instead of silently burning CPU.
            hwdec = "mediacodec",
            hwdecSoftwareFallback = "no",
            tuning = SECONDARY_TUNING,
        )
    }
}
