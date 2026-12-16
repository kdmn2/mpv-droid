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
    fun secondaryCacheIsSmallerThanMainAndBothRenderLight() {
        val main = PlayerProfile.options(PlayerRole.MAIN).tuning
        val second = PlayerProfile.options(PlayerRole.SECONDARY).tuning

        assertEquals("64MiB", main["demuxer-max-bytes"])
        assertEquals("16MiB", second["demuxer-max-bytes"])
        assertEquals("bilinear", second["scale"])
        assertEquals("no", second["deband"])
        assertEquals("bilinear", main["scale"])
    }

    @Test
    fun rolesAreStableAndDistinct() {
        assertEquals(listOf(PlayerRole.MAIN, PlayerRole.SECONDARY), PlayerRole.entries)
    }
}
