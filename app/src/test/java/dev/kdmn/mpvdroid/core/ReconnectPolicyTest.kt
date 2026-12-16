package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReconnectPolicyTest {
    private val policy = ReconnectPolicy()

    @Test
    fun backsOffThenGivesUp() {
        assertEquals(2_000L, policy.nextDelayMs(0))
        assertEquals(5_000L, policy.nextDelayMs(1))
        assertEquals(10_000L, policy.nextDelayMs(2))
        assertNull(policy.nextDelayMs(3))
    }

    @Test
    fun aShortLivedLoadDoesNotRestartTheCount() {
        policy.nextDelayMs(0)
        policy.onLoaded(1_000)

        assertEquals(5_000L, policy.nextDelayMs(2_000))
    }

    @Test
    fun aStableLoadRestartsTheCount() {
        policy.nextDelayMs(0)
        policy.nextDelayMs(1)
        policy.onLoaded(10_000)

        assertEquals(2_000L, policy.nextDelayMs(10_000 + ReconnectPolicy.STABLE_MS))
    }
}
