package dev.kdmn.mpvdroid.core

/** stream-bridge lists games that have not started yet in its guide playlist. */
object BridgePlaylist {
    private val LIVE_ONLY = Regex("""(https?://[^/?#]+)/playlist(?:\.m3u)?(\?[^#]*)?""", RegexOption.IGNORE_CASE)

    /** True for the live-only playlist of a bridge, the one that has a guide version. */
    fun isBridgePlaylist(url: String): Boolean = LIVE_ONLY.matches(url.trim())

    /** The same bridge's guide playlist (live and upcoming), or [url] when it is not one. */
    fun guideUrl(url: String): String {
        val match = LIVE_ONLY.matchEntire(url.trim()) ?: return url
        return "${match.groupValues[1]}/playlist-guide.m3u${match.groupValues[2]}"
    }
}
