package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackControlsTest {

    @Test
    fun clockRejectsMissingAndNonFiniteValues() {
        assertEquals(TimeFormat.UNKNOWN, TimeFormat.clock(null))
        assertEquals(TimeFormat.UNKNOWN, TimeFormat.clock(Double.NaN))
        assertEquals(TimeFormat.UNKNOWN, TimeFormat.clock(Double.POSITIVE_INFINITY))
        assertEquals(TimeFormat.UNKNOWN, TimeFormat.clock(Double.NEGATIVE_INFINITY))
    }

    @Test
    fun clockClampsNegativeAndZeroValues() {
        assertEquals("0:00", TimeFormat.clock(-0.001))
        assertEquals("0:00", TimeFormat.clock(-3600.0))
        assertEquals("0:00", TimeFormat.clock(0.0))
    }

    @Test
    fun clockFormatsMinutesAndHours() {
        assertEquals("0:05", TimeFormat.clock(5.9))
        assertEquals("0:59", TimeFormat.clock(59.99))
        assertEquals("1:00", TimeFormat.clock(60.0))
        assertEquals("59:59", TimeFormat.clock(3599.0))
        assertEquals("1:00:00", TimeFormat.clock(3600.0))
        assertEquals("1:01:01", TimeFormat.clock(3661.9))
        assertEquals("25:01:01", TimeFormat.clock(90061.0))
    }

    @Test
    fun shortPressTogglesExactlyOnce() {
        val tracker = CenterPressTracker()

        tracker.begin()
        assertTrue(tracker.release())
        assertFalse(tracker.release())

        tracker.begin()
        assertTrue(tracker.release())
    }

    @Test
    fun longPressConsumesTheRelease() {
        val tracker = CenterPressTracker()

        tracker.begin()
        tracker.longPress()
        assertFalse(tracker.release())

        tracker.begin()
        assertTrue(tracker.release())
    }

    @Test
    fun repeatedLongPressStillConsumesTheRelease() {
        val tracker = CenterPressTracker()

        tracker.begin()
        tracker.longPress()
        tracker.longPress()
        assertFalse(tracker.release())
        assertFalse(tracker.release())
    }

    @Test
    fun cancelAbandonsThePress() {
        val tracker = CenterPressTracker()

        tracker.begin()
        tracker.cancel()
        assertFalse(tracker.release())

        tracker.begin()
        tracker.longPress()
        tracker.cancel()
        tracker.begin()
        assertTrue(tracker.release())
    }

    @Test
    fun longPressWithoutBeginDoesNotAffectTheNextPress() {
        val tracker = CenterPressTracker()

        tracker.longPress()
        tracker.begin()
        assertTrue(tracker.release())
    }

    @Test
    fun repeatedBeginDoesNotProduceExtraToggles() {
        val tracker = CenterPressTracker()

        tracker.begin()
        tracker.begin()
        assertTrue(tracker.release())
        assertFalse(tracker.release())
    }

    @Test
    fun trackChoicesUseMpvPropertyValues() {
        assertEquals("auto", TrackChoice.Auto.propertyValue)
        assertEquals("no", TrackChoice.Off.propertyValue)
        assertEquals("7", TrackChoice.Track(7).propertyValue)
    }

    @Test
    fun playbackStatusDefaultsToUnknownAndPausedOff() {
        val status = PlaybackStatus()

        assertEquals(null, status.positionSeconds)
        assertEquals(null, status.durationSeconds)
        assertFalse(status.paused)
        assertFalse(status.seekable)
    }
}