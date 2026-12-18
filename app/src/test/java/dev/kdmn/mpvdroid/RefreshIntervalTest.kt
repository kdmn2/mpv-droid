package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.RefreshInterval
import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshIntervalTest {
    @Test
    fun cyclesThroughEveryChoiceAndWraps() {
        var value = 5
        val seen = ArrayList<Int>()
        repeat(RefreshInterval.CHOICES.size) { value = RefreshInterval.next(value); seen.add(value) }
        assertEquals(listOf(15, 30, 60, 360, 0, 1, 5), seen)
    }

    @Test
    fun anUnknownValueStartsAtTheBeginning() {
        assertEquals(0, RefreshInterval.next(7))
    }

    @Test
    fun combinedListFollowsTheShortestRunningSource() {
        assertEquals(5, RefreshInterval.shortest(listOf(30, 5)))
        assertEquals(30, RefreshInterval.shortest(listOf(30, 0)))
        assertEquals(0, RefreshInterval.shortest(listOf(0, 0)))
    }
}
