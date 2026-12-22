package dev.kdmn.mpvdroid.core

/**
 * How a game is recorded on stream-bridge. It is first scheduled by its guide times
 * (from kickoff, or from now, until the game ends); a channel with no game times is
 * recorded from now for the bridge's default length instead.
 */
object BridgeRecording {
    const val SCHEDULE = "schedule"
    const val RECORD_NOW = "record-now"

    /** Extra time kept after the guide's end, for overtime. */
    const val POST_ROLL_SECONDS = 30 * 60

    /** The bridge cannot schedule it: not in the guide, or it has no usable times. */
    fun fallsBack(scheduleStatus: Int): Boolean = scheduleStatus == 404 || scheduleStatus == 409
}
