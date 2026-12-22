package dev.kdmn.mpvdroid.core

/** What the second line of a channel says, before it is put into words. */
sealed interface ProgrammeLine {
    data class Title(val text: String) : ProgrammeLine

    /** The programme is the game itself, so it says how long ago it began. */
    data class Started(val minutes: Int) : ProgrammeLine

    /** Nothing is on yet; [start] is when the next programme begins. */
    data class Upcoming(val start: Long, val minutesUntil: Int) : ProgrammeLine

    companion object {
        fun describe(label: String, nowNext: NowNext?, time: Long): ProgrammeLine? {
            val now = nowNext?.now
            if (now != null) {
                if (EpgGuide.normalize(now.title) != EpgGuide.normalize(label)) return Title(now.title)
                val minutes = ((time - now.start) / 60_000L).toInt()
                return if (minutes >= 1) Started(minutes) else Title(now.title)
            }
            val next = nowNext?.next ?: return null
            return Upcoming(next.start, ((next.start - time + 59_999L) / 60_000L).toInt())
        }
    }
}
