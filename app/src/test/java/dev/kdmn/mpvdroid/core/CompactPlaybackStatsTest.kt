package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CompactPlaybackStatsTest {

    private class FakeSource(
        private val strings: Map<String, String> = emptyMap(),
        private val doubles: Map<String, Double> = emptyMap(),
        private val longs: Map<String, Long> = emptyMap(),
    ) : DiagnosticPropertySource {
        val requested = LinkedHashSet<String>()

        override fun string(name: String): String? {
            requested.add(name)
            return strings[name]
        }

        override fun double(name: String): Double? {
            requested.add(name)
            return doubles[name]
        }

        override fun long(name: String): Long? {
            requested.add(name)
            return longs[name]
        }
    }

    @Test
    fun fullStatsAreFormattedWithUnits() {
        val source = FakeSource(
            doubles = mapOf(
                "video-bitrate" to 5_000_000.0,
                "audio-bitrate" to 128_000.0,
                "cache-speed" to 2_500_000.0,
            ),
            longs = mapOf(
                "width" to 1920L,
                "height" to 1080L,
            ),
        )

        assertEquals(
            CompactPlaybackStats(
                resolution = "1920x1080",
                videoBitrate = "5 Mbit/s",
                audioBitrate = "128 kbit/s",
                transferSpeed = "2.4 MiB/s",
            ),
            CompactPlaybackStatsReader.read(source),
        )
    }

    @Test
    fun onlyFiveCheapPropertiesAreRequested() {
        val source = FakeSource()
        CompactPlaybackStatsReader.read(source)

        assertEquals(
            setOf("width", "height", "video-bitrate", "audio-bitrate", "cache-speed"),
            source.requested,
        )
        for (name in source.requested) {
            assertFalse(name.contains("filename", ignoreCase = true))
            assertFalse(name.contains("media-title", ignoreCase = true))
            assertFalse(name.contains("metadata", ignoreCase = true))
            assertFalse(name.contains("path", ignoreCase = true))
            assertFalse(name.contains("url", ignoreCase = true))
            assertFalse(name.contains("header", ignoreCase = true))
            assertFalse(name.contains("log", ignoreCase = true))
        }
    }

    @Test
    fun missingValuesAreUnavailableNotZero() {
        assertEquals(
            CompactPlaybackStats.unavailable(),
            CompactPlaybackStatsReader.read(FakeSource()),
        )
        assertEquals("\u2014", CompactPlaybackStats.UNAVAILABLE)
    }

    @Test
    fun zeroNegativeAndNonFiniteValuesAreUnavailable() {
        val source = FakeSource(
            doubles = mapOf(
                "video-bitrate" to 0.0,
                "audio-bitrate" to -1.0,
                "cache-speed" to Double.NaN,
            ),
            longs = mapOf(
                "width" to 0L,
                "height" to 1080L,
            ),
        )

        assertEquals(
            CompactPlaybackStats.unavailable(),
            CompactPlaybackStatsReader.read(source),
        )
    }

    @Test
    fun infiniteAndOutOfRangeValuesAreUnavailable() {
        val source = FakeSource(
            doubles = mapOf(
                "video-bitrate" to Double.POSITIVE_INFINITY,
                "audio-bitrate" to 100_000_000_001.0,
                "cache-speed" to 1_000_000_000_001.0,
            ),
            longs = mapOf(
                "width" to 16_385L,
                "height" to 1080L,
            ),
        )

        assertEquals(
            CompactPlaybackStats.unavailable(),
            CompactPlaybackStatsReader.read(source),
        )
    }

    @Test
    fun largeDoubleValuesDoNotOverflow() {
        val source = FakeSource(
            doubles = mapOf(
                "video-bitrate" to 3_000_000_000.0,
                "audio-bitrate" to 2_147_483_648.0,
                "cache-speed" to 3_221_225_472.0,
            ),
            longs = mapOf(
                "width" to 3840L,
                "height" to 2160L,
            ),
        )

        assertEquals(
            CompactPlaybackStats(
                resolution = "3840x2160",
                videoBitrate = "3000 Mbit/s",
                audioBitrate = "2147.5 Mbit/s",
                transferSpeed = "3072 MiB/s",
            ),
            CompactPlaybackStatsReader.read(source),
        )
    }
}