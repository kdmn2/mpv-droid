package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.PlaylistSync
import dev.kdmn.mpvdroid.core.PlaylistSync.Entry
import dev.kdmn.mpvdroid.core.PlaylistSync.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSyncTest {
    private fun entry(name: String) = Entry("http://x/$name", name)

    private fun entries(vararg names: String) = names.map(::entry)

    /** Applies the plan the way mpv would, returning the list and the kept objects. */
    private fun apply(old: List<Entry>, newer: List<Entry>, current: Int): List<Pair<Int, Entry>> {
        val list = (old + newer).mapIndexed { id, entry -> id to entry }.toMutableList()
        for (step in PlaylistSync.plan(old, newer, current)) {
            when (step) {
                is Step.Remove -> list.removeAt(step.index)
                is Step.Move -> {
                    check(step.from > step.to)
                    list.add(step.to, list.removeAt(step.from))
                }
            }
        }
        return list
    }

    private fun ids(result: List<Pair<Int, Entry>>) = result.map { it.first }

    @Test
    fun newEntryIsInsertedAndOthersKeepTheirIds() {
        val result = apply(entries("a", "b"), entries("a", "game", "b"), current = 1)
        assertEquals(entries("a", "game", "b"), result.map { it.second })
        assertEquals(listOf(0, 3, 1), ids(result))
    }

    @Test
    fun reorderAndRemoval() {
        val result = apply(entries("a", "b", "c"), entries("c", "a"), current = 0)
        assertEquals(listOf(2, 0), ids(result))
    }

    @Test
    fun playingEntryThatDisappearedStaysAtTheEnd() {
        val result = apply(entries("a", "over", "b"), entries("a", "b"), current = 1)
        assertEquals(listOf(0, 2, 1), ids(result))
    }

    @Test
    fun playingEntryWithANewAddressOrNameIsNotDuplicated() {
        val moved = listOf(Entry("http://x/new-token", "a"))
        assertEquals(listOf(0), ids(apply(entries("a"), moved, current = 0)))
        val renamed = listOf(Entry("http://x/a", "a (final)"))
        assertEquals(listOf(0), ids(apply(entries("a"), renamed, current = 0)))
    }

    @Test
    fun duplicatesAndNothingPlaying() {
        val result = apply(entries("a", "a"), entries("b", "a", "a"), current = -1)
        assertEquals(entries("b", "a", "a"), result.map { it.second })
        assertEquals(listOf(2, 0, 1), ids(result))
    }
}
