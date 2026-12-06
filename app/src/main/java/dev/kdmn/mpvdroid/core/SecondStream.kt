package dev.kdmn.mpvdroid.core

import kotlin.math.roundToInt

/** Pixel frame for the second-stream inset, relative to its player parent. */
data class SecondStreamFrame(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/**
 * Geometry for the experimental second-stream inset.
 *
 * The inset is top-left, 16:9, nominally 30% of the screen width, but its
 * height is capped at 45% of the screen height. When the cap binds, the width
 * shrinks so the picture keeps its aspect ratio instead of stretching.
 */
object SecondStreamGeometry {
    const val WIDTH_FRACTION = 0.30
    const val MAX_HEIGHT_FRACTION = 0.45
    private const val ASPECT_WIDTH = 16.0
    private const val ASPECT_HEIGHT = 9.0

    fun frame(screenWidth: Int, screenHeight: Int, margin: Int): SecondStreamFrame {
        val safeWidth = screenWidth.coerceAtLeast(0)
        val safeHeight = screenHeight.coerceAtLeast(0)
        val safeMargin = margin.coerceAtLeast(0)
        if (safeWidth == 0 || safeHeight == 0) {
            return SecondStreamFrame(safeMargin, safeMargin, 0, 0)
        }

        val maxWidth = (safeWidth * WIDTH_FRACTION).roundToInt().coerceAtLeast(1)
        val maxHeight = (safeHeight * MAX_HEIGHT_FRACTION).roundToInt().coerceAtLeast(1)

        var width = maxWidth
        var height = (width / ASPECT_WIDTH * ASPECT_HEIGHT).roundToInt().coerceAtLeast(1)
        if (height > maxHeight) {
            height = maxHeight
            width = (height / ASPECT_HEIGHT * ASPECT_WIDTH).roundToInt().coerceAtLeast(1)
        }

        return SecondStreamFrame(
            left = safeMargin,
            top = safeMargin,
            width = width,
            height = height,
        )
    }
}

/**
 * Pure target selection for the second stream.
 *
 * The original Phase 1 inset never swapped the two streams and never persisted
 * a secondary choice. Swapping is now an explicit, transaction-backed activity
 * action, but it still does not persist a secondary choice. A target here is
 * just a canonical playlist index that the caller turns into the canonical URL
 * before handing it to the secondary controller.
 */
object SecondStreamTargets {
    /** The other recently loaded channel, if the current playlist still has it. */
    fun previous(recall: ChannelRecall, channelCount: Int): RecalledChannel? =
        recall.previous()?.takeIf { it.canonicalIndex in 0 until channelCount }

    /** A channel chosen in the browser, if its canonical index is still valid. */
    fun chosen(canonicalIndex: Int, channelCount: Int): Int? =
        canonicalIndex.takeIf { it in 0 until channelCount }
}
