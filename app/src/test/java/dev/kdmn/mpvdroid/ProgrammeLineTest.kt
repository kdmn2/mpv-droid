package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.NowNext
import dev.kdmn.mpvdroid.core.Programme
import dev.kdmn.mpvdroid.core.ProgrammeLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgrammeLineTest {
    private val minute = 60_000L

    @Test
    fun aProgrammeWithAnotherNameIsShownAsIs() {
        val now = Programme(0, 60 * minute, "Evening news")
        assertEquals(
            ProgrammeLine.Title("Evening news"),
            ProgrammeLine.describe("BBC One", NowNext(now, null), 10 * minute),
        )
    }

    @Test
    fun theGameItselfSaysHowLongAgoItBegan() {
        val now = Programme(0, 240 * minute, "San Francisco 49ers at Los Angeles Chargers")
        assertEquals(
            ProgrammeLine.Started(41),
            ProgrammeLine.describe("San Francisco 49ers at Los Angeles Chargers", NowNext(now, null), 41 * minute),
        )
    }

    @Test
    fun aGameThatJustBeganKeepsItsTitle() {
        val now = Programme(0, 240 * minute, "A at B")
        assertEquals(ProgrammeLine.Title("A at B"), ProgrammeLine.describe("A at B", NowNext(now, null), 20_000L))
    }

    @Test
    fun nothingOnYetShowsTheStartTime() {
        val next = Programme(120 * minute, 300 * minute, "A at B")
        assertEquals(
            ProgrammeLine.Upcoming(120 * minute, 90),
            ProgrammeLine.describe("A at B", NowNext(null, next), 30 * minute),
        )
    }

    @Test
    fun noGuideNoLine() {
        assertNull(ProgrammeLine.describe("A", null, 0))
    }
}
