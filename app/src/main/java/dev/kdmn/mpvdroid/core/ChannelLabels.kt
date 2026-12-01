package dev.kdmn.mpvdroid.core

/**
 * Builds the only text shown for a playlist entry.
 *
 * Playlist entries come from mpv (`playlist/N/title` and
 * `playlist/N/filename`). Titles are preferred. A filename is only used when
 * it is a plain local-looking file name, never when it is a URL or contains
 * userinfo. Anything else falls back to "Channel N", so a stream URL (which
 * may contain credentials or tokens) can never be rendered as a channel name.
 */
object ChannelLabels {
    private const val MAX_LABEL_LENGTH = 200

    private val whitespace = Regex("\\s+")

    private val safeExtensions = setOf(
        "aac", "ac3", "avi", "eac3", "flac", "flv", "m2ts", "m3u", "m3u8",
        "m4a", "m4v", "mkv", "mov", "mp3", "mp4", "mpeg", "mpg", "mts",
        "oga", "ogg", "opus", "ts", "vob", "wav", "webm", "wmv",
    )

    fun label(index: Int, title: String?, filename: String?): String {
        val label = safeTitle(title) ?: safeFilename(filename) ?: "Channel ${index + 1}"
        return label.take(MAX_LABEL_LENGTH)
    }

    fun safeTitle(raw: String?): String? {
        val cleaned = clean(raw) ?: return null
        if (cleaned.isEmpty()) return null
        if (cleaned.contains("@")) return null
        if (isUrlLike(cleaned)) return null
        return cleaned
    }

    fun safeFilename(raw: String?): String? {
        val cleaned = clean(raw) ?: return null
        if (cleaned.isEmpty()) return null
        if (cleaned.contains("://") || cleaned.contains("@")) return null

        // Query strings/fragments can contain access tokens.
        val path = cleaned.substringBefore('?').substringBefore('#')
        val leaf = path.substringAfterLast('/').substringAfterLast('\\')
        if (leaf.isEmpty() || leaf == "." || leaf == "..") return null
        if (leaf.contains("@") || isUrlLike(leaf)) return null

        val extension = leaf.substringAfterLast('.', missingDelimiterValue = "")
        if (extension.lowercase() !in safeExtensions) return null
        return leaf
    }

    private fun clean(raw: String?): String? {
        if (raw == null) return null
        val builder = StringBuilder(raw.length)
        for (character in raw) {
            builder.append(if (character.isISOControl()) ' ' else character)
        }
        return builder.toString().trim().replace(whitespace, " ")
    }

    private fun isUrlLike(value: String): Boolean {
        val lower = value.lowercase()
        if (lower.contains("://")) return true
        return lower.startsWith("http:") ||
            lower.startsWith("https:") ||
            lower.startsWith("file:") ||
            lower.startsWith("rtsp:") ||
            lower.startsWith("rtmp:") ||
            lower.startsWith("udp:") ||
            lower.startsWith("tcp:")
    }
}