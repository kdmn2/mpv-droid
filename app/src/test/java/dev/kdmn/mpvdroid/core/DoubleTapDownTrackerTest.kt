package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapDownTrackerTest {

    private fun tracker() = DoubleTapDownTracker(timeoutMs = 300L, longPressTimeoutMs = 500L)

    @Test
    fun secondCompleteTapInsideWindowFiresOnce() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 50L))

        tracker.beginPress(timeMs = 300L, repeatCount = 0)
        assertTrue(tracker.finishPress(timeMs = 350L))
        assertFalse(tracker.finishPress(timeMs = 400L))
    }

    @Test
    fun secondDownExactlyAtTimeoutStillCounts() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 100L))

        tracker.beginPress(timeMs = 400L, repeatCount = 0)
        assertTrue(tracker.finishPress(timeMs = 450L))
    }

    @Test
    fun secondDownAfterTimeoutStartsANewPair() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 100L))

        // 301 ms after the first up: the old tap has expired.
        tracker.beginPress(timeMs = 401L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 450L))

        tracker.beginPress(timeMs = 600L, repeatCount = 0)
        assertTrue(tracker.finishPress(timeMs = 650L))
    }

    @Test
    fun autoRepeatCancelsAndNeverCounts() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 40L))

        // A held key sends repeated down events; the pending tap is dropped.
        tracker.beginPress(timeMs = 100L, repeatCount = 1)
        assertFalse(tracker.finishPress(timeMs = 140L))
        assertFalse(tracker.isTracking())

        tracker.beginPress(timeMs = 200L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 240L))
        tracker.beginPress(timeMs = 300L, repeatCount = 0)
        assertTrue(tracker.finishPress(timeMs = 340L))
    }

    @Test
    fun longPressMarkerCancelsPendingPair() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 50L))

        tracker.beginPress(timeMs = 100L, repeatCount = 0)
        tracker.markLongPress()
        assertFalse(tracker.finishPress(timeMs = 200L))
        assertFalse(tracker.isTracking())

        tracker.beginPress(timeMs = 300L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 350L))
    }

    @Test
    fun heldKeyByDurationDoesNotCountAndClearsPending() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 500L))
        assertFalse(tracker.isTracking())

        tracker.beginPress(timeMs = 550L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 600L))
    }

    @Test
    fun longSecondTapDoesNotFire() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 50L))

        tracker.beginPress(timeMs = 100L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 600L))
        assertFalse(tracker.isTracking())

        tracker.beginPress(timeMs = 650L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 700L))
    }

    @Test
    fun cancelDropsPendingFirstTap() {
        val tracker = tracker()

        tracker.beginPress(timeMs = 0L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 50L))
        assertTrue(tracker.isTracking())

        tracker.cancel()
        assertFalse(tracker.isTracking())

        tracker.beginPress(timeMs = 100L, repeatCount = 0)
        assertFalse(tracker.finishPress(timeMs = 150L))
    }

    @Test
    fun releaseWithoutPressDoesNothing() {
        val tracker = tracker()

        assertFalse(tracker.finishPress(timeMs = 100L))
        assertFalse(tracker.isTracking())
    }
}
