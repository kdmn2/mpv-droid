package dev.kdmn.mpvdroid.core

/**
 * Works out how to turn the loaded playlist into a newer one without reloading
 * it. The newer entries are first appended after the old ones; the returned
 * steps then keep every unchanged entry (and with it mpv's entry id), put the
 * list in the new order and drop what is gone. The playing entry is never
 * removed, so playback carries on.
 */
object PlaylistSync {
    data class Entry(val url: String, val title: String)

    /** Indices and meaning follow mpv's `playlist-remove` and `playlist-move`. */
    sealed interface Step {
        data class Remove(val index: Int) : Step

        /** Only ever moves an entry towards the start, so it lands on [to]. */
        data class Move(val from: Int, val to: Int) : Step
    }

    private class Item(val entry: Entry)

    fun plan(old: List<Entry>, newer: List<Entry>, current: Int): List<Step> {
        val kept = old.map(::Item)
        val added = newer.map(::Item)
        val playing = kept.getOrNull(current)
        val matches = arrayOfNulls<Item>(newer.size)
        val used = HashSet<Item>()

        // The playing entry is matched first, and more loosely: a renamed event
        // or a fresh address must not leave it in the list twice.
        if (playing != null) {
            val entry = playing.entry
            val at = newer.indexOf(entry).takeIf { it >= 0 }
                ?: newer.indexOfFirst { it.url == entry.url }.takeIf { it >= 0 }
                ?: newer.indexOfFirst { it.title == entry.title }.takeIf { it >= 0 }
            // A new address has to replace the old one once it is not playing.
            if (at != null) {
                matches[at] = playing
                used.add(playing)
            }
        }
        val unused = HashMap<Entry, ArrayDeque<Item>>()
        for (item in kept) {
            if (item !in used) unused.getOrPut(item.entry) { ArrayDeque() }.add(item)
        }
        newer.forEachIndexed { index, entry ->
            if (matches[index] == null) matches[index] = unused[entry]?.removeFirstOrNull()
        }

        val list = ArrayList<Item>(kept.size + added.size).apply { addAll(kept); addAll(added) }
        val steps = ArrayList<Step>()
        for (index in newer.indices) {
            val wanted = matches[index] ?: added[index]
            val from = list.indexOf(wanted)
            if (from != index) {
                steps.add(Step.Move(from, index))
                list.add(index, list.removeAt(from))
            }
            if (wanted !== added[index]) {
                val spare = list.indexOf(added[index])
                steps.add(Step.Remove(spare))
                list.removeAt(spare)
            }
        }
        for (index in list.lastIndex downTo newer.size) {
            if (list[index] !== playing) steps.add(Step.Remove(index))
        }
        return steps
    }
}
