package dev.kdmn.mpvdroid.core

/** A channel served by stream-bridge, recognised by the shape of its address. */
data class BridgeChannel(val baseUrl: String, val id: String) {
    companion object {
        private val ADDRESS = Regex(
            """(https?://[^/?#]+)(?:/resilient)?/channel/([A-Za-z0-9._-]{1,200})\.m3u8(?:[?#].*)?""",
            RegexOption.IGNORE_CASE,
        )

        fun parse(url: String?): BridgeChannel? {
            val match = url?.let(ADDRESS::matchEntire) ?: return null
            return BridgeChannel(match.groupValues[1], match.groupValues[2])
        }
    }
}

/** Why a bridge channel is not playing, from its health summary. */
enum class BridgeReason {
    NOT_STARTED,
    ENDED,
    STRUGGLING,
    BRIDGE_DOWN,
    UNKNOWN_CHANNEL,
    NONE,
    ;

    companion object {
        /** [state] is the `state` field of /api/channel-health, null when it could not be read. */
        fun of(state: String?, reachable: Boolean): BridgeReason = when {
            !reachable -> BRIDGE_DOWN
            state == "upcoming" -> NOT_STARTED
            state == "ended" -> ENDED
            state == "struggling" -> STRUGGLING
            state == null -> UNKNOWN_CHANNEL
            else -> NONE
        }
    }
}
