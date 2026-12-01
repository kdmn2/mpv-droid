package dev.kdmn.mpvdroid.core

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaPemTest {

    @Test
    fun emptyInputProducesEmptyBundle() {
        assertEquals("", CaPem.encode(emptyList()))
    }

    @Test
    fun emptyCertificatesAreSkipped() {
        assertEquals("", CaPem.encode(listOf(ByteArray(0), ByteArray(0))))
    }

    @Test
    fun wrapsDerInPemMarkers() {
        assertEquals(
            "-----BEGIN CERTIFICATE-----\nAQID\n-----END CERTIFICATE-----\n",
            CaPem.encode(listOf(byteArrayOf(1, 2, 3))),
        )
    }

    @Test
    fun wrapsBase64AtSixtyFourCharactersAndRoundTrips() {
        val der = ByteArray(200) { (it * 7).toByte() }
        val pem = CaPem.encode(listOf(der))
        val body = pem
            .substringAfter("-----BEGIN CERTIFICATE-----\n")
            .substringBefore("-----END CERTIFICATE-----")
            .trim()
            .lines()

        assertTrue(body.size > 1)
        assertTrue(body.all { it.length <= 64 })
        assertTrue(
            Base64.getDecoder().decode(body.joinToString("")).contentEquals(der),
        )
    }

    @Test
    fun emitsOneBlockPerCertificate() {
        val pem = CaPem.encode(
            listOf(
                byteArrayOf(1, 2, 3),
                byteArrayOf(4, 5, 6),
            ),
        )
        assertEquals(2, Regex("-----BEGIN CERTIFICATE-----").findAll(pem).count())
        assertEquals(2, Regex("-----END CERTIFICATE-----").findAll(pem).count())
        assertTrue(pem.indexOf("BAUG") > pem.indexOf("AQID"))
    }
}