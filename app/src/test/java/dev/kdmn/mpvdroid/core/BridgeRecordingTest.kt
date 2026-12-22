package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeRecordingTest {
    @Test
    fun recordsFromNowOnlyWhenTheGameCannotBeScheduled() {
        assertTrue(BridgeRecording.fallsBack(404))
        assertTrue(BridgeRecording.fallsBack(409))
        assertFalse(BridgeRecording.fallsBack(200))
        assertFalse(BridgeRecording.fallsBack(503))
    }
}
