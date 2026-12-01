package dev.kdmn.mpvdroid.core

import kotlin.math.log2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureSettingsTest {

    private val propertyKeys = setOf(
        "video-aspect-override",
        "keepaspect",
        "panscan",
        "video-unscaled",
        "video-zoom",
    )

    @Test
    fun defaultsUseMpvDefaults() {
        val settings = PictureSettings()

        assertEquals(PictureAspect.AUTO, settings.aspect)
        assertEquals(PictureScale.FIT, settings.scale)
        assertEquals(PictureZoom.PERCENT_100, settings.zoom)
        assertEquals(PictureSettings.DEFAULT, settings)
        assertEquals(
            mapOf(
                "video-aspect-override" to "no",
                "keepaspect" to "yes",
                "panscan" to "0",
                "video-unscaled" to "no",
                "video-zoom" to "0.0",
            ),
            settings.properties(),
        )
    }

    @Test
    fun aspectOffersOnlyTheDocumentedFixedValues() {
        assertEquals(
            listOf("no", "16:9", "4:3", "21:9", "1:1"),
            PictureAspect.entries.map { it.mpvValue },
        )
        assertEquals(5, PictureAspect.entries.size)
        assertEquals("no", PictureAspect.AUTO.mpvValue)

        for (aspect in PictureAspect.entries) {
            assertTrue(aspect.id.isNotBlank())
            assertTrue(aspect.label.isNotBlank())
            assertTrue(aspect.mpvValue.isNotBlank())
        }
    }

    @Test
    fun scaleModesMapToTheFixedMpvProperties() {
        assertEquals(4, PictureScale.entries.size)

        assertEquals(
            mapOf(
                "keepaspect" to "yes",
                "panscan" to "0",
                "video-unscaled" to "no",
            ),
            PictureScale.FIT.options,
        )
        assertEquals(
            mapOf(
                "keepaspect" to "yes",
                "panscan" to "1",
                "video-unscaled" to "no",
            ),
            PictureScale.FILL.options,
        )
        assertEquals(
            mapOf(
                "keepaspect" to "no",
                "panscan" to "0",
                "video-unscaled" to "no",
            ),
            PictureScale.STRETCH.options,
        )
        assertEquals(
            mapOf(
                "keepaspect" to "yes",
                "panscan" to "0",
                "video-unscaled" to "yes",
            ),
            PictureScale.ORIGINAL.options,
        )

        val scaleKeys = setOf("keepaspect", "panscan", "video-unscaled")
        for (scale in PictureScale.entries) {
            assertTrue(scale.id.isNotBlank())
            assertTrue(scale.label.isNotBlank())
            assertEquals(scaleKeys, scale.options.keys)
        }
    }

    @Test
    fun propertiesAlwaysContainOnlyTheFiveFixedMpvKeys() {
        for (aspect in PictureAspect.entries) {
            for (scale in PictureScale.entries) {
                for (zoom in PictureZoom.entries) {
                    val properties = PictureSettings(aspect, scale, zoom).properties()

                    assertEquals(propertyKeys, properties.keys)
                    assertTrue(properties.values.none { it.isBlank() })
                    assertFalse(
                        properties.values.any { value ->
                            value.contains("://") ||
                                value.contains("file:") ||
                                value.contains('/') ||
                                value.contains('\\') ||
                                value.contains('\n')
                        },
                    )
                }
            }
        }
    }

    @Test
    fun customSelectionMapsToExactValues() {
        assertEquals(
            mapOf(
                "video-aspect-override" to "21:9",
                "keepaspect" to "yes",
                "panscan" to "0",
                "video-unscaled" to "yes",
                "video-zoom" to "1.0",
            ),
            PictureSettings(
                aspect = PictureAspect.RATIO_21_9,
                scale = PictureScale.ORIGINAL,
                zoom = PictureZoom.PERCENT_200,
            ).properties(),
        )
    }

    @Test
    fun persistedIdsRoundTripAndUnknownIdsYieldNull() {
        for (aspect in PictureAspect.entries) {
            assertEquals(aspect, PictureAspect.fromId(" ${aspect.id} "))
        }
        for (scale in PictureScale.entries) {
            assertEquals(scale, PictureScale.fromId(" ${scale.id} "))
        }
        for (zoom in PictureZoom.entries) {
            assertEquals(zoom, PictureZoom.fromId(" ${zoom.id} "))
        }

        assertNull(PictureAspect.fromId(null))
        assertNull(PictureAspect.fromId(""))
        assertNull(PictureAspect.fromId("https://example.com/private"))
        assertNull(PictureScale.fromId("unknown"))
        assertNull(PictureZoom.fromId("1000"))
    }

    @Test
    fun zoomUsesLog2OfTheDisplayMultiplier() {
        assertEquals(100, PictureZoom.PERCENT_100.percent)
        assertEquals(125, PictureZoom.PERCENT_125.percent)
        assertEquals(150, PictureZoom.PERCENT_150.percent)
        assertEquals(200, PictureZoom.PERCENT_200.percent)

        assertEquals(0.0, PictureZoom.PERCENT_100.mpvValue.toDouble(), 0.0)
        assertEquals(log2(1.25), PictureZoom.PERCENT_125.mpvValue.toDouble(), 0.0)
        assertEquals(log2(1.5), PictureZoom.PERCENT_150.mpvValue.toDouble(), 0.0)
        assertEquals(1.0, PictureZoom.PERCENT_200.mpvValue.toDouble(), 0.0)

        for (zoom in PictureZoom.entries) {
            val value = zoom.mpvValue.toDouble()
            assertTrue(value.isFinite())
            assertTrue(value in 0.0..1.0)
        }
    }

    @Test
    fun zoomConversionRejectsInvalidMultipliers() {
        assertEquals(0.0, PictureZoom.zoomForMultiplier(1.0)!!, 0.0)
        assertEquals(log2(1.25), PictureZoom.zoomForMultiplier(1.25)!!, 0.0)
        assertEquals(log2(2.0), PictureZoom.zoomForMultiplier(2.0)!!, 0.0)

        assertNull(PictureZoom.zoomForMultiplier(0.0))
        assertNull(PictureZoom.zoomForMultiplier(-1.0))
        assertNull(PictureZoom.zoomForMultiplier(Double.NaN))
        assertNull(PictureZoom.zoomForMultiplier(Double.POSITIVE_INFINITY))
        assertNull(PictureZoom.zoomForMultiplier(Double.NEGATIVE_INFINITY))
    }
}