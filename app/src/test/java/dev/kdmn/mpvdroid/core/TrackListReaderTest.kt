package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackListReaderTest {

    private class FakeSource(
        private val ints: Map<String, Int?> = emptyMap(),
        private val strings: Map<String, String?> = emptyMap(),
        private val booleans: Map<String, Boolean?> = emptyMap(),
    ) : TrackPropertySource {
        override fun int(name: String): Int? = ints[name]
        override fun string(name: String): String? = strings[name]
        override fun boolean(name: String): Boolean? = booleans[name]
    }

    @Test
    fun readsAndClassifiesTracks() {
        val tracks = TrackListReader.read(
            FakeSource(
                ints = mapOf(
                    "track-list/count" to 3,
                    "track-list/0/id" to 1,
                    "track-list/1/id" to 2,
                    "track-list/2/id" to 3,
                ),
                strings = mapOf(
                    "track-list/0/type" to "video",
                    "track-list/0/title" to "Main",
                    "track-list/1/type" to "audio",
                    "track-list/1/lang" to "eng",
                    "track-list/1/codec" to "aac",
                    "track-list/2/type" to "sub",
                    "track-list/2/title" to "English",
                ),
                booleans = mapOf(
                    "track-list/0/selected" to true,
                    "track-list/1/selected" to false,
                ),
            ),
        )

        assertEquals(
            listOf(
                TrackInfo(1, TrackKind.VIDEO, "Main", selected = true),
                TrackInfo(2, TrackKind.AUDIO, "Audio 2 (eng, aac)", selected = false),
                TrackInfo(3, TrackKind.SUBTITLE, "English", selected = false),
            ),
            tracks,
        )
    }

    @Test
    fun filtersArtworkUnknownAndInvalidIds() {
        val tracks = TrackListReader.read(
            FakeSource(
                ints = mapOf(
                    "track-list/count" to 10,
                    "track-list/0/id" to 1,
                    "track-list/1/id" to 2,
                    "track-list/2/id" to 3,
                    // index 3 deliberately has no id
                    "track-list/4/id" to -1,
                    "track-list/5/id" to 7,
                    "track-list/6/id" to 7,
                    "track-list/7/id" to 7,
                    "track-list/8/id" to 0,
                    "track-list/9/id" to 8,
                ),
                strings = mapOf(
                    "track-list/0/type" to "video",
                    "track-list/1/type" to "audio",
                    "track-list/2/type" to "attachment",
                    "track-list/3/type" to "audio",
                    "track-list/4/type" to "audio",
                    "track-list/5/type" to "audio",
                    "track-list/6/type" to "audio",
                    "track-list/7/type" to "sub",
                    "track-list/8/type" to "audio",
                    "track-list/9/type" to "audio",
                ),
                booleans = mapOf(
                    "track-list/0/image" to true,
                    "track-list/1/albumart" to true,
                    "track-list/8/image" to false,
                    "track-list/8/albumart" to false,
                    "track-list/9/image" to false,
                    "track-list/9/albumart" to false,
                ),
            ),
        )

        assertEquals(
            listOf(
                TrackInfo(7, TrackKind.AUDIO, "Audio 7", selected = false),
                TrackInfo(7, TrackKind.SUBTITLE, "Subtitle 7", selected = false),
                TrackInfo(8, TrackKind.AUDIO, "Audio 8", selected = false),
            ),
            tracks,
        )
    }

    @Test
    fun countIsBounded() {
        val count = 1000
        val tracks = TrackListReader.read(
            FakeSource(
                ints = buildMap {
                    put("track-list/count", count)
                    for (index in 0 until count) put("track-list/$index/id", index + 1)
                },
                strings = buildMap {
                    for (index in 0 until count) put("track-list/$index/type", "audio")
                },
            ),
        )

        assertEquals(TrackListReader.MAX_TRACKS, tracks.size)
        assertEquals(1, tracks.first().id)
        assertEquals(TrackListReader.MAX_TRACKS, tracks.last().id)
    }

    @Test
    fun missingOrNonPositiveCountYieldsEmptyList() {
        assertTrue(TrackListReader.read(FakeSource()).isEmpty())
        assertTrue(TrackListReader.read(FakeSource(ints = mapOf("track-list/count" to 0))).isEmpty())
        assertTrue(TrackListReader.read(FakeSource(ints = mapOf("track-list/count" to -5))).isEmpty())
    }

    @Test
    fun titlesAreSanitizedAndCannotLeakCredentials() {
        val tracks = TrackListReader.read(
            FakeSource(
                ints = mapOf(
                    "track-list/count" to 4,
                    "track-list/0/id" to 1,
                    "track-list/1/id" to 2,
                    "track-list/2/id" to 3,
                    "track-list/3/id" to 4,
                ),
                strings = mapOf(
                    "track-list/0/type" to "audio",
                    "track-list/0/title" to "  News\n\nUpdate\t ",
                    "track-list/1/type" to "audio",
                    "track-list/1/title" to
                        "rtsp://dummy-pass:pass@example.invalid/live",
                    "track-list/2/type" to "audio",
                    "track-list/2/title" to "x".repeat(500),
                    "track-list/3/type" to "audio",
                    "track-list/3/title" to "dummy-pass:dummy-pass@example.invalid/live",
                ),
            ),
        )

        assertEquals("News Update", tracks[0].label)
        assertEquals("Audio 2", tracks[1].label)
        assertEquals(200, tracks[2].label.length)
        assertEquals("x".repeat(200), tracks[2].label)
        assertEquals("Audio 4", tracks[3].label)
        for (track in tracks.drop(1)) {
            assertFalse(track.label.contains("SI_SECRET"))
            assertFalse(track.label.contains("://"))
            assertFalse(track.label.contains("@"))
        }
    }

    @Test
    fun languageAndCodecAreStrictlySanitized() {
        val tracks = TrackListReader.read(
            FakeSource(
                ints = mapOf(
                    "track-list/count" to 4,
                    "track-list/0/id" to 1,
                    "track-list/1/id" to 2,
                    "track-list/2/id" to 3,
                    "track-list/3/id" to 4,
                ),
                strings = mapOf(
                    "track-list/0/type" to "audio",
                    "track-list/0/lang" to "eng",
                    "track-list/0/codec" to "aac",
                    "track-list/1/type" to "audio",
                    "track-list/1/lang" to "en\nUS",
                    "track-list/1/codec" to "hevc",
                    "track-list/2/type" to "audio",
                    "track-list/2/lang" to
                        "https://dummy-pass:SI_SECRET_DBPASSWORD_4PTEVN08@example.invalid/x",
                    "track-list/2/codec" to "aac?token=dummytoken",
                    "track-list/3/type" to "audio",
                    "track-list/3/lang" to "y".repeat(41),
                ),
            ),
        )

        assertEquals("Audio 1 (eng, aac)", tracks[0].label)
        assertEquals("Audio 2 (en US, hevc)", tracks[1].label)
        assertEquals("Audio 3", tracks[2].label)
        assertEquals("Audio 4", tracks[3].label)
        for (track in tracks.drop(2)) {
            assertFalse(track.label.contains("SI_SECRET"))
            assertFalse(track.label.contains("SECRET_8d4283ad"))
            assertFalse(track.label.contains("://"))
            assertFalse(track.label.contains("?"))
            assertFalse(track.label.contains("@"))
        }
    }

    @Test
    fun selectedReflectsTheBooleanProperty() {
        val tracks = TrackListReader.read(
            FakeSource(
                ints = mapOf(
                    "track-list/count" to 3,
                    "track-list/0/id" to 1,
                    "track-list/1/id" to 2,
                    "track-list/2/id" to 3,
                ),
                strings = mapOf(
                    "track-list/0/type" to "audio",
                    "track-list/1/type" to "audio",
                    "track-list/2/type" to "audio",
                ),
                booleans = mapOf(
                    "track-list/0/selected" to true,
                    "track-list/1/selected" to false,
                ),
            ),
        )

        assertTrue(tracks[0].selected)
        assertFalse(tracks[1].selected)
        assertFalse(tracks[2].selected)
    }
}