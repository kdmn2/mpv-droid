package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelRecallTest {

    private fun entry(index: Int, id: Int? = index) = RecalledChannel(
        playlistId = id,
        canonicalIndex = index,
    )

    @Test
    fun noHistoryHasNoCurrentOrPrevious() {
        val recall = ChannelRecall()

        assertNull(recall.current())
        assertNull(recall.previous())
        assertEquals(emptyList<RecalledChannel>(), recall.entries())
    }

    @Test
    fun firstSuccessIsCurrentWithoutPrevious() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))

        assertEquals(entry(0), recall.current())
        assertNull(recall.previous())
    }

    @Test
    fun secondDistinctSuccessBecomesPrevious() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))
        recall.recordLoaded(entry(1))

        assertEquals(entry(1), recall.current())
        assertEquals(entry(0), recall.previous())
    }

    @Test
    fun aAndBToggleKeepsBothDirections() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0)) // A
        recall.recordLoaded(entry(1)) // B
        recall.recordLoaded(entry(0)) // A again
        assertEquals(entry(1), recall.previous())

        recall.recordLoaded(entry(1)) // B again
        assertEquals(entry(0), recall.previous())
    }

    @Test
    fun sameEntryReloadDoesNotDropPrevious() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))
        recall.recordLoaded(entry(1))
        recall.recordLoaded(entry(1))

        assertEquals(entry(1), recall.current())
        assertEquals(entry(0), recall.previous())
        assertEquals(2, recall.entries().size)
    }

    @Test
    fun retryRefreshesPositionWithoutDuplicating() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))
        recall.recordLoaded(entry(1))
        recall.recordLoaded(entry(1, id = 1))

        assertEquals(listOf(entry(1), entry(0)), recall.entries())
    }

    @Test
    fun failedAttemptIsSimplyNotRecorded() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))
        // A failed selection of entry 1 never calls recordLoaded.
        assertNull(recall.previous())
        assertEquals(entry(0), recall.current())
    }

    @Test
    fun thirdDistinctSuccessDropsTheOldest() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))
        recall.recordLoaded(entry(1))
        recall.recordLoaded(entry(2))

        assertEquals(entry(2), recall.current())
        assertEquals(entry(1), recall.previous())
        assertEquals(listOf(entry(2), entry(1)), recall.entries())
    }

    @Test
    fun duplicateUrlsAtDifferentIndicesAreDistinct() {
        val recall = ChannelRecall()

        // Same URL means no playlist id can be read; indices still distinguish.
        recall.recordLoaded(entry(0, id = null))
        recall.recordLoaded(entry(1, id = null))

        assertEquals(entry(1, id = null), recall.current())
        assertEquals(entry(0, id = null), recall.previous())
    }

    @Test
    fun samePlaylistIdUpdatesIndexWithoutDuplicating() {
        val recall = ChannelRecall()

        recall.recordLoaded(RecalledChannel(playlistId = 7, canonicalIndex = 0))
        recall.recordLoaded(RecalledChannel(playlistId = 8, canonicalIndex = 1))
        recall.recordLoaded(RecalledChannel(playlistId = 7, canonicalIndex = 5))

        assertEquals(
            listOf(
                RecalledChannel(playlistId = 7, canonicalIndex = 5),
                RecalledChannel(playlistId = 8, canonicalIndex = 1),
            ),
            recall.entries(),
        )
    }

    @Test
    fun retainValidDropsEntriesOutsideThePlaylist() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))
        recall.recordLoaded(entry(1))
        recall.retainValid { it.canonicalIndex in 0..0 }

        assertEquals(listOf(entry(0)), recall.entries())
        assertNull(recall.previous())
    }

    @Test
    fun clearForgetsBothChannels() {
        val recall = ChannelRecall()

        recall.recordLoaded(entry(0))
        recall.recordLoaded(entry(1))
        recall.clear()

        assertNull(recall.current())
        assertNull(recall.previous())
    }
}
