package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.PictureAspect
import dev.kdmn.mpvdroid.core.PictureScale
import dev.kdmn.mpvdroid.core.PictureSettings
import dev.kdmn.mpvdroid.core.PictureZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureSettingsStoreTest {

    @Test
    fun emptyPreferencesLoadMpvDefaults() {
        val store = PictureSettingsStore(FakePreferences())

        assertEquals(PictureSettings.DEFAULT, store.load())
    }

    @Test
    fun validStableIdsAreDecoded() {
        val store = PictureSettingsStore(
            FakePreferences(
                mapOf(
                    "aspect" to "21_9",
                    "scale" to "original",
                    "zoom" to "200",
                ),
            ),
        )

        assertEquals(
            PictureSettings(
                aspect = PictureAspect.RATIO_21_9,
                scale = PictureScale.ORIGINAL,
                zoom = PictureZoom.PERCENT_200,
            ),
            store.load(),
        )
    }

    @Test
    fun unknownOrMalformedValuesFallBackIndependently() {
        val mixed = PictureSettingsStore(
            FakePreferences(
                mapOf(
                    "aspect" to "16_9",
                    "scale" to "not-a-scale",
                    "zoom" to "https://example.com/private",
                ),
            ),
        ).load()

        assertEquals(PictureAspect.RATIO_16_9, mixed.aspect)
        assertEquals(PictureScale.DEFAULT, mixed.scale)
        assertEquals(PictureZoom.DEFAULT, mixed.zoom)

        val blankAspect = PictureSettingsStore(
            FakePreferences(
                mapOf(
                    "aspect" to " ",
                    "scale" to "stretch",
                    "zoom" to "150",
                ),
            ),
        ).load()

        assertEquals(PictureAspect.DEFAULT, blankAspect.aspect)
        assertEquals(PictureScale.STRETCH, blankAspect.scale)
        assertEquals(PictureZoom.PERCENT_150, blankAspect.zoom)
    }

    @Test
    fun saveWritesOnlyStableIdsAndReturnsCheckedCommit() {
        val preferences = FakePreferences(mapOf("unrelated" to "keep"))
        val store = PictureSettingsStore(preferences)

        assertTrue(
            store.save(
                PictureSettings(
                    aspect = PictureAspect.RATIO_4_3,
                    scale = PictureScale.FILL,
                    zoom = PictureZoom.PERCENT_150,
                ),
            ),
        )
        assertEquals(
            mapOf(
                "unrelated" to "keep",
                "aspect" to "4_3",
                "scale" to "fill",
                "zoom" to "150",
            ),
            preferences.values,
        )

        preferences.failNextCommit = true
        assertFalse(
            store.save(
                PictureSettings(
                    aspect = PictureAspect.SQUARE,
                    scale = PictureScale.STRETCH,
                    zoom = PictureZoom.PERCENT_200,
                ),
            ),
        )
        assertEquals("4_3", preferences.values["aspect"])
        assertEquals("fill", preferences.values["scale"])
        assertEquals("150", preferences.values["zoom"])
    }

    @Test
    fun resetRemovesOnlyPictureKeysAndReturnsCheckedCommit() {
        val preferences = FakePreferences(
            mapOf(
                "aspect" to "16_9",
                "scale" to "fit",
                "zoom" to "125",
                "unrelated" to "keep",
            ),
        )
        val store = PictureSettingsStore(preferences)

        assertTrue(store.reset())
        assertEquals(mapOf("unrelated" to "keep"), preferences.values)

        preferences.failNextCommit = true
        assertFalse(store.reset())
        assertEquals(mapOf("unrelated" to "keep"), preferences.values)
    }

    @Test
    fun persistedUriTextNeverBecomesAnMpvValue() {
        val uri = "https://user:pass@example.com/live?token=abc"
        val store = PictureSettingsStore(
            FakePreferences(
                mapOf(
                    "aspect" to uri,
                    "scale" to uri,
                    "zoom" to uri,
                ),
            ),
        )

        val loaded = store.load()
        assertEquals(PictureSettings.DEFAULT, loaded)

        val properties = loaded.properties()
        assertEquals(
            setOf(
                "video-aspect-override",
                "keepaspect",
                "panscan",
                "video-unscaled",
                "video-zoom",
            ),
            properties.keys,
        )
        assertFalse(
            properties.values.any { value ->
                value.contains("://") ||
                    value.contains("example.com") ||
                    value.contains("token") ||
                    value.contains("SI_SECRET")
            },
        )
    }

    private class FakePreferences(
        initial: Map<String, String> = emptyMap(),
    ) : PictureSettingsPreferences {
        val values = LinkedHashMap<String, String>(initial)
        var failNextCommit = false

        override fun getString(key: String): String? = values[key]

        override fun edit(): PictureSettingsPreferences.Editor = FakeEditor()

        private inner class FakeEditor : PictureSettingsPreferences.Editor {
            private val pending = LinkedHashMap<String, String?>()

            override fun putString(
                key: String,
                value: String,
            ): PictureSettingsPreferences.Editor {
                pending[key] = value
                return this
            }

            override fun remove(key: String): PictureSettingsPreferences.Editor {
                pending[key] = null
                return this
            }

            override fun commit(): Boolean {
                if (failNextCommit) return false
                for ((key, value) in pending) {
                    if (value == null) {
                        values.remove(key)
                    } else {
                        values[key] = value
                    }
                }
                return true
            }
        }
    }
}