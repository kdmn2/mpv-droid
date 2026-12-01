package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PlaybackDiagnosticsTest {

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
    fun fullSnapshotFormatsEveryWhitelistedField() {
        val source = FakeSource(
            strings = mapOf(
                "current-tracks/video/codec" to "h264 (High)",
                "video-params/pixelformat" to "yuv420p10le",
                "hwdec-current" to "mediacodec-copy",
                "current-tracks/audio/codec" to "aac (LC)",
            ),
            doubles = mapOf(
                "container-fps" to 23.976,
                "estimated-vf-fps" to 59.94,
                "avsync" to 0.012,
                "total-avsync-change" to -0.417,
                "decoder-frame-drop-count" to 3.0,
                "frame-drop-count" to 0.0,
                "mistimed-frame-count" to 7.0,
                "demuxer-cache-duration" to 1.5,
                "cache-speed" to 2_500_000.0,
                "video-bitrate" to 5_000_000.0,
                "audio-bitrate" to 128_000.0,
            ),
            longs = mapOf(
                "width" to 1920L,
                "height" to 1080L,
                "audio-params/samplerate" to 48_000L,
                "audio-params/channel-count" to 2L,
            ),
        )

        val diagnostics = PlaybackDiagnosticsReader.read(source)

        assertEquals(
            listOf(
                DiagnosticItem("Video codec", "h264 (High)"),
                DiagnosticItem("Resolution", "1920x1080"),
                DiagnosticItem("Pixel format", "yuv420p10le"),
                DiagnosticItem("Container FPS", "23.976 fps"),
                DiagnosticItem("Estimated FPS", "59.94 fps"),
                DiagnosticItem("Hardware decode", "mediacodec-copy"),
                DiagnosticItem("Audio codec", "aac (LC)"),
                DiagnosticItem("Sample rate", "48000 Hz"),
                DiagnosticItem("Channels", "2 ch"),
            ),
            diagnostics.stream,
        )
        assertEquals(
            listOf(
                DiagnosticItem("A/V sync", "+12 ms"),
                DiagnosticItem("Total A/V sync change", "-417 ms"),
                DiagnosticItem("Decoder frame drops", "3"),
                DiagnosticItem("Frame drops", "0"),
                DiagnosticItem("Mistimed frames", "7"),
                DiagnosticItem("Cache duration", "1.5 s"),
                DiagnosticItem("Cache speed", "2.4 MiB/s"),
                DiagnosticItem("Video bitrate", "5 Mbit/s"),
                DiagnosticItem("Audio bitrate", "128 kbit/s"),
            ),
            diagnostics.statistics,
        )
    }

    @Test
    fun missingPropertiesProduceEmptySections() {
        val diagnostics = PlaybackDiagnosticsReader.read(FakeSource())

        assertEquals(emptyList<DiagnosticItem>(), diagnostics.stream)
        assertEquals(emptyList<DiagnosticItem>(), diagnostics.statistics)
    }

    @Test
    fun onlyWhitelistedPropertiesAreRequested() {
        val source = FakeSource()
        PlaybackDiagnosticsReader.read(source)

        assertEquals(
            setOf(
                "current-tracks/video/codec",
                "width",
                "height",
                "video-params/pixelformat",
                "container-fps",
                "estimated-vf-fps",
                "hwdec-current",
                "current-tracks/audio/codec",
                "audio-params/samplerate",
                "audio-params/channel-count",
                "avsync",
                "total-avsync-change",
                "decoder-frame-drop-count",
                "frame-drop-count",
                "mistimed-frame-count",
                "demuxer-cache-duration",
                "cache-speed",
                "video-bitrate",
                "audio-bitrate",
            ),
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
    fun nonFiniteAndOutOfRangeNumbersAreOmitted() {
        val source = FakeSource(
            doubles = mapOf(
                "container-fps" to Double.NaN,
                "estimated-vf-fps" to Double.POSITIVE_INFINITY,
                "avsync" to Double.NEGATIVE_INFINITY,
                "total-avsync-change" to 3_601.0,
                "decoder-frame-drop-count" to Double.NaN,
                "frame-drop-count" to -1.0,
                "mistimed-frame-count" to 2_147_483_648.5,
                "demuxer-cache-duration" to -1.0,
                "cache-speed" to -1.0,
                "video-bitrate" to 0.0,
                "audio-bitrate" to Double.POSITIVE_INFINITY,
            ),
            longs = mapOf(
                "width" to 0L,
                "height" to 20_000L,
                "audio-params/samplerate" to 0L,
                "audio-params/channel-count" to 65L,
            ),
        )

        val diagnostics = PlaybackDiagnosticsReader.read(source)

        assertEquals(emptyList<DiagnosticItem>(), diagnostics.stream)
        assertEquals(emptyList<DiagnosticItem>(), diagnostics.statistics)
    }

    @Test
    fun countersStayExactAboveIntRangeAndRejectFractions() {
        val source = FakeSource(
            doubles = mapOf(
                "decoder-frame-drop-count" to 2_147_483_648.0,
                "frame-drop-count" to 1.5,
                "mistimed-frame-count" to 1_000_000_000_001.0,
            ),
        )

        val diagnostics = PlaybackDiagnosticsReader.read(source)

        assertEquals(
            listOf(DiagnosticItem("Decoder frame drops", "2147483648")),
            diagnostics.statistics,
        )
    }

    @Test
    fun maliciousStringsAreRejectedInsteadOfEchoed() {
        val source = FakeSource(
            strings = mapOf(
                "current-tracks/video/codec" to
                    "https://user:SI_SECRET_DBPASSWORD_J0AYRQ7K@example.com/live?token=abc",
                "video-params/pixelformat" to "yuv420p\nInjected",
                "hwdec-current" to "../../etc/passwd",
                "current-tracks/audio/codec" to "C:\\Users\\me\\secret.mkv",
            ),
        )

        val diagnostics = PlaybackDiagnosticsReader.read(source)

        assertEquals(emptyList<DiagnosticItem>(), diagnostics.stream)
    }

    @Test
    fun overlongCodecTextIsRejected() {
        val source = FakeSource(
            strings = mapOf(
                "current-tracks/video/codec" to "a".repeat(41),
                "current-tracks/audio/codec" to "a".repeat(40),
            ),
        )

        val diagnostics = PlaybackDiagnosticsReader.read(source)

        assertEquals(
            listOf(DiagnosticItem("Audio codec", "a".repeat(40))),
            diagnostics.stream,
        )
    }

    @Test
    fun safeCodecAndDriverTokensAreKept() {
        val source = FakeSource(
            strings = mapOf(
                "current-tracks/video/codec" to " hevc (Main 10) ",
                "video-params/pixelformat" to "yuv420p10le",
                "hwdec-current" to "mediacodec-copy",
                "current-tracks/audio/codec" to "pcm_s16le",
            ),
        )

        val diagnostics = PlaybackDiagnosticsReader.read(source)

        assertEquals(
            listOf(
                DiagnosticItem("Video codec", "hevc (Main 10)"),
                DiagnosticItem("Pixel format", "yuv420p10le"),
                DiagnosticItem("Hardware decode", "mediacodec-copy"),
                DiagnosticItem("Audio codec", "pcm_s16le"),
            ),
            diagnostics.stream,
        )
    }

    @Test
    fun fpsRequiresPositiveFiniteBoundedValues() {
        val invalid = FakeSource(
            doubles = mapOf(
                "container-fps" to 0.0,
                "estimated-vf-fps" to -30.0,
            ),
        )
        assertEquals(
            emptyList<DiagnosticItem>(),
            PlaybackDiagnosticsReader.read(invalid).stream,
        )

        val tooFast = FakeSource(
            doubles = mapOf(
                "container-fps" to 1_000.0001,
                "estimated-vf-fps" to 1_000.0,
            ),
        )
        assertEquals(
            listOf(DiagnosticItem("Estimated FPS", "1000 fps")),
            PlaybackDiagnosticsReader.read(tooFast).stream,
        )
    }

    @Test
    fun bitratesAndByteRatesUseFixedUnits() {
        val source = FakeSource(
            doubles = mapOf(
                "video-bitrate" to 999.0,
                "audio-bitrate" to 128_000.0,
                "demuxer-cache-duration" to 0.0,
                "cache-speed" to 1_536.0,
            ),
        )

        assertEquals(
            listOf(
                DiagnosticItem("Cache duration", "0 s"),
                DiagnosticItem("Cache speed", "1.5 KiB/s"),
                DiagnosticItem("Video bitrate", "999 bit/s"),
                DiagnosticItem("Audio bitrate", "128 kbit/s"),
            ),
            PlaybackDiagnosticsReader.read(source).statistics,
        )
    }

    @Test
    fun cacheSpeedSupportsMebibytesAndPlainBytes() {
        val mebibytes = FakeSource(
            doubles = mapOf("cache-speed" to 3_000_000.0),
        )
        assertEquals(
            listOf(DiagnosticItem("Cache speed", "2.9 MiB/s")),
            PlaybackDiagnosticsReader.read(mebibytes).statistics,
        )

        val plainBytes = FakeSource(
            doubles = mapOf("cache-speed" to 512.0),
        )
        assertEquals(
            listOf(DiagnosticItem("Cache speed", "512 B/s")),
            PlaybackDiagnosticsReader.read(plainBytes).statistics,
        )
    }

    @Test
    fun syncValuesUseSignedMilliseconds() {
        val zero = FakeSource(doubles = mapOf("avsync" to 0.0))
        assertEquals(
            listOf(DiagnosticItem("A/V sync", "0 ms")),
            PlaybackDiagnosticsReader.read(zero).statistics,
        )

        val precise = FakeSource(
            doubles = mapOf(
                "avsync" to 0.0125,
                "total-avsync-change" to -0.4,
            ),
        )
        assertEquals(
            listOf(
                DiagnosticItem("A/V sync", "+12.5 ms"),
                DiagnosticItem("Total A/V sync change", "-400 ms"),
            ),
            PlaybackDiagnosticsReader.read(precise).statistics,
        )
    }

    @Test
    fun resolutionRequiresBothSaneDimensions() {
        val halfMissing = FakeSource(longs = mapOf("width" to 1920L))
        assertEquals(
            emptyList<DiagnosticItem>(),
            PlaybackDiagnosticsReader.read(halfMissing).stream,
        )

        val invalid = FakeSource(
            longs = mapOf("width" to 16_385L, "height" to 1080L),
        )
        assertEquals(
            emptyList<DiagnosticItem>(),
            PlaybackDiagnosticsReader.read(invalid).stream,
        )
    }
}