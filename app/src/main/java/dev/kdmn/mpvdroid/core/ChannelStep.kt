package dev.kdmn.mpvdroid.core

/** Previous/next channel in the order the channel browser shows them. */
object ChannelStep {
    /**
     * Returns the canonical index [delta] places from [current] in [order],
     * wrapping at both ends. A [current] that is not listed (hidden group)
     * enters the list from the matching end. Returns null when there is
     * nowhere else to go.
     */
    fun target(order: List<Int>, current: Int, delta: Int): Int? {
        if (order.isEmpty() || delta == 0) return null
        val position = order.indexOf(current)
        val next = if (position < 0) {
            if (delta > 0) order.first() else order.last()
        } else {
            order[Math.floorMod(position + delta, order.size)]
        }
        return next.takeIf { it != current }
    }
}
