package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GameRowTest {
    @Test
    fun aGameShowsOneTeamPerLine() {
        assertEquals("Detroit Lions\nMinnesota Vikings", GameRow.title("Detroit Lions at Minnesota Vikings"))
    }

    @Test
    fun otherChannelsStayOnOneLine() {
        assertEquals("NFL RedZone", GameRow.title("NFL RedZone"))
    }
}
