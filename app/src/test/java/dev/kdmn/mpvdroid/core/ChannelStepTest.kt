package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelStepTest {
    private val order = listOf(2, 0, 3)

    @Test
    fun stepsInBrowserOrderAndWraps() {
        assertEquals(0, ChannelStep.target(order, 2, 1))
        assertEquals(2, ChannelStep.target(order, 3, 1))
        assertEquals(3, ChannelStep.target(order, 2, -1))
    }

    @Test
    fun hiddenCurrentChannelEntersFromTheMatchingEnd() {
        assertEquals(2, ChannelStep.target(order, 1, 1))
        assertEquals(3, ChannelStep.target(order, 1, -1))
    }

    @Test
    fun nothingToStepTo() {
        assertNull(ChannelStep.target(emptyList(), 0, 1))
        assertNull(ChannelStep.target(listOf(0), 0, 1))
    }
}
