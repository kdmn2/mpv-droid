package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.ChannelBrowserRowMapper
import dev.kdmn.mpvdroid.core.ChannelSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelSearchTest {
    @Test
    fun everyWordMustMatchInAnyOrder() {
        val label = "San Francisco 49ers at Los Angeles Chargers"
        assertTrue(ChannelSearch.matches(label, "49ers"))
        assertTrue(ChannelSearch.matches(label, "chargers 49ERS"))
        assertFalse(ChannelSearch.matches(label, "49ers rams"))
        assertTrue(ChannelSearch.matches(label, "  "))
    }

    @Test
    fun onlyMatchingChannelsBecomeRows() {
        val labels = listOf("A at B", "X vs Y", "A at E")
        val rows = ChannelBrowserRowMapper.build(
            labels, listOf("NFL", "NFL", "NHL"),
            isGroupVisible = { true },
            isChannelVisible = { ChannelSearch.matches(labels[it], " at ") },
        )
        assertEquals(2, rows.channelCount)
        assertEquals(null, rows.displayOf(1))
    }
}
