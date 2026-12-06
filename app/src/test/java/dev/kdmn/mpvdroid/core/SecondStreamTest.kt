package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SecondStreamTest {

    @Test
    fun insetUsesThirtyPercentWidthWhenHeightAllows() {
        val frame = SecondStreamGeometry.frame(
            screenWidth = 1920,
            screenHeight = 1080,
            margin = 16,
        )

        assertEquals(16, frame.left)
        assertEquals(16, frame.top)
        assertEquals(576, frame.width)
        assertEquals(324, frame.height)
    }

    @Test
    fun insetKeepsSixteenByNineAspect() {
        val frame = SecondStreamGeometry.frame(1920, 1080, 0)

        assertEquals(frame.width * 9, frame.height * 16)
    }

    @Test
    fun insetHeightIsCappedAtFortyFivePercent() {
        // 30% width would need 324 px height, but 45% of 400 is 180.
        val frame = SecondStreamGeometry.frame(
            screenWidth = 1920,
            screenHeight = 400,
            margin = 0,
        )

        assertEquals(180, frame.height)
        assertEquals(320, frame.width)
        assertEquals(180 * 16, 320 * 9)
    }

    @Test
    fun insetShrinksWidthToPreserveAspectWhenHeightCaps() {
        val frame = SecondStreamGeometry.frame(1000, 300, 0)

        // max width 300 -> 169 px height, max height 135 -> width 240.
        assertEquals(135, frame.height)
        assertEquals(240, frame.width)
    }

    @Test
    fun insetIsZeroForUnlaidOutParent() {
        val frame = SecondStreamGeometry.frame(0, 0, 12)

        assertEquals(12, frame.left)
        assertEquals(12, frame.top)
        assertEquals(0, frame.width)
        assertEquals(0, frame.height)
    }

    @Test
    fun negativeMarginIsClampedToZero() {
        val frame = SecondStreamGeometry.frame(1920, 1080, -8)

        assertEquals(0, frame.left)
        assertEquals(0, frame.top)
    }

    @Test
    fun previousTargetIsNullWithoutHistory() {
        val recall = ChannelRecall()

        assertNull(SecondStreamTargets.previous(recall, channelCount = 3))
    }

    @Test
    fun previousTargetUsesTheOtherRecalledChannel() {
        val recall = ChannelRecall()
        recall.recordLoaded(RecalledChannel(playlistId = 10, canonicalIndex = 0))
        recall.recordLoaded(RecalledChannel(playlistId = 11, canonicalIndex = 2))

        val target = SecondStreamTargets.previous(recall, channelCount = 3)

        assertEquals(RecalledChannel(playlistId = 10, canonicalIndex = 0), target)
    }

    @Test
    fun previousTargetIsNullWhenThePlaylistNoLongerContainsIt() {
        val recall = ChannelRecall()
        recall.recordLoaded(RecalledChannel(playlistId = 10, canonicalIndex = 5))
        recall.recordLoaded(RecalledChannel(playlistId = 11, canonicalIndex = 2))

        assertNull(SecondStreamTargets.previous(recall, channelCount = 3))
    }

    @Test
    fun chosenTargetMustBeInTheCurrentPlaylist() {
        assertEquals(1, SecondStreamTargets.chosen(1, channelCount = 3))
        assertNull(SecondStreamTargets.chosen(-1, channelCount = 3))
        assertNull(SecondStreamTargets.chosen(3, channelCount = 3))
        assertNull(SecondStreamTargets.chosen(0, channelCount = 0))
    }
}
