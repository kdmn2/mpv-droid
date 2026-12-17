package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AllSourcesTest {
    @Test
    fun mergeKeepsGroupsGuideKeysOptionsAndResolvesAddresses() {
        val first = "#EXTM3U url-tvg=\"http://guide/a.xml\"\n" +
            "#EXTINF:-1 tvg-id=\"one\" group-title=\"News\",One\n" +
            "#EXTVLCOPT:http-user-agent=x\nlive/one.ts\n"
        val second = "#EXTM3U\n#EXTINF:-1,Two\nhttp://b/two.ts\n"
        val merged = PlaylistMerger.merge(
            listOf(
                PlaylistMerger.Source(0, first, "http://a/list.m3u"),
                PlaylistMerger.Source(1, second, "http://b/list.m3u"),
            ),
        )!!
        val entries = PlaylistGroupParser.parse(merged, "/x/all.m3u").entries
        assertEquals(listOf("http://a/live/one.ts", "http://b/two.ts"), entries.map { it.url })
        assertEquals(listOf("News", null), entries.map { it.group })
        assertEquals("one", entries[0].tvgId)
        assert("#EXTVLCOPT:http-user-agent=x\nhttp://a/live/one.ts" in merged)
        assertEquals("http://guide/a.xml", PlaylistMerger.epgUrl(merged.lineSequence(), 0))
        assertNull(PlaylistMerger.epgUrl(merged.lineSequence(), 1))
    }

    @Test
    fun favouriteIsFoundByAddressThenByNameInItsOwnSource() {
        val favorite = Favorite("http://a/1", "One", 0)
        assertEquals(1, favorite.indexIn(listOf("x", "http://a/1"), listOf("a", "b"), 1))
        assertEquals(0, favorite.indexIn(listOf("new"), listOf("One"), 0))
        assertNull(favorite.indexIn(listOf("new"), listOf("One"), 1))
    }

    @Test
    fun favouritesSitAboveTheGroups() {
        val favorite = ChannelBrowserRow.FavoriteChannel(Favorite("u", "a", 0), 0)
        val rows = ChannelBrowserRowMapper.build(listOf("a"), listOf("G")) { true }
            .withFavorites(listOf(favorite), collapsed = false)
        assertEquals(favorite, rows.rowAt(1))
        assertEquals(3, rows.displayOf(0))
        assertEquals(1, rows.totalCount)
    }
}
