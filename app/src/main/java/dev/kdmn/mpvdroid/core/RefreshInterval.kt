package dev.kdmn.mpvdroid.core

/** How often a source's channel list is fetched again; 0 means never. */
object RefreshInterval {
    const val DEFAULT_MINUTES = 5
    val CHOICES = listOf(0, 1, 5, 15, 30, 60, 360)

    /** The choice after [minutes], wrapping round; an unknown value starts the cycle. */
    fun next(minutes: Int): Int = CHOICES[(CHOICES.indexOf(minutes) + 1) % CHOICES.size]

    /** The shortest running interval among [sources], or 0 when every one is off. */
    fun shortest(sources: List<Int>): Int = sources.filter { it > 0 }.minOrNull() ?: 0
}
