package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.BridgeChannel
import dev.kdmn.mpvdroid.core.BridgeReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeChannelTest {
    @Test
    fun recognisesBridgeChannelAddresses() {
        assertEquals(
            BridgeChannel("http://192.168.64.6:8788", "ch-ps-104175"),
            BridgeChannel.parse("http://192.168.64.6:8788/channel/ch-ps-104175.m3u8"),
        )
        assertEquals(
            BridgeChannel("https://bridge.lan", "ch-33751"),
            BridgeChannel.parse("https://bridge.lan/resilient/channel/ch-33751.m3u8?x=1"),
        )
    }

    @Test
    fun ignoresOtherAddresses() {
        assertNull(BridgeChannel.parse("http://host/live/stream.m3u8"))
        assertNull(BridgeChannel.parse("/data/user/0/app/files/list.m3u"))
        assertNull(BridgeChannel.parse("http://host/channel/a/b.m3u8"))
        assertNull(BridgeChannel.parse(null))
    }

    @Test
    fun explainsTheHealthState() {
        assertEquals(BridgeReason.BRIDGE_DOWN, BridgeReason.of(null, reachable = false))
        assertEquals(BridgeReason.NOT_STARTED, BridgeReason.of("upcoming", true))
        assertEquals(BridgeReason.ENDED, BridgeReason.of("ended", true))
        assertEquals(BridgeReason.STRUGGLING, BridgeReason.of("struggling", true))
        assertEquals(BridgeReason.UNKNOWN_CHANNEL, BridgeReason.of(null, true))
        assertEquals(BridgeReason.NONE, BridgeReason.of("ok", true))
        assertEquals(BridgeReason.NONE, BridgeReason.of("idle", true))
    }
}
