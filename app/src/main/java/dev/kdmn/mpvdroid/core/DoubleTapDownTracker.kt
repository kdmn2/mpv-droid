package dev.kdmn.mpvdroid.core

/**
 * Recognises two complete D-pad Down taps without delaying the first one.
 *
 * The caller feeds every Down key event while the gesture is allowed. A tap is
 * only complete on key up. Held keys (repeat count above zero), long presses
 * and cancelled gestures never count. The second tap's key down must fall
 * within [timeoutMs] of the first tap's key up, matching Android's
 * `ViewConfiguration.getDoubleTapTimeout()` semantics; the second tap then
 * fires on its own key up.
 *
 * Single Down therefore needs no timer and no delayed dispatch: the caller can
 * keep its existing immediate single-Down behaviour.
 */
class DoubleTapDownTracker(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val longPressTimeoutMs: Long = DEFAULT_LONG_PRESS_MS,
) {
    private var firstTapUpTime: Long? = null
    private var pressDownTime: Long? = null
    private var pressInvalid = false
    private var pressIsSecond = false

    /** True while a press or a pending first tap is being tracked. */
    fun isTracking(): Boolean = pressDownTime != null || firstTapUpTime != null

    /**
     * Starts a press at [timeMs]. [repeatCount] above zero means an auto-repeat
     * or long-press event, which is not a new tap and cancels the gesture.
     */
    fun beginPress(timeMs: Long, repeatCount: Int) {
        if (repeatCount > 0) {
            cancel()
            return
        }
        val pending = firstTapUpTime
        if (pending != null && timeMs - pending > timeoutMs) {
            // The first tap expired; this press starts a fresh pair.
            firstTapUpTime = null
        }
        pressDownTime = timeMs
        pressInvalid = false
        pressIsSecond = firstTapUpTime != null
    }

    /**
     * Marks the current press as held. Neither the held press nor a pending
     * first tap may later be treated as a tap.
     */
    fun markLongPress() {
        pressDownTime = null
        pressInvalid = true
        firstTapUpTime = null
        pressIsSecond = false
    }

    /**
     * Ends the current press at [timeMs]. Returns true exactly when this was a
     * complete second tap inside the double-tap window.
     */
    fun finishPress(timeMs: Long): Boolean {
        val down = pressDownTime ?: return false
        val invalid = pressInvalid
        val wasSecond = pressIsSecond
        pressDownTime = null
        pressInvalid = false
        pressIsSecond = false

        if (invalid || timeMs - down >= longPressTimeoutMs) {
            firstTapUpTime = null
            return false
        }
        if (wasSecond) {
            firstTapUpTime = null
            return true
        }
        firstTapUpTime = timeMs
        return false
    }

    /** Abandons any press and pending first tap; used for any other key. */
    fun cancel() {
        firstTapUpTime = null
        pressDownTime = null
        pressInvalid = false
        pressIsSecond = false
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 300L
        const val DEFAULT_LONG_PRESS_MS = 500L
    }
}
