package dev.kdmn.mpvdroid.core

/**
 * Rows rendered by the right-side channel browser.
 *
 * [GroupHeader] rows are non-selectable labels. [Channel] rows carry the
 * canonical mpv playlist index so the UI never has to confuse a display
 * position with `playlist-pos`.
 */
sealed interface ChannelBrowserRow {
    data class GroupHeader(val group: String?) : ChannelBrowserRow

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
    val channelCount: Int get() = canonicalToDisplay.size

    val isEmpty: Boolean get() = rows.isEmpty()

    fun rowAt(displayPosition: Int): ChannelBrowserRow? = rows.getOrNull(displayPosition)

    /** Canonical mpv index for a display row, or null for headers/out-of-range. */
    fun canonicalAt(displayPosition: Int): Int? =
        (rows.getOrNull(displayPosition) as? ChannelBrowserRow.Channel)?.canonicalIndex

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
object ChannelBrowserRowMapper {
    fun build(
        labels: List<String>,
        groups: List<String?>,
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
            if (!isGroupVisible(group)) continue
            indicesByGroup.getOrPut(group) { ArrayList() }.add(canonicalIndex)
        }

        val rows = ArrayList<ChannelBrowserRow>(labels.size + indicesByGroup.size)
        val canonicalToDisplay = HashMap<Int, Int>(labels.size)
        for ((group, indices) in indicesByGroup) {
            rows.add(ChannelBrowserRow.GroupHeader(group))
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