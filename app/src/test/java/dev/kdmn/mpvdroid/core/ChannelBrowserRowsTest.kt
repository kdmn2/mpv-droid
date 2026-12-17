package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelBrowserRowsTest {

    @Test
    fun emptyPlaylistProducesNoRows() {
        val rows = ChannelBrowserRowMapper.build(emptyList(), emptyList()) { true }

        assertEquals(0, rows.channelCount)
        assertEquals(true, rows.isEmpty)
        assertNull(rows.firstChannelDisplay())
        assertNull(rows.canonicalAt(0))
    }

    @Test
    fun groupsUseFirstAppearanceOrderAndKeepPlaylistOrderInsideGroups() {
        val labels = listOf("one", "two", "three", "four")
        val groups = listOf("News", "Sports", "News", null)

        val rows = ChannelBrowserRowMapper.build(labels, groups) { true }

        assertEquals(
            listOf(
                ChannelBrowserRow.GroupHeader("News"),
                ChannelBrowserRow.Channel(0, "one", "News"),
                ChannelBrowserRow.Channel(2, "three", "News"),
                ChannelBrowserRow.GroupHeader("Sports"),
                ChannelBrowserRow.Channel(1, "two", "Sports"),
                ChannelBrowserRow.GroupHeader(null),
                ChannelBrowserRow.Channel(3, "four", null),
            ),
            rows.rows,
        )
        assertEquals(4, rows.channelCount)
    }

    @Test
    fun displayAndCanonicalPositionsRoundTrip() {
        val rows = ChannelBrowserRowMapper.build(
            labels = listOf("a", "b", "c"),
            groups = listOf("G", null, "G"),
        ) { true }

        assertEquals(1, rows.displayOf(0))
        assertEquals(0, rows.canonicalAt(1))
        assertEquals(2, rows.displayOf(2))
        assertEquals(2, rows.canonicalAt(2))
        assertEquals(1, rows.canonicalAt(4))
        assertNull(rows.canonicalAt(0))
        assertNull(rows.displayOf(99))
    }

    @Test
    fun hiddenGroupsRemoveHeaderAndChannelsWithoutRenumberingCanonicalIndices() {
        val rows = ChannelBrowserRowMapper.build(
            labels = listOf("a", "b", "c", "d"),
            groups = listOf("Hide", "Show", "Hide", null),
        ) { group -> group != "Hide" }

        assertEquals(
            listOf(
                ChannelBrowserRow.GroupHeader("Show"),
                ChannelBrowserRow.Channel(1, "b", "Show"),
                ChannelBrowserRow.GroupHeader(null),
                ChannelBrowserRow.Channel(3, "d", null),
            ),
            rows.rows,
        )
        assertNull(rows.displayOf(0))
        assertNull(rows.displayOf(2))
        assertEquals(1, rows.canonicalAt(1))
        assertEquals(3, rows.canonicalAt(3))
        assertEquals(2, rows.channelCount)
    }

    @Test
    fun blankGroupIsTreatedAsUngrouped() {
        val rows = ChannelBrowserRowMapper.build(
            labels = listOf("a", "b"),
            groups = listOf("  ", null),
        ) { true }

        assertEquals(
            listOf(
                ChannelBrowserRow.GroupHeader(null),
                ChannelBrowserRow.Channel(0, "a", null),
                ChannelBrowserRow.Channel(1, "b", null),
            ),
            rows.rows,
        )
    }

    @Test
    fun ungroupedCanBeHiddenIndependently() {
        val rows = ChannelBrowserRowMapper.build(
            labels = listOf("a", "b"),
            groups = listOf(null, "G"),
        ) { group -> group != null }

        assertEquals(
            listOf(
                ChannelBrowserRow.GroupHeader("G"),
                ChannelBrowserRow.Channel(1, "b", "G"),
            ),
            rows.rows,
        )
        assertEquals(1, rows.channelCount)
    }

    @Test
    fun shorterGroupListFallsBackToUngrouped() {
        val rows = ChannelBrowserRowMapper.build(
            labels = listOf("a", "b", "c"),
            groups = listOf("G"),
        ) { true }

        assertEquals(listOf(0, 1, 2), listOf(1, 3, 4).map { rows.canonicalAt(it) })
        assertEquals(ChannelBrowserRow.GroupHeader("G"), rows.rows[0])
        assertEquals(ChannelBrowserRow.GroupHeader(null), rows.rows[2])
    }

    @Test
    fun headerNeighboursSkipToSelectableChannelRows() {
        val rows = ChannelBrowserRowMapper.build(
            labels = listOf("a", "b"),
            groups = listOf("G", "H"),
        ) { true }

        assertEquals(1, rows.channelDisplayAtOrAfter(0))
        assertEquals(1, rows.channelDisplayAtOrAfter(1))
        assertEquals(3, rows.channelDisplayAtOrAfter(2))
        assertEquals(1, rows.channelDisplayAtOrBefore(1))
        assertEquals(1, rows.channelDisplayAtOrBefore(2))
        assertNull(rows.channelDisplayAtOrAfter(4))
        assertEquals(1, rows.firstChannelDisplay())
        assertFalse(rows.isEmpty)
    }
}
class CollapsedGroupRowsTest {
    @Test
    fun collapsedGroupKeepsOnlyItsHeading() {
        val rows = ChannelBrowserRowMapper.build(
            labels = listOf("a", "b", "c"),
            groups = listOf("News", "News", "Film"),
            isCollapsed = { it == "News" },
        ) { true }
        assertEquals(ChannelBrowserRow.GroupHeader("News", true), rows.rowAt(0))
        assertEquals(1, rows.channelCount)
        assertEquals(3, rows.totalCount)
        assertEquals(null, rows.displayOf(0))
        assertEquals(0, rows.headerDisplayOf("News"))
        assertEquals(2, rows.displayOf(2))
    }
}
