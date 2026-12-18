package dev.kdmn.mpvdroid

import dev.kdmn.mpvdroid.core.ReleaseVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    @Test
    fun readsTheBuildNumber() {
        assertEquals(31, ReleaseVersion.code("v0.2.31"))
        assertNull(ReleaseVersion.code("nightly"))
        assertNull(ReleaseVersion.code("v0.2"))
    }

    @Test
    fun onlyALaterBuildIsAnUpdate() {
        assertTrue(ReleaseVersion.isNewer("v0.2.31", 30))
        assertFalse(ReleaseVersion.isNewer("v0.2.30", 30))
        assertFalse(ReleaseVersion.isNewer("v0.2.29", 30))
        assertFalse(ReleaseVersion.isNewer("latest", 30))
    }
}
