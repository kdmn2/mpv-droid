package dev.kdmn.mpvdroid.core

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun acceptsHttpAndHttpsUrlsUnchanged() {
        assertEquals(
            UrlValidation.Valid("http://example.invalid/live.m3u8"),
            UrlValidator.validate("http://example.invalid/live.m3u8"),
        )
        assertEquals(
            UrlValidation.Valid("https://example.invalid/live.m3u8?token=dummytoken"),
            UrlValidator.validate("https://example.invalid/live.m3u8?token=dummytoken"),
        )
    }

    @Test
    fun trimsSurroundingWhitespace() {
        assertEquals(
            UrlValidation.Valid("https://example.invalid/live.m3u8"),
            UrlValidator.validate("  https://example.invalid/live.m3u8 \n"),
        )
    }

    @Test
    fun acceptsUppercaseSchemeAndIpv6Literal() {
        assertEquals(
            UrlValidation.Valid("HTTP://example.invalid/live"),
            UrlValidator.validate("HTTP://example.invalid/live"),
        )
        assertEquals(
            UrlValidation.Valid("https://[2001:db8::1]/live"),
            UrlValidator.validate("https://[2001:db8::1]/live"),
        )
    }

    @Test
    fun rejectsBlankInput() {
        assertEquals(UrlValidation.Empty, UrlValidator.validate(""))
        assertEquals(UrlValidation.Empty, UrlValidator.validate("   \n\t "))
    }

    @Test
    fun rejectsNonHttpSchemes() {
        assertEquals(
            UrlValidation.UnsupportedScheme,
            UrlValidator.validate("ftp://example.invalid/live"),
        )
        assertEquals(
            UrlValidation.UnsupportedScheme,
            UrlValidator.validate("rtsp://example.invalid/live"),
        )
        assertEquals(
            UrlValidation.UnsupportedScheme,
            UrlValidator.validate("file:///sdcard/live.m3u8"),
        )
        assertEquals(
            UrlValidation.UnsupportedScheme,
            UrlValidator.validate("example.invalid/live.m3u8"),
        )
    }

    @Test
    fun rejectsMissingHost() {
        assertEquals(UrlValidation.MissingHost, UrlValidator.validate("http://"))
        assertEquals(UrlValidation.MissingHost, UrlValidator.validate("https:///live.m3u8"))
        assertEquals(UrlValidation.MissingHost, UrlValidator.validate("http://?playlist"))
        assertEquals(UrlValidation.MissingHost, UrlValidator.validate("http://#playlist"))
        assertEquals(UrlValidation.MissingHost, UrlValidator.validate("http://:8080/live"))
        assertEquals(UrlValidation.MissingHost, UrlValidator.validate("http://dummy-pass:dummy-pass@"))
    }

    @Test
    fun acceptsUserInfoForMpv() {
        // Userinfo is allowed to reach mpv untouched; UI must never show it.
        assertEquals(
            UrlValidation.Valid("https://dummy-pass:dummy-pass@example.invalid/live.m3u8"),
            UrlValidator.validate("https://dummy-pass:dummy-pass@example.invalid/live.m3u8"),
        )
    }
}