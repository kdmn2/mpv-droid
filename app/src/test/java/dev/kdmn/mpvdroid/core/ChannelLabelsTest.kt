package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelLabelsTest {

    @Test
    fun titleIsPreferred() {
        assertEquals(
            "News",
            ChannelLabels.label(index = 0, title = "News", filename = "https://example.invalid/x.m3u8"),
        )
    }

    @Test
    fun blankTitleFallsBackToSafeLocalFilename() {
        assertEquals(
            "movie.mkv",
            ChannelLabels.label(index = 0, title = "   ", filename = "/media/library/movie.mkv"),
        )
    }

    @Test
    fun firstFallbackChannelIsOneBased() {
        assertEquals("Channel 1", ChannelLabels.label(0, null, null))
        assertEquals("Channel 5", ChannelLabels.label(4, " ", " "))
    }

    @Test
    fun urlFilenameNeverBecomesChannelName() {
        val label = ChannelLabels.label(
            index = 0,
            title = null,
            filename = "https://dummy-pass:dummy-pass@example.invalid/live/stream.m3u8?token=dummytoken",
        )
        assertEquals("Channel 1", label)
        assertFalse(label.contains("://"))
        assertFalse(label.contains("dummy-pass"))
        assertFalse(label.contains("token"))
    }

    @Test
    fun credentialedBareFilenameNeverBecomesChannelName() {
        val label = ChannelLabels.label(
            index = 2,
            title = null,
            filename = "dummy-pass:dummy-pass@example.invalid/live.m3u8",
        )
        assertEquals("Channel 3", label)
        assertFalse(label.contains("@"))
    }

    @Test
    fun urlTitleIsRejectedInFavourOfSafeFilename() {
        assertEquals(
            "stream.ts",
            ChannelLabels.label(
                index = 0,
                title = "https://dummy-pass:dummy-pass@example.invalid/live",
                filename = "stream.ts",
            ),
        )
    }

    @Test
    fun urlTitleAndUrlFilenameFallBackToChannelNumber() {
        assertEquals(
            "Channel 1",
            ChannelLabels.label(
                index = 0,
                title = "https://dummy-pass:dummy-pass@example.invalid/live",
                filename = "https://dummy-pass:dummy-pass@example.invalid/live.m3u8",
            ),
        )
    }

    @Test
    fun tokenQueryIsStrippedFromLocalFilename() {
        val label = ChannelLabels.label(
            index = 0,
            title = "",
            filename = "stream.m3u8?token=dummytoken",
        )
        assertEquals("stream.m3u8", label)
        assertFalse(label.contains("?"))
    }

    @Test
    fun unknownExtensionlessNameFallsBackToChannelNumber() {
        assertEquals(
            "Channel 1",
            ChannelLabels.label(index = 0, title = null, filename = "secret-token-value"),
        )
    }

    @Test
    fun controlCharactersAreCollapsedInTitle() {
        assertEquals(
            "News Update",
            ChannelLabels.label(index = 0, title = "  News\n\nUpdate\t ", filename = null),
        )
    }

    @Test
    fun longTitlesAreCapped() {
        val label = ChannelLabels.label(index = 0, title = "x".repeat(500), filename = null)
        assertEquals(200, label.length)
        assertEquals("x".repeat(200), label)
    }

    @Test
    fun helpersRejectUnsafeValues() {
        assertNull(ChannelLabels.safeTitle("https://example.invalid/live"))
        assertNull(ChannelLabels.safeTitle("dummy-pass:dummy-pass@example.invalid"))
        assertNull(ChannelLabels.safeFilename("https://example.invalid/live.m3u8"))
        assertNull(ChannelLabels.safeFilename("dummy-pass:dummy-pass@example.invalid/live.m3u8"))
        assertNull(ChannelLabels.safeFilename(".."))
    }
}