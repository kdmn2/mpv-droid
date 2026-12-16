package dev.kdmn.mpvdroid.core

/** One selectable value of an mpv option. */
data class MpvChoice(val label: String, val value: String)

/**
 * One mpv option offered in Settings. With no [choices] the value is typed in.
 * An option the user has not set is left at the app's (or mpv's) default.
 */
data class MpvOption(
    val name: String,
    val title: String,
    val choices: List<MpvChoice> = emptyList(),
    val hint: String = "",
)

data class MpvCategory(val title: String, val options: List<MpvOption>)

object MpvOptionCatalog {
    private fun values(vararg values: String) = values.map { MpvChoice(it, it) }

    private fun named(vararg pairs: Pair<String, String>) =
        pairs.map { MpvChoice(it.first, it.second) }

    private val onOff = named("On" to "yes", "Off" to "no")
    private val scalers =
        values("bilinear", "bicubic_fast", "spline36", "lanczos", "ewa_lanczos", "mitchell")
    private val levels = values("-30", "-20", "-10", "-5", "0", "5", "10", "20", "30")
    private val cacheSizes = named(
        "16 MB" to "16MiB", "32 MB" to "32MiB", "64 MB" to "64MiB",
        "128 MB" to "128MiB", "256 MB" to "256MiB",
    )

    val categories: List<MpvCategory> = listOf(
        MpvCategory(
            "Video",
            listOf(
                MpvOption(
                    "hwdec", "Hardware decoding",
                    named(
                        "Auto (direct, then copy)" to "mediacodec,mediacodec-copy",
                        "Direct" to "mediacodec",
                        "Copy" to "mediacodec-copy",
                        "Software" to "no",
                    ),
                ),
                MpvOption("profile", "Quality preset", values("fast", "high-quality", "low-latency")),
                MpvOption("scale", "Upscaler", scalers),
                MpvOption("cscale", "Chroma scaler", scalers),
                MpvOption("dscale", "Downscaler", scalers),
                MpvOption("deband", "Debanding", onOff),
                MpvOption("dither-depth", "Dithering", named("Off" to "no", "Auto" to "auto")),
                MpvOption("deinterlace", "Deinterlace", named("On" to "yes", "Off" to "no", "Auto" to "auto")),
                MpvOption("video-sync", "Video sync", values("audio", "display-resample", "display-vdrop")),
                MpvOption("interpolation", "Motion interpolation", onOff, "Needs display-resample video sync"),
                MpvOption("framedrop", "Frame dropping", values("vo", "decoder", "decoder+vo", "no")),
                MpvOption(
                    "tone-mapping", "HDR tone mapping",
                    values("auto", "bt.2390", "spline", "reinhard", "hable", "mobius", "clip"),
                ),
                MpvOption("hdr-compute-peak", "HDR peak detection", named("On" to "yes", "Off" to "no", "Auto" to "auto")),
                MpvOption("brightness", "Brightness", levels),
                MpvOption("contrast", "Contrast", levels),
                MpvOption("saturation", "Saturation", levels),
                MpvOption("gamma", "Gamma", levels),
                MpvOption("hue", "Hue", levels),
            ),
        ),
        MpvCategory(
            "Audio",
            listOf(
                MpvOption("alang", "Preferred languages", hint = "e.g. eng,fra"),
                MpvOption("audio-channels", "Channels", named("Auto" to "auto-safe", "Stereo" to "stereo", "5.1" to "5.1", "7.1" to "7.1")),
                MpvOption(
                    "audio-spdif", "Passthrough",
                    named("Off" to "", "AC3" to "ac3", "AC3 and E-AC3" to "ac3,eac3", "All" to "ac3,eac3,dts,dts-hd,truehd"),
                ),
                MpvOption("volume-max", "Maximum volume", values("100", "130", "150", "200")),
                MpvOption("volume", "Volume", values("50", "75", "100", "125", "150")),
                MpvOption("af", "Loudness normalisation", named("Off" to "", "On" to "lavfi=[dynaudnorm]")),
                MpvOption("audio-delay", "Delay (seconds)", values("-0.5", "-0.25", "-0.1", "0", "0.1", "0.25", "0.5")),
                MpvOption("audio-pitch-correction", "Pitch correction", onOff),
            ),
        ),
        MpvCategory(
            "Subtitles",
            listOf(
                MpvOption("slang", "Preferred languages", hint = "e.g. eng,fra"),
                MpvOption("sub-visibility", "Show subtitles", onOff),
                MpvOption("sub-scale", "Size", values("0.6", "0.8", "1", "1.25", "1.5", "2")),
                MpvOption("sub-pos", "Vertical position", values("70", "80", "90", "95", "100")),
                MpvOption("sub-color", "Colour", named("White" to "#FFFFFF", "Yellow" to "#FFFF00", "Grey" to "#BBBBBB")),
                MpvOption("sub-outline-size", "Outline size", values("0", "1", "2", "3", "4")),
                MpvOption("sub-back-color", "Background", named("None" to "#00000000", "Shaded" to "#80000000", "Black" to "#FF000000")),
                MpvOption("sub-border-style", "Border style", values("outline-and-shadow", "opaque-box", "background-box")),
                MpvOption("sub-bold", "Bold", onOff),
                MpvOption("sub-ass-override", "Override styled subtitles", values("no", "yes", "scale", "force", "strip")),
                MpvOption("sub-delay", "Delay (seconds)", values("-2", "-1", "-0.5", "0", "0.5", "1", "2")),
            ),
        ),
        MpvCategory(
            "Network & cache",
            listOf(
                MpvOption("cache", "Cache", named("Auto" to "auto", "On" to "yes", "Off" to "no")),
                MpvOption("demuxer-max-bytes", "Forward cache size", cacheSizes),
                MpvOption("demuxer-max-back-bytes", "Backward cache size", cacheSizes),
                MpvOption("demuxer-readahead-secs", "Read ahead (seconds)", values("1", "5", "10", "30", "60")),
                MpvOption("cache-pause-wait", "Buffer before resuming (seconds)", values("1", "2", "5", "10")),
                MpvOption("network-timeout", "Network timeout (seconds)", values("10", "30", "60", "120")),
                MpvOption("hls-bitrate", "HLS quality", named("Highest" to "max", "Lowest" to "min", "Up to 3 Mbit" to "3000000", "Up to 6 Mbit" to "6000000")),
                MpvOption("user-agent", "User agent"),
                MpvOption("referrer", "Referrer"),
                MpvOption("http-header-fields", "HTTP headers", hint = "Name: value, comma separated"),
            ),
        ),
    )

