package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextMenuFeaturesTest {

    @Test
    fun idsAreStableAndUnique() {
        assertEquals(
            listOf(
                "audio",
                "subtitles",
                "video",
                "channels",
                "second_stream",
                "stream_information",
                "statistics",
            ),
            ContextMenuFeature.entries.map { it.id },
        )
        assertEquals(
            ContextMenuFeature.entries.size,
            ContextMenuFeature.entries.map { it.id }.toSet().size,
        )
    }

    @Test
    fun defaultVisibilityIncludesEveryFeature() {
        assertEquals(ContextMenuFeature.entries.toSet(), ContextMenuFeature.DEFAULT_VISIBLE)
        assertEquals(ContextMenuFeature.entries, ContextMenuFeature.visible(emptySet()))
    }

    @Test
    fun hiddenFeaturesAreRemovedButOrderIsPreserved() {
        val hidden = setOf(
            ContextMenuFeature.STATISTICS,
            ContextMenuFeature.AUDIO,
            ContextMenuFeature.CHANNELS,
        )
        assertEquals(
            listOf(
                ContextMenuFeature.SUBTITLES,
                ContextMenuFeature.VIDEO,
                ContextMenuFeature.SECOND_STREAM,
                ContextMenuFeature.STREAM_INFORMATION,
            ),
            ContextMenuFeature.visible(hidden),
        )
    }

    @Test
    fun everyFeatureMayBeHidden() {
        assertTrue(ContextMenuFeature.visible(ContextMenuFeature.entries.toSet()).isEmpty())
    }

    @Test
    fun persistedIdsResolveOnlyKnownFeatures() {
        assertEquals(ContextMenuFeature.AUDIO, ContextMenuFeature.fromId("audio"))
        assertEquals(
            ContextMenuFeature.SECOND_STREAM,
            ContextMenuFeature.fromId("second_stream"),
        )
        assertEquals(
            ContextMenuFeature.STREAM_INFORMATION,
            ContextMenuFeature.fromId(" stream_information "),
        )
        assertNull(ContextMenuFeature.fromId("unknown"))
        assertNull(ContextMenuFeature.fromId(null))
    }

    @Test
    fun hiddenIdSetDropsUnknownAndDuplicateValues() {
        assertEquals(
            setOf(ContextMenuFeature.SUBTITLES, ContextMenuFeature.STATISTICS),
            ContextMenuFeature.hiddenFromIds(
                setOf("subtitles", "statistics", "subtitles", "not-a-feature"),
            ),
        )
    }
}