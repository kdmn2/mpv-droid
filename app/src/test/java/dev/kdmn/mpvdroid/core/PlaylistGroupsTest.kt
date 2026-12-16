package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class PlaylistGroupsTest {
    private val base = "https://example.test/lists/main.m3u"

    @Test
    fun parsesGroupTitleAndPreservesAbsoluteStreamText() {
        val text = """
            #EXTM3U
            #EXTINF:-1 tvg-id="a,b" group-title="News, World" tvg-name="x",Channel One
            https://example.test/one.m3u8?token=abc#fragment
            #EXTINF:-1 group-title="Sports",Channel, Two
            http://dummy-pass:dummy-pass@example.test/live?token=dummytoken
            #EXTINF:-1 group-title="Local",Stream
            rtsp://example.test/stream?x=1
        """.trimIndent()

        val metadata = PlaylistGroupParser.parse(text, base)

        assertEquals(
            listOf(
                GroupMetadataEntry(
                    "https://example.test/one.m3u8?token=abc#fragment",
                    "News, World",
                ),
                GroupMetadataEntry(
                    "http://dummy-pass:dummy-pass@example.test/live?token=dummytoken",
                    "Sports",
                ),
                GroupMetadataEntry("rtsp://example.test/stream?x=1", "Local"),
            ),
            metadata.entries.map { GroupMetadataEntry(it.url, it.group) },
        )
    }

    @Test
    fun resolvesOnlyRelativeUrlsAgainstTheFinalBase() {
        val text = """
            #EXTINF:-1 group-title="A",One
            streams/one.m3u8
            #EXTINF:-1 group-title="B",Two
            ../shared/two.ts?token=keep#frag
        """.trimIndent()

        val metadata = PlaylistGroupParser.parse(text, base)

        assertEquals("https://example.test/lists/streams/one.m3u8", metadata.entries[0].url)
        assertEquals("https://example.test/shared/two.ts?token=keep#frag", metadata.entries[1].url)
    }

    @Test
    fun handlesBomCrLfAndEmptyTitles() {
        val text = "\uFEFF#EXTM3U\r\n#EXTINF:-1 group-title=\"News\",\r\nhttps://example.test/one\r\n"

        val metadata = PlaylistGroupParser.parse(text, base)

        assertEquals(
            listOf(GroupMetadataEntry("https://example.test/one", "News")),
            metadata.entries.map { GroupMetadataEntry(it.url, it.group) },
        )
    }

    @Test
    fun extgrpWorksAsPendingAndAsSection() {
        val section = """
            #EXTGRP:News
            #EXTINF:-1,One
            https://example.test/one
            #EXTINF:-1,Two
            https://example.test/two
        """.trimIndent()
        assertEquals(
            listOf("News", "News"),
            PlaylistGroupParser.parse(section, base).entries.map { it.group },
        )

        val pending = """
            #EXTINF:-1,One
            #EXTGRP:News
            https://example.test/one
            #EXTINF:-1,Two
            #EXTGRP:Sports
            https://example.test/two
        """.trimIndent()
        assertEquals(
            listOf("News", "Sports"),
            PlaylistGroupParser.parse(pending, base).entries.map { it.group },
        )
    }

    @Test
    fun explicitGroupTitleOverridesSectionIncludingAnEmptyValue() {
        val text = """
            #EXTGRP:Section
            #EXTINF:-1 group-title="Explicit",One
            https://example.test/one
            #EXTINF:-1,Two
            https://example.test/two
            #EXTINF:-1 group-title="",Three
            https://example.test/three
        """.trimIndent()

        assertEquals(
            listOf("Explicit", "Section", null),
            PlaylistGroupParser.parse(text, base).entries.map { it.group },
        )
    }

    @Test
    fun hlsMediaPlaylistsProduceNoMetadata() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXTINF:10,segment
            https://example.test/seg1.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        assertTrue(PlaylistGroupParser.parse(text, base).entries.isEmpty())
    }

    @Test
    fun oversizedTextIsRejectedAndEntryCountIsBounded() {
        val oversized = "x".repeat(16 * 1024 * 1024 + 1)
        assertTrue(PlaylistGroupParser.parse(oversized, base).entries.isEmpty())

        val builder = StringBuilder()
        for (index in 0 until 20_005) {
            builder.append("#EXTINF:-1,Channel ")
                .append(index)
                .append('\n')
                .append("https://example.test/")
                .append(index)
                .append('\n')
        }

        assertEquals(20_000, PlaylistGroupParser.parse(builder.toString(), base).entries.size)
    }

    @Test
    fun groupNamesAreSanitizedAndCapped() {
        assertEquals(
            "News Update",
            PlaylistGroupParser.sanitizeGroup("  News\n\nUpdate\t "),
        )
        assertNull(PlaylistGroupParser.sanitizeGroup("http://user:pass@example.test"))
        assertNull(PlaylistGroupParser.sanitizeGroup("user:pass@example.test"))
        assertNull(PlaylistGroupParser.sanitizeGroup("rtsp://example.test"))
        assertNull(PlaylistGroupParser.sanitizeGroup("   "))
        assertEquals("x".repeat(120), PlaylistGroupParser.sanitizeGroup("x".repeat(200)))
        assertEquals("News & Sports", PlaylistGroupParser.sanitizeGroup("News & Sports"))
    }

    @Test
    fun matcherUsesExactUrlAndOccurrenceOrder() {
        val metadata = PlaylistGroupMetadata(
            listOf(
                GroupMetadataEntry("https://example.test/a", "News"),
                GroupMetadataEntry("https://example.test/b", "Sports"),
                GroupMetadataEntry("https://example.test/a", "Weather"),
                GroupMetadataEntry("https://example.test/c", null),
            ),
        )

        assertEquals(
            listOf("News", "Sports", "Weather", null, null, null),
            PlaylistGroupMatcher.groupsFor(
                listOf(
                    "https://example.test/a",
                    "https://example.test/b",
                    "https://example.test/a",
                    "https://example.test/b",
                    "https://example.test/missing",
                    "https://example.test/c",
                ),
                metadata,
            ),
        )
    }

    @Test
    fun matcherNeverGuessesByOrdinal() {
        val metadata = PlaylistGroupMetadata(
            listOf(
                GroupMetadataEntry("https://example.test/a", "News"),
                GroupMetadataEntry("https://example.test/b", "Sports"),
            ),
        )

        assertEquals(
            listOf("Sports", "News"),
            PlaylistGroupMatcher.groupsFor(
                listOf("https://example.test/b", "https://example.test/a"),
                metadata,
            ),
        )
        assertEquals(
            listOf("News"),
            PlaylistGroupMatcher.groupsFor(listOf("https://example.test/a"), metadata),
        )
    }

    @Test
    fun layoutKeepsCanonicalIndexesAndStableFirstAppearanceSections() {
        val urls = listOf(
            "https://example.test/a",
            "https://example.test/b",
            "https://example.test/c",
            "https://example.test/d",
        )
        val metadata = PlaylistGroupMetadata(
            listOf(
                GroupMetadataEntry("https://example.test/a", "News"),
                GroupMetadataEntry("https://example.test/b", "News"),
                GroupMetadataEntry("https://example.test/c", "Sports"),
                GroupMetadataEntry("https://example.test/d", null),
            ),
        )

        val items = PlaylistGroupLayout.items(urls, metadata)
        assertEquals(listOf(0, 1, 2, 3), items.map { it.index })
        assertEquals(listOf("News", "News", "Sports", null), items.map { it.group })

        val sections = PlaylistGroupLayout.sections(urls, metadata)
        assertEquals(listOf("News", "Sports", null), sections.map { it.name })
        assertEquals(listOf("News", "Sports", "Ungrouped"), sections.map { it.displayName })
        assertEquals(listOf(0, 1), sections[0].items.map { it.index })
        assertEquals(listOf(2), sections[1].items.map { it.index })
        assertEquals(listOf(3), sections[2].items.map { it.index })

        assertEquals(
            listOf(2, 3),
            PlaylistGroupLayout.visibleItems(urls, metadata, setOf("News")).map { it.index },
        )
        assertEquals(
            listOf("Sports", "Ungrouped"),
            PlaylistGroupLayout.sections(urls, metadata, setOf("News")).map { it.displayName },
        )
        assertEquals(
            listOf("News", "Sports"),
            PlaylistGroupLayout.sections(urls, metadata, showUngrouped = false)
                .map { it.displayName },
        )
        assertEquals(
            listOf("News", "Sports", "Ungrouped"),
            PlaylistGroupLayout.sections(urls, metadata, setOf("Missing"))
                .map { it.displayName },
        )
    }

    @Test
    fun ungroupedVisibilityIsSeparateFromARealGroupNamedUngrouped() {
        val urls = listOf("https://example.test/a")
        val realGroup = PlaylistGroupMetadata(
            listOf(GroupMetadataEntry("https://example.test/a", "Ungrouped")),
        )

        // showUngrouped only controls the null fallback, never a real label.
        assertEquals(
            listOf("Ungrouped"),
            PlaylistGroupLayout.visibleItems(urls, realGroup, showUngrouped = false)
                .map { it.group },
        )
        assertTrue(
            PlaylistGroupLayout.visibleItems(urls, realGroup, setOf("Ungrouped"))
                .isEmpty(),
        )

        val noMetadata = PlaylistGroupMetadata(emptyList())
        assertEquals(1, PlaylistGroupLayout.visibleItems(urls, noMetadata).size)
        assertTrue(
            PlaylistGroupLayout.visibleItems(urls, noMetadata, showUngrouped = false)
                .isEmpty(),
        )
    }

    @Test
    fun visibilityUpdatesRejectUnsafeLabels() {
        assertEquals(
            setOf("News"),
            GroupVisibility.withVisible(emptySet(), "News", visible = false),
        )
        assertEquals(
            emptySet<String>(),
            GroupVisibility.withVisible(setOf("News"), "News", visible = true),
        )
        assertNull(
            GroupVisibility.withVisible(emptySet(), "http://user:pass@example.test", false),
        )
        assertNull(GroupVisibility.withVisible(emptySet(), "  ", false))
    }

    @Test
    fun decodesUtf8BomAndFallsBackToLatin1() {
        val bomText = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "#EXTM3U".toByteArray(StandardCharsets.UTF_8)
        assertEquals("#EXTM3U", PlaylistGroupText.decode(bomText))

        assertEquals(
            "Café",
            PlaylistGroupText.decode("Café".toByteArray(StandardCharsets.UTF_8)),
        )
        assertEquals(
            "Café",
            PlaylistGroupText.decode("Café".toByteArray(StandardCharsets.ISO_8859_1)),
        )
        assertEquals("", PlaylistGroupText.decode(ByteArray(0)))
    }
}