package dev.kdmn.mpvdroid.core

/**
 * Result of the app-side source check. The validated string is passed to mpv
 * unchanged (apart from trimming surrounding whitespace); mpv remains
 * responsible for parsing the stream/playlist.
 */
sealed interface UrlValidation {
    data class Valid(val url: String) : UrlValidation
    data object Empty : UrlValidation
    data object UnsupportedScheme : UrlValidation
    data object MissingHost : UrlValidation
}

object UrlValidator {
    fun validate(raw: String): UrlValidation {
        val candidate = raw.trim()
        if (candidate.isEmpty()) return UrlValidation.Empty

        val schemeSeparator = candidate.indexOf("://")
        if (schemeSeparator <= 0) return UrlValidation.UnsupportedScheme

        val scheme = candidate.substring(0, schemeSeparator)
        if (!scheme.equals("http", ignoreCase = true) &&
            !scheme.equals("https", ignoreCase = true)
        ) {
            return UrlValidation.UnsupportedScheme
        }

        val remainder = candidate.substring(schemeSeparator + 3)
        val authority = remainder
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (authority.isEmpty()) return UrlValidation.MissingHost

        // Keep userinfo out of the host check; mpv (not this app) handles it.
        val host = authority.substringAfterLast('@')
        if (host.isEmpty() || host.startsWith(":")) return UrlValidation.MissingHost
        if (host.any { it.isWhitespace() || it.isISOControl() }) {
            return UrlValidation.MissingHost
        }

        return UrlValidation.Valid(candidate)
    }
}