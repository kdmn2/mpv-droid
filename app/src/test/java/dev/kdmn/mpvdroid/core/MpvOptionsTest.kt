package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvOptionsTest {
    @Test
    fun parsesMpvConfSyntax() {
        val parsed = MpvConf.parse(
            """
            # comment
            deband=yes
            --scale = spline36
            no-interpolation
            fullscreen
            user-agent="My Player"
            deband=no
            """.trimIndent(),
        )

        assertEquals(
            mapOf(
                "scale" to "spline36",
                "interpolation" to "no",
                "fullscreen" to "yes",
                "user-agent" to "My Player",
                "deband" to "no",
            ),
            parsed.options,
        )
        assertTrue(parsed.rejected.isEmpty())
    }

    @Test
    fun rejectsOptionsTheAppOwns() {
        val parsed = MpvConf.parse(
            "vo=null\ntls-verify=no\nlog-file=/sdcard/x\nscript-opts-append=a=b\ninput-conf=x\nBad Name=1",
        )

        assertTrue(parsed.options.isEmpty())
        assertEquals(6, parsed.rejected.size)
    }

    @Test
    fun catalogOffersOnlyAllowedUniqueOptions() {
        val names = MpvOptionCatalog.all.map { it.name }

        assertEquals(names.size, names.toSet().size)
        assertTrue(names.all(MpvConf::isAllowed))
    }
}
