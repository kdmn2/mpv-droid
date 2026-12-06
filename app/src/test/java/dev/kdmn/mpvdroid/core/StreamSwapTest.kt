package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSwapTest {

    private fun identity(
        index: Int,
        id: Int,
        url: String = "https://example.test/channel-$index.m3u8",
    ) = StreamIdentity(canonicalIndex = index, playlistId = id, url = url)

    @Test
    fun disabledOptionNeverStarts() {
        val swap = StreamSwapCoordinator()

        assertNull(swap.begin(enabled = false, main = identity(0, 10), secondary = identity(1, 11), channelCount = 2))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun missingInsetNeverStarts() {
        val swap = StreamSwapCoordinator()

        assertNull(swap.begin(enabled = true, main = identity(0, 10), secondary = null, channelCount = 2))
        assertNull(swap.begin(enabled = true, main = null, secondary = identity(1, 11), channelCount = 2))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun sameEntryNeverStarts() {
        val swap = StreamSwapCoordinator()

        assertNull(swap.begin(enabled = true, main = identity(1, 11), secondary = identity(1, 11), channelCount = 2))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun samePlaylistIdAtDifferentIndicesNeverStarts() {
        val swap = StreamSwapCoordinator()

        assertNull(swap.begin(enabled = true, main = identity(0, 10), secondary = identity(1, 10), channelCount = 2))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun missingPlaylistIdNeverStarts() {
        val swap = StreamSwapCoordinator()

        assertNull(
            swap.begin(
                enabled = true,
                main = StreamIdentity(0, null, "https://example.test/a.m3u8"),
                secondary = identity(1, 11),
                channelCount = 2,
            ),
        )
        assertNull(
            swap.begin(
                enabled = true,
                main = identity(0, 10),
                secondary = StreamIdentity(1, null, "https://example.test/b.m3u8"),
                channelCount = 2,
            ),
        )
        assertFalse(swap.isSwapping)
    }

    @Test
    fun staleOrOutOfRangeIndicesNeverStart() {
        val swap = StreamSwapCoordinator()

        assertNull(swap.begin(enabled = true, main = identity(0, 10), secondary = identity(2, 11), channelCount = 2))
        assertNull(swap.begin(enabled = true, main = identity(-1, 10), secondary = identity(1, 11), channelCount = 2))
        assertNull(swap.begin(enabled = true, main = identity(0, 10), secondary = identity(1, 11), channelCount = 0))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun differentEntriesWithTheSameUrlCanStillSwap() {
        val sameUrl = "https://example.test/round-robin.m3u8"
        val a = identity(0, 10, sameUrl)
        val b = identity(1, 11, sameUrl)
        val swap = StreamSwapCoordinator()

        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))
        assertEquals(a, swap.onMainLoaded(b))
        assertTrue(swap.onSecondaryLoaded(a))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun aAndBToggleRepeatedlyInBothDirections() {
        val a = identity(0, 10, "https://example.test/a.m3u8")
        val b = identity(1, 11, "https://example.test/b.m3u8")

        repeat(3) {
            val forward = StreamSwapCoordinator()
            assertEquals(1, forward.begin(enabled = true, main = a, secondary = b, channelCount = 2))
            assertEquals(a, forward.onMainLoaded(b))
            assertTrue(forward.onSecondaryLoaded(a))
            assertFalse(forward.isSwapping)

            val back = StreamSwapCoordinator()
            assertEquals(0, back.begin(enabled = true, main = b, secondary = a, channelCount = 2))
            assertEquals(b, back.onMainLoaded(a))
            assertTrue(back.onSecondaryLoaded(b))
            assertFalse(back.isSwapping)
        }
    }

    @Test
    fun mainFailureAbortsBeforeMainIsConfirmed() {
        val a = identity(0, 10)
        val b = identity(1, 11)
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))

        assertTrue(swap.onMainFailed())
        assertFalse(swap.isSwapping)
        assertFalse(swap.onSecondaryLoaded(a))
    }

    @Test
    fun mainFailureAbortsEvenAfterMainWasConfirmed() {
        val a = identity(0, 10)
        val b = identity(1, 11)
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))
        assertEquals(a, swap.onMainLoaded(b))

        assertTrue(swap.onMainFailed())
        assertFalse(swap.isSwapping)
        assertFalse(swap.onSecondaryLoaded(a))
    }

    @Test
    fun secondaryFailureBeforeMainConfirmationLeavesMainStepPending() {
        val a = identity(0, 10)
        val b = identity(1, 11)
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))

        assertFalse(swap.onSecondaryFailed())
        assertTrue(swap.isSwapping)
        assertEquals(a, swap.onMainLoaded(b))
        assertTrue(swap.onSecondaryFailed())
        assertFalse(swap.isSwapping)
    }

    @Test
    fun staleMainLoadAbortsInsteadOfAdvancing() {
        val a = identity(0, 10)
        val b = identity(1, 11)
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))

        assertNull(swap.onMainLoaded(identity(2, 12)))
        assertFalse(swap.isSwapping)
        assertFalse(swap.onSecondaryLoaded(a))
    }

    @Test
    fun mainLoadWithAChangedUrlIsStale() {
        val a = identity(0, 10, "https://example.test/a.m3u8")
        val b = identity(1, 11, "https://example.test/b.m3u8")
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))

        assertNull(swap.onMainLoaded(identity(1, 11, "https://example.test/redirected.m3u8")))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun staleSecondaryLoadAbortsInsteadOfCommittingHalfASwap() {
        val a = identity(0, 10)
        val b = identity(1, 11)
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))
        assertEquals(a, swap.onMainLoaded(b))

        assertFalse(swap.onSecondaryLoaded(identity(2, 12)))
        assertFalse(swap.isSwapping)
        assertFalse(swap.onSecondaryLoaded(a))
    }

    @Test
    fun secondaryLoadWithAChangedUrlIsStale() {
        val a = identity(0, 10, "https://example.test/a.m3u8")
        val b = identity(1, 11, "https://example.test/b.m3u8")
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))
        assertEquals(a, swap.onMainLoaded(b))

        assertFalse(swap.onSecondaryLoaded(identity(0, 10, "https://example.test/redirected.m3u8")))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun cancelAbortsEitherPhase() {
        val a = identity(0, 10)
        val b = identity(1, 11)

        val beforeMain = StreamSwapCoordinator()
        assertEquals(1, beforeMain.begin(enabled = true, main = a, secondary = b, channelCount = 2))
        beforeMain.cancel()
        assertFalse(beforeMain.isSwapping)
        assertNull(beforeMain.onMainLoaded(b))

        val beforeSecondary = StreamSwapCoordinator()
        assertEquals(1, beforeSecondary.begin(enabled = true, main = a, secondary = b, channelCount = 2))
        assertEquals(a, beforeSecondary.onMainLoaded(b))
        beforeSecondary.cancel()
        assertFalse(beforeSecondary.isSwapping)
        assertFalse(beforeSecondary.onSecondaryLoaded(a))
    }

    @Test
    fun lateCallbacksAfterCompletionAreIgnored() {
        val a = identity(0, 10)
        val b = identity(1, 11)
        val swap = StreamSwapCoordinator()
        assertEquals(1, swap.begin(enabled = true, main = a, secondary = b, channelCount = 2))
        assertEquals(a, swap.onMainLoaded(b))
        assertTrue(swap.onSecondaryLoaded(a))

        assertFalse(swap.onMainFailed())
        assertFalse(swap.onSecondaryFailed())
        assertNull(swap.onMainLoaded(b))
        assertFalse(swap.onSecondaryLoaded(a))
        assertFalse(swap.isSwapping)
    }

    @Test
    fun callbacksOutsideTheirPhaseAreIgnored() {
        val a = identity(0, 10)
        val b = identity(1, 11)
        val swap = StreamSwapCoordinator()

        assertNull(swap.onMainLoaded(b))
        assertFalse(swap.onSecondaryLoaded(a))
        assertFalse(swap.onMainFailed())
        assertFalse(swap.onSecondaryFailed())
        assertFalse(swap.isSwapping)
    }
}
