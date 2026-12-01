package dev.kdmn.mpvdroid.core

import java.util.Locale

/** One component row for the about screen. Both fields are display-safe. */
data class ComponentVersion(
    val name: String,
    val version: String,
)

/**
 * Component inventory for the bundled libmpv build.
 *
 * The static list mirrors `THIRD_PARTY_NOTICES.md` for
 * `dev.jdtech.mpv:libmpv:1.1.0`. Nothing here is read from the device,
 * filesystem, network or mpv configuration. Only [withRuntime] may replace the
 * two versions that mpv exposes as documented scalar string properties.
 *
 * This is deliberately a fixed list: if a component is not in the bundled AAR
 * release notes, it is not listed rather than guessed.
 */
object ComponentVersions {
    const val UNAVAILABLE = "Bundled version unavailable"
    const val APP_NAME = "mpv-droid"

    private const val MAX_VERSION_LENGTH = 64

    private val bundledVersions = listOf(
        ComponentVersion("libmpv", "1.1.0"),
        ComponentVersion("mpv", "0.42.0"),
        ComponentVersion("FFmpeg", "9.0.2"),
        ComponentVersion("libplacebo", "7.387.0"),
        ComponentVersion("libass", "0.17.5"),
        ComponentVersion("dav1d", "1.5.4"),
        ComponentVersion("curl", "8.23.0"),
        ComponentVersion("mbedTLS", "3.6.7"),
        ComponentVersion("Lua", "5.2.4"),
        ComponentVersion("HarfBuzz", "15.1.0"),
        ComponentVersion("FriBidi", "1.0.18"),
        ComponentVersion("FreeType", "2.15.0"),
        ComponentVersion("fontconfig", "2.18.3"),
        ComponentVersion("libunibreak", "8.0"),
        ComponentVersion("libxml2", "2.15.4"),
    )

    /**
     * The exact components and versions bundled in the libmpv AAR 1.1.0 build.
     * Use this before the controller has initialised (or if it failed) so the
     * about screen still shows the real build inventory.
     */
    fun bundled(): List<ComponentVersion> = bundledVersions

    /**
     * Returns [bundled] with the documented runtime `mpv-version` and
     * `ffmpeg-version` values substituted when they are safe to display.
     *
     * A null, blank, URL-like, path-like, control-containing or overlong value
     * is ignored: the bundled build version stays in place. No value is
     * synthesised.
     */
    fun withRuntime(mpv: String?, ffmpeg: String?): List<ComponentVersion> {
        val runtime = mapOf(
            "mpv" to safeVersion(mpv),
            "FFmpeg" to safeVersion(ffmpeg),
        )
        return bundledVersions.map { component ->
            val version = runtime[component.name] ?: component.version
            ComponentVersion(component.name, version)
        }
    }

    /**
     * Builds the app row. [version] is expected from
     * `PackageManager.getPackageInfo(...).versionName`; a missing or unsafe
     * value becomes [UNAVAILABLE].
     */
    fun app(version: String?): ComponentVersion =
        ComponentVersion(APP_NAME, safeVersion(version) ?: UNAVAILABLE)

    /**
     * Accepts only short plain version text. URLs, paths, userinfo and control
     * characters are rejected outright so a runtime value can never leak a
     * source URL or credentials into the UI.
     */
    internal fun safeVersion(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed.length > MAX_VERSION_LENGTH) return null
        if (trimmed.any { it.isISOControl() }) return null

        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.contains("://")) return null
        if (lower.startsWith("http:") ||
            lower.startsWith("https:") ||
            lower.startsWith("file:") ||
            lower.startsWith("rtsp:") ||
            lower.startsWith("rtmp:") ||
            lower.startsWith("udp:") ||
            lower.startsWith("tcp:")
        ) {
            return null
        }
        if (trimmed.contains('@') ||
            trimmed.contains('/') ||
            trimmed.contains('\\') ||
            trimmed.contains('?') ||
            trimmed.contains('#')
        ) {
            return null
        }

        val allowed = trimmed.all { character ->
            (character in 'a'..'z') ||
                (character in 'A'..'Z') ||
                (character in '0'..'9') ||
                character == ' ' ||
                character == '.' ||
                character == '-' ||
                character == '_' ||
                character == '+' ||
                character == '(' ||
                character == ')' ||
                character == '~'
        }
        return trimmed.takeIf { allowed }
    }
}