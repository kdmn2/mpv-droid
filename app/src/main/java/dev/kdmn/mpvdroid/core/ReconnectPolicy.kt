package dev.kdmn.mpvdroid.core

/**
 * Bounded automatic reconnect for a stream that was playing and dropped.
 *
 * The attempt count starts over only after a load has stayed up for
 * [STABLE_MS], so a stream that loads and drops at once cannot loop forever.
 */
class ReconnectPolicy {
    private var loadedAt: Long? = null

    var attempt = 0
        private set

    fun onLoaded(nowMs: Long) {
        loadedAt = nowMs
    }

    /** Delay before the next attempt, or null when it is time to give up. */
    fun nextDelayMs(nowMs: Long): Long? {
        loadedAt?.let { if (nowMs - it >= STABLE_MS) attempt = 0 }
        loadedAt = null
        val delay = DELAYS_MS.getOrNull(attempt) ?: return null
        attempt++
        return delay
    }

    fun reset() {
        attempt = 0
        loadedAt = null
    }

    companion object {
        const val STABLE_MS = 60_000L
        val DELAYS_MS = listOf(2_000L, 5_000L, 10_000L)
    }
}