    val all: List<MpvOption> = categories.flatMap { it.options }
}

/** Parses the free-form "advanced options" text, written like mpv.conf. */
object MpvConf {
    /**
     * Options the app owns: changing them would break the video surface or
     * remote control, weaken TLS, run scripts, or write files and logs that
     * can contain the source URL.
     */
    private val reserved = setOf(
        "vo", "wid", "gpu-context", "android-surface-size", "force-window", "idle",
        "keep-open", "config", "config-dir", "include", "load-scripts", "scripts", "script",
        "script-opts", "osc", "log-file", "msg-level", "terminal", "tls-verify", "tls-ca-file",
        "dump-stats", "stream-record", "record-file", "o",
    )
    private val reservedPrefixes = listOf("input-", "script-", "screenshot", "watch-later", "scripts-")

    data class Parsed(val options: Map<String, String>, val rejected: List<String>)

    fun isAllowed(name: String): Boolean {
        val base = name.removeSuffix("-append").removeSuffix("-add").removeSuffix("-set")
        return base !in reserved && reservedPrefixes.none(base::startsWith)
    }

    /**
     * One `name=value` per line; a bare `name` means `name=yes` and `no-name`
     * means `name=no`. `#` starts a comment line. A later line wins.
     */
    fun parse(text: String): Parsed {
        val options = LinkedHashMap<String, String>()
        val rejected = ArrayList<String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("--")
            if (line.isEmpty() || line.startsWith("#")) continue
            var name = line.substringBefore('=').trim()
            var value = if ('=' in line) line.substringAfter('=').trim() else "yes"
            if ('=' !in line && name.startsWith("no-")) {
                name = name.removePrefix("no-")
                value = "no"
            }
            if (value.length >= 2 && value.first() == value.last() && value.first() in "\"'") {
                value = value.substring(1, value.length - 1)
            }
            if (!name.matches(Regex("[a-z0-9][a-z0-9-]*")) || !isAllowed(name)) {
                rejected.add(name)
            } else {
                options.remove(name)
                options[name] = value
            }
        }
        return Parsed(options, rejected)
    }
}
