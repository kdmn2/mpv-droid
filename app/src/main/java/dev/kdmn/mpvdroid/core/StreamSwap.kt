package dev.kdmn.mpvdroid.core

/**
 * Identity of a stream that actually loaded in one of the two players.
 *
 * [canonicalIndex] is the position in the main mpv playlist. [playlistId] is
 * mpv's `playlist/N/id` for that position at the time the entry loaded; it is
 * stable for the life of the mpv core and distinguishes entries that share a
 * URL. [url] is the exact canonical playlist filename. All three are memory
 * only and are never rendered, logged or persisted.
 *
 * The secondary player loads a direct URL, so its own playlist id is not the
 * main playlist id. The identity therefore records the main-playlist id and
 * canonical index alongside the direct URL it was loaded from.
 */
data class StreamIdentity(
    val canonicalIndex: Int,
    val playlistId: Int?,
    val url: String,
)

/**
 * Pure transaction model for swapping the main and inset streams.
 *
 * A swap is deliberately two steps, in this order:
 *
 * 1. the main player selects the inset channel's canonical index (the full
 *    playlist is preserved, so the group/browser mapping does not change);
 * 2. only after the main `FILE_LOADED` confirms that channel, the inset loads
 *    the old main channel's canonical URL.
 *
 * Nothing is committed before a success. If the main step fails, the old inset
 * is untouched and the caller can show the normal main error/retry UI. If the
 * inset step fails, the new main keeps playing and the caller shows a generic
 * inset error. No automatic retry or third load is started here.
 *
 * The caller is responsible for supplying identities that are still valid in
 * the current main playlist and for actually calling the mpv operations. This
 * class only validates the pair and enforces the transaction ordering, which
 * keeps it host-testable without an Android Context or mpv.
 */
class StreamSwapCoordinator {
    enum class Phase { IDLE, AWAITING_MAIN, AWAITING_SECONDARY }

    var phase: Phase = Phase.IDLE
        private set

    val isSwapping: Boolean
        get() = phase != Phase.IDLE

    /**
     * Starts a swap and returns the canonical index the main player must
     * select, or null when the pair is not eligible.
     *
     * Both identities must be complete: valid, distinct canonical indices,
     * non-blank URLs, and non-null, distinct main-playlist ids. Two entries may
     * legitimately share the same URL (some playlists repeat a source); their
     * distinct playlist ids still identify them. A disabled option, an already
     * running swap, a missing inset or a same/stale pair returns null and
     * leaves the coordinator idle.
     */
    fun begin(
        enabled: Boolean,
        main: StreamIdentity?,
        secondary: StreamIdentity?,
        channelCount: Int,
    ): Int? {
        if (!enabled || phase != Phase.IDLE) return null
        val mainIdentity = main ?: return null
        val secondaryIdentity = secondary ?: return null
        if (!isValidPair(mainIdentity, secondaryIdentity, channelCount)) return null

        pending = Pending(oldMain = mainIdentity, newMain = secondaryIdentity)
        phase = Phase.AWAITING_MAIN
        return secondaryIdentity.canonicalIndex
    }

    /**
     * Reports the main player's `FILE_LOADED` identity.
     *
     * Returns the old main identity (whose URL must now be loaded into the
     * inset) only when the main actually loaded the requested inset channel.
     * A mismatched or stale callback aborts the transaction and returns null.
     */
    fun onMainLoaded(loaded: StreamIdentity): StreamIdentity? {
        if (phase != Phase.AWAITING_MAIN) return null
        val swap = pending ?: run {
            reset()
            return null
        }
        if (!sameIdentity(loaded, swap.newMain)) {
            reset()
            return null
        }
        phase = Phase.AWAITING_SECONDARY
        return swap.oldMain
    }

    /**
     * Reports a terminal main failure or end.
     *
     * A failed main invalidates the whole transaction, even if the main step
     * had already been confirmed and the inset was still loading. Returns true
     * when it aborted an in-flight swap; the old inset is left untouched by
     * the caller.
     */
    fun onMainFailed(): Boolean {
        if (phase == Phase.IDLE) return false
        reset()
        return true
    }

    /**
     * Reports the inset's `FILE_LOADED` identity. Returns true exactly when it
     * completed the swap (the old main URL actually loaded). A mismatched
     * callback aborts instead of committing a half-swap.
     */
    fun onSecondaryLoaded(loaded: StreamIdentity): Boolean {
        if (phase != Phase.AWAITING_SECONDARY) return false
        val swap = pending ?: run {
            reset()
            return false
        }
        if (!sameIdentity(loaded, swap.oldMain)) {
            reset()
            return false
        }
        reset()
        return true
    }

    /** Reports an inset load failure and aborts the transaction. */
    fun onSecondaryFailed(): Boolean {
        if (phase != Phase.AWAITING_SECONDARY) return false
        reset()
        return true
    }

    /** Abandons any in-flight swap; used on close, source change or teardown. */
    fun cancel() {
        reset()
    }

    private fun isValidPair(
        main: StreamIdentity,
        secondary: StreamIdentity,
        channelCount: Int,
    ): Boolean {
        if (channelCount <= 0) return false
        if (main.canonicalIndex !in 0 until channelCount) return false
        if (secondary.canonicalIndex !in 0 until channelCount) return false
        if (main.canonicalIndex == secondary.canonicalIndex) return false
        if (main.url.isBlank() || secondary.url.isBlank()) return false
        val mainId = main.playlistId ?: return false
        val secondaryId = secondary.playlistId ?: return false
        return mainId != secondaryId
    }

    private fun sameIdentity(actual: StreamIdentity, expected: StreamIdentity): Boolean =
        actual.canonicalIndex == expected.canonicalIndex &&
            actual.url == expected.url &&
            actual.playlistId == expected.playlistId

    private fun reset() {
        phase = Phase.IDLE
        pending = null
    }

    private class Pending(
        val oldMain: StreamIdentity,
        val newMain: StreamIdentity,
    )

    private var pending: Pending? = null
}
