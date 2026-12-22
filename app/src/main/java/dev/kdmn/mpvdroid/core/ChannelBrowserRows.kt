package dev.kdmn.mpvdroid.core

/**
 * Rows rendered by the right-side channel browser.
 *
 * [GroupHeader] rows fold their group away and back. [Channel] rows carry the
 * canonical mpv playlist index so the UI never has to confuse a display
 * position with `playlist-pos`.
 */
sealed interface ChannelBrowserRow {
    data class GroupHeader(
        val group: String?,
        val collapsed: Boolean = false,
    ) : ChannelBrowserRow {
        /** Channels in the group, shown or folded away. Not part of equality. */
        var size: Int = 0
            internal set
    }

    /** Games of the teams the user follows, above everything else. */
    data class FollowedHeader(val collapsed: Boolean, val size: Int) : ChannelBrowserRow

    data class FollowedChannel(val canonicalIndex: Int, val label: String) : ChannelBrowserRow

    data class FavoritesHeader(val collapsed: Boolean, val size: Int) : ChannelBrowserRow

    /** A marked channel; [canonicalIndex] is null when another source has it. */
    data class FavoriteChannel(
        val favorite: Favorite,
        val canonicalIndex: Int?,
    ) : ChannelBrowserRow

    data class Channel(
        val canonicalIndex: Int,
        val label: String,
        val group: String?,
    ) : ChannelBrowserRow
}

/**
 * Immutable display list with a canonical-index <-> display-position map.
 *
 * Hidden groups are absent from [rows] but remain in the canonical playlist;
 * their channels are simply not displayable until the group is shown again.
 */
class ChannelBrowserRows private constructor(
    val rows: List<ChannelBrowserRow>,
    private val canonicalToDisplay: Map<Int, Int>,
) {
    /** Channels on screen; those in collapsed groups are not counted. */
    val channelCount: Int get() = canonicalToDisplay.size

    /** Channels in every shown group, collapsed or not. */
    val totalCount: Int
        get() = rows.sumOf { (it as? ChannelBrowserRow.GroupHeader)?.size ?: 0 }

    fun headerDisplayOf(group: String?): Int? =
        rows.indexOfFirst { it is ChannelBrowserRow.GroupHeader && it.group == group }
            .takeIf { it >= 0 }

    val isEmpty: Boolean get() = rows.isEmpty()

    fun rowAt(displayPosition: Int): ChannelBrowserRow? = rows.getOrNull(displayPosition)

    /** Canonical mpv index for a display row, or null for headers/out-of-range. */
    fun canonicalAt(displayPosition: Int): Int? =
        when (val row = rows.getOrNull(displayPosition)) {
            is ChannelBrowserRow.Channel -> row.canonicalIndex
            is ChannelBrowserRow.FavoriteChannel -> row.canonicalIndex
            is ChannelBrowserRow.FollowedChannel -> row.canonicalIndex
            else -> null
        }

    /** The same rows below a favourites group. */
    fun withFavorites(
        favorites: List<ChannelBrowserRow.FavoriteChannel>,
        collapsed: Boolean,
    ): ChannelBrowserRows {
        if (favorites.isEmpty()) return this
        val top = listOf(ChannelBrowserRow.FavoritesHeader(collapsed, favorites.size)) +
            if (collapsed) emptyList() else favorites
        return ChannelBrowserRows(top + rows, canonicalToDisplay.mapValues { it.value + top.size })
    }

    /** The same rows below a group of followed teams' games. */
    fun withFollowed(
        followed: List<ChannelBrowserRow.FollowedChannel>,
        collapsed: Boolean,
    ): ChannelBrowserRows {
        if (followed.isEmpty()) return this
        val top = listOf(ChannelBrowserRow.FollowedHeader(collapsed, followed.size)) +
            if (collapsed) emptyList() else followed
        return ChannelBrowserRows(top + rows, canonicalToDisplay.mapValues { it.value + top.size })
    }

    /** Display row for a canonical mpv index, or null when the group is hidden. */
    fun displayOf(canonicalIndex: Int): Int? = canonicalToDisplay[canonicalIndex]

    fun firstChannelDisplay(): Int? = rows.indexOfFirst { it is ChannelBrowserRow.Channel }
        .takeIf { it >= 0 }

    /** First channel row at or after [displayPosition]; skips group headers. */
    fun channelDisplayAtOrAfter(displayPosition: Int): Int? {
        if (displayPosition < 0) return firstChannelDisplay()
        for (index in displayPosition until rows.size) {
            if (rows[index] is ChannelBrowserRow.Channel) return index
        }
        return null
    }

    /** First channel row at or before [displayPosition]; skips group headers. */
    fun channelDisplayAtOrBefore(displayPosition: Int): Int? {
        if (rows.isEmpty()) return null
        for (index in minOf(displayPosition, rows.lastIndex) downTo 0) {
            if (rows[index] is ChannelBrowserRow.Channel) return index
        }
        return null
    }

    internal companion object {
        fun of(
            rows: List<ChannelBrowserRow>,
            canonicalToDisplay: Map<Int, Int>,
        ): ChannelBrowserRows = ChannelBrowserRows(rows, canonicalToDisplay)

        val EMPTY: ChannelBrowserRows = ChannelBrowserRows(emptyList(), emptyMap())
    }
}

/**
 * Builds grouped browser rows from playlist labels and per-entry group names.
 *
 * - Groups appear in stable first-appearance order.
 * - Channels keep their original playlist order inside each group.
 * - A null/blank group becomes one trailing-as-encountered "Ungrouped" group.
 * - Hidden groups disappear entirely (header and channels); the canonical
 *   playlist is never reordered or mutated.
 */
object ChannelSearch {
    /** True when every word typed appears somewhere in [label], ignoring case. */
    fun matches(label: String, query: String): Boolean {
        val words = query.lowercase().split(' ').filter { it.isNotEmpty() }
        val text = label.lowercase()
        return words.all { text.contains(it) }
    }
}

object ChannelBrowserRowMapper {
    fun build(
        labels: List<String>,
        groups: List<String?>,
        isCollapsed: (String?) -> Boolean = { false },
        isChannelVisible: (Int) -> Boolean = { true },
        isGroupVisible: (String?) -> Boolean,
    ): ChannelBrowserRows {
        if (labels.isEmpty()) return ChannelBrowserRows.EMPTY

        // Collect visible indices per group. LinkedHashMap keeps the first
        // appearance order of groups (including the synthetic null group)
        // while each group's bucket keeps playlist order.
        val indicesByGroup = LinkedHashMap<String?, MutableList<Int>>()
        for (canonicalIndex in labels.indices) {
            val group = groups.getOrNull(canonicalIndex)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            if (!isGroupVisible(group) || !isChannelVisible(canonicalIndex)) continue
            indicesByGroup.getOrPut(group) { ArrayList() }.add(canonicalIndex)
        }

        val rows = ArrayList<ChannelBrowserRow>(labels.size + indicesByGroup.size)
        val canonicalToDisplay = HashMap<Int, Int>(labels.size)
        for ((group, indices) in indicesByGroup) {
            val collapsed = isCollapsed(group)
            rows.add(ChannelBrowserRow.GroupHeader(group, collapsed).also { it.size = indices.size })
            if (collapsed) continue
            for (canonicalIndex in indices) {
                canonicalToDisplay[canonicalIndex] = rows.size
                rows.add(
                    ChannelBrowserRow.Channel(
                        canonicalIndex = canonicalIndex,
                        label = labels[canonicalIndex],
                        group = group,
                    ),
                )
            }
        }

        return ChannelBrowserRows.of(rows, canonicalToDisplay)
    }
}