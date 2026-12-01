package dev.kdmn.mpvdroid.core

import java.util.Base64

/**
 * Formats DER-encoded X.509 certificates as the PEM bundle accepted by mpv's
 * `tls-ca-file` option. Kept free of Android APIs so it can be unit tested.
 */
object CaPem {
    private const val LINE_LENGTH = 64
    private const val BEGIN = "-----BEGIN CERTIFICATE-----"
    private const val END = "-----END CERTIFICATE-----"

    fun encode(certificates: List<ByteArray>): String {
        val builder = StringBuilder()
        for (der in certificates) {
            if (der.isEmpty()) continue
            builder.append(BEGIN).append('\n')
            val encoded = Base64.getEncoder().encodeToString(der)
            var offset = 0
            while (offset < encoded.length) {
                val end = minOf(offset + LINE_LENGTH, encoded.length)
                builder.append(encoded, offset, end).append('\n')
                offset = end
            }
            builder.append(END).append('\n')
        }
        return builder.toString()
    }
}