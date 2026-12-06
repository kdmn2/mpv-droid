package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerProfileTest {

    @Test
    fun mainProfileKeepsTheOriginalOptionValues() {
        val options = PlayerProfile.options(PlayerRole.MAIN)

        assertEquals("audiotrack,opensles", options.audioOutput)
        assertNull(options.audioTrack)
        assertEquals("yes", options.audioSetMediaRole)
        assertEquals("mediacodec,mediacodec-copy", options.hwdec)
        assertNull(options.hwdecSoftwareFallback)
    }

    @Test
    fun secondaryProfileDisablesAudioBeforeInit() {
        val options = PlayerProfile.options(PlayerRole.SECONDARY)

        assertEquals("null", options.audioOutput)
        assertEquals("no", options.audioTrack)
        assertEquals("no", options.audioSetMediaRole)
    }

    @Test
    fun secondaryProfileUsesHardwareDecodeWithoutCpuFallback() {
        val options = PlayerProfile.options(PlayerRole.SECONDARY)

        assertEquals("mediacodec", options.hwdec)
        assertEquals("no", options.hwdecSoftwareFallback)
    }

    @Test
    fun rolesAreStableAndDistinct() {
        assertEquals(listOf(PlayerRole.MAIN, PlayerRole.SECONDARY), PlayerRole.entries)
    }
}
