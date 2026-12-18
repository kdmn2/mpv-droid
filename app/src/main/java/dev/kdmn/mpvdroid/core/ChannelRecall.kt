package dev.kdmn.mpvdroid.core

/**
 * One successfully loaded mpv playlist entry.
 *
 * [playlistId] is mpv's `playlist/N/id`, which is stable for the lifetime of
 * the mpv core and distinct even when two entries share the same URL. It is
 * only held in memory and is never persisted or rendered. [canonicalIndex] is
 * the mpv playlist position used to select the entry again.
 */
data class RecalledChannel(
    val playlistId: Int?,
    val canonicalIndex: Int,
)

/**
 * Remembers the two most recent distinct, successfully loaded channels.
 *
 * This is deliberately display-independent: it stores canonical mpv playlist
 * positions, so a group being hidden or the browser rows being reordered can
 * never change which channel is recalled.
 *
 * Only a real file-loaded success may call [recordLoaded]. Recording the same
 * entry again (a retry or a reload of the current channel) refreshes its
 * position without dropping the previous channel, so A -> B -> A -> B keeps
 * toggling instead of losing history. A failed attempt must not be recorded.
 */
class ChannelRecall(private val maxEntries: Int = 2) {
    private val capacity = maxEntries.coerceAtLeast(2)
    private val recent = ArrayList<RecalledChannel>(capacity)

    /** Most recently loaded channel, or null before the first success. */
    fun current(): RecalledChannel? = recent.getOrNull(0)

    /** The other channel of the pair, or null until two channels succeeded. */
    fun previous(): RecalledChannel? = recent.getOrNull(1)

    fun recordLoaded(entry: RecalledChannel) {
        val existing = recent.indexOfFirst { sameEntry(it, entry) }
        if (existing == 0) {
            // Same channel retried or reloaded: keep the previous channel.
            recent[0] = entry
            return
        }
        if (existing > 0) recent.removeAt(existing)
        recent.add(0, entry)
        while (recent.size > capacity) recent.removeAt(recent.lastIndex)
    }

    /** Drops entries the current playlist no longer contains. */
    fun retainValid(predicate: (RecalledChannel) -> Boolean) {
        recent.removeAll { !predicate(it) }
    }

    /** Follows entries to their new positions; [move] returns null for a lost one. */
    fun remap(move: (RecalledChannel) -> RecalledChannel?) {
        val moved = recent.mapNotNull(move)
        recent.clear()
        recent.addAll(moved)
    }

    fun clear() {
        recent.clear()
    }

    /** In-memory snapshot, for diagnostics and tests only. */
    fun entries(): List<RecalledChannel> = recent.toList()

    private fun sameEntry(a: RecalledChannel, b: RecalledChannel): Boolean =
        if (a.playlistId != null && b.playlistId != null) {
            a.playlistId == b.playlistId
        } else {
            a.canonicalIndex == b.canonicalIndex
        }
}
