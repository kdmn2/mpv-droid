package dev.kdmn.mpvdroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BehaviorSettingsStoreTest {

    @Test
    fun emptyPreferencesDefaultToEnabled() {
        val store = BehaviorSettingsStore(FakePreferences())

        assertTrue(store.doubleDownSwapsStreams())
    }

    @Test
    fun savingFalsePersistsTheValueAndReturnsTheCheckedCommit() {
        val preferences = FakePreferences()
        val store = BehaviorSettingsStore(preferences)

        assertTrue(store.setDoubleDownSwapsStreams(false))
        assertFalse(store.doubleDownSwapsStreams())
        assertEquals(
            mapOf("double_down_swap_streams" to false),
            preferences.values,
        )
    }

    @Test
    fun savingTrueOverwritesAPreviousFalseAndReturnsTheCheckedCommit() {
        val preferences = FakePreferences(
            mapOf("double_down_swap_streams" to false),
        )
        val store = BehaviorSettingsStore(preferences)

        assertTrue(store.setDoubleDownSwapsStreams(true))
        assertTrue(store.doubleDownSwapsStreams())
        assertEquals(
            mapOf("double_down_swap_streams" to true),
            preferences.values,
        )
    }

    @Test
    fun commitFailureReturnsFalseAndLeavesTheOldValueInPlace() {
        val preferences = FakePreferences(
            mapOf("double_down_swap_streams" to true),
        )
        val store = BehaviorSettingsStore(preferences)
        preferences.failNextCommit = true

        assertFalse(store.setDoubleDownSwapsStreams(false))
        assertTrue(store.doubleDownSwapsStreams())
        assertEquals(
            mapOf("double_down_swap_streams" to true),
            preferences.values,
        )
    }

    @Test
    fun writingTheFlagLeavesUnrelatedPreferencesUntouched() {
        val preferences = FakePreferences(
            mapOf("unrelated_flag" to true),
        )
        val store = BehaviorSettingsStore(preferences)

        assertTrue(store.setDoubleDownSwapsStreams(false))
        store.setDoubleDownSwapsStreams(true)

        assertEquals(
            mapOf(
                "unrelated_flag" to true,
                "double_down_swap_streams" to true,
            ),
            preferences.values,
        )
    }

    private class FakePreferences(
        initial: Map<String, Boolean> = emptyMap(),
    ) : BehaviorSettingsPreferences {
        val values = LinkedHashMap<String, Boolean>(initial)
        var failNextCommit = false

        override fun getBoolean(key: String, default: Boolean): Boolean =
            values[key] ?: default

        override fun edit(): BehaviorSettingsPreferences.Editor = FakeEditor()

        private inner class FakeEditor : BehaviorSettingsPreferences.Editor {
            private val pending = LinkedHashMap<String, Boolean>()

            override fun putBoolean(
                key: String,
                value: Boolean,
            ): BehaviorSettingsPreferences.Editor {
                pending[key] = value
                return this
            }

            override fun commit(): Boolean {
                if (failNextCommit) return false
                values.putAll(pending)
                return true
            }
        }
    }
}
