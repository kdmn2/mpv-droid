package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ComponentVersionsTest {

    @Test
    fun bundledMatchesThirdPartyNotices() {
        val expected = mapOf(
            "libmpv" to "1.1.0",
            "mpv" to "0.42.0",
            "FFmpeg" to "9.0.2",
            "libplacebo" to "7.387.0",
            "libass" to "0.17.5",
            "dav1d" to "1.5.4",
            "curl" to "8.23.0",
            "mbedTLS" to "3.6.7",
            "Lua" to "5.2.4",
            "HarfBuzz" to "15.1.0",
            "FriBidi" to "1.0.18",
            "FreeType" to "2.15.0",
            "fontconfig" to "2.18.3",
            "libunibreak" to "8.0",
            "libxml2" to "2.15.4",
        )

        assertEquals(expected, ComponentVersions.bundled().associate { it.name to it.version })
    }

    @Test
    fun runtimeOverridesOnlyMpvAndFfmpeg() {
        val versions = ComponentVersions.withRuntime(
            mpv = "mpv 0.43.0",
            ffmpeg = "9.1.0",
        ).associate { it.name to it.version }

        assertEquals("mpv 0.43.0", versions["mpv"])
        assertEquals("9.1.0", versions["FFmpeg"])
        assertEquals("7.387.0", versions["libplacebo"])
        assertEquals("1.1.0", versions["libmpv"])
    }

    @Test
    fun missingRuntimeValuesKeepBundledVersions() {
        assertEquals(
            ComponentVersions.bundled(),
            ComponentVersions.withRuntime(mpv = null, ffmpeg = null),
        )
    }

    @Test
    fun unsafeRuntimeValuesKeepBundledVersions() {
        val unsafe = listOf(
            "",
            "   ",
            "https://example.invalid/mpv-version",
            "https://dummy-pass:dummy-pass@example.invalid/live",
            "user:pass@example.invalid",
            "/data/local/tmp/secret",
            "C:\\Users\\me\\secret",
            "0.42.0?token=secret",
            "0.42.0#secret",
            "0.42.0\nInjected",
            "x".repeat(65),
        )

        for (value in unsafe) {
            assertEquals(
                "value=$value",
                ComponentVersions.bundled(),
                ComponentVersions.withRuntime(mpv = value, ffmpeg = value),
            )
        }
    }

    @Test
    fun appVersionIsSanitizedAndNeverInvented() {
        assertEquals(
            ComponentVersion("mpv-droid", "0.1.0"),
            ComponentVersions.app("0.1.0"),
        )
        assertEquals(
            ComponentVersion("mpv-droid", ComponentVersions.UNAVAILABLE),
            ComponentVersions.app(null),
        )
        assertEquals(
            ComponentVersion("mpv-droid", ComponentVersions.UNAVAILABLE),
            ComponentVersions.app("https://example.invalid/version"),
        )
    }

    @Test
    fun safeVersionAcceptsPlainScalarText() {
        assertEquals("mpv 0.42.0", ComponentVersions.safeVersion(" mpv 0.42.0 "))
        assertEquals("9.0.2", ComponentVersions.safeVersion("9.0.2"))
        assertEquals("9.1.0-rc1+build(2)", ComponentVersions.safeVersion("9.1.0-rc1+build(2)"))
        assertNull(ComponentVersions.safeVersion(null))
        assertNull(ComponentVersions.safeVersion(" "))
        assertNull(ComponentVersions.safeVersion("https://example.invalid/version"))
        assertNull(ComponentVersions.safeVersion("a".repeat(65)))
    }

    @Test
    fun bundledNamesAndVersionsAreShortDisplaySafeText() {
        for (component in ComponentVersions.bundled()) {
            assertFalse(component.name.contains("://"))
            assertFalse(component.version.contains("://"))
            assertFalse(component.version.contains("@"))
            assertFalse(component.version.contains("/"))
        }
    }
}