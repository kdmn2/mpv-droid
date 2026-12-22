package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.BridgePlaylist
import dev.kdmn.mpvdroid.core.PlaylistMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgePlaylistTest {
    @Test
    fun switchesToTheGuidePlaylist() {
        assertEquals(
            "http://192.168.64.6:8788/playlist-guide.m3u",
            BridgePlaylist.guideUrl("http://192.168.64.6:8788/playlist.m3u"),
        )
        assertEquals("http://h/playlist-guide.m3u?x=1", BridgePlaylist.guideUrl("http://h/playlist?x=1"))
    }

    @Test
    fun leavesOtherAddressesAlone() {
        val other = "http://provider.example/get.php?username=a"
        assertEquals(other, BridgePlaylist.guideUrl(other))
        assertFalse(BridgePlaylist.isBridgePlaylist("http://h/playlist/nfl.m3u"))
        assertTrue(BridgePlaylist.isBridgePlaylist("http://h:8788/playlist.m3u"))
    }

    @Test
    fun oneEntryPerGameWhenDeduplicating() {
        val text = """
            #EXTM3U
            #EXTINF:-1 tvg-id="a" tvg-name="A at B" group-title="NFL",A at B
            http://h/channel/a.m3u8
            #EXTINF:-1 tvg-id="b" tvg-name="A at B" group-title="NFL",A at B
            http://h/channel/b.m3u8
            #EXTINF:-1 tvg-id="c" tvg-name="C at D" group-title="NFL",C at D
            http://h/channel/c.m3u8
        """.trimIndent()
        val merged = PlaylistMerger.merge(listOf(PlaylistMerger.Source(1, text, "http://h/", dedupe = true)))!!
        assertEquals(2, merged.lines().count { it.startsWith("#EXTINF") })
        assertTrue(merged.contains("channel/a.m3u8"))
        assertFalse(merged.contains("channel/b.m3u8"))
        val plain = PlaylistMerger.merge(listOf(PlaylistMerger.Source(1, text, "http://h/")))!!
        assertEquals(3, plain.lines().count { it.startsWith("#EXTINF") })
    }
}
