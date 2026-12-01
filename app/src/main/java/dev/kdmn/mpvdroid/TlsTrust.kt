package dev.kdmn.mpvdroid

import android.content.Context
import dev.kdmn.mpvdroid.core.CaPem
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Exports the platform trust store to an app-private PEM file so libmpv/FFmpeg
 * can verify HTTPS stream certificates against the same authorities Android
 * trusts. No CA bundle is vendored into the APK, so OS trust-store updates are
 * picked up on the next process start.
 *
 * Policy: the app adds no roots of its own. Whether user-installed CAs are
 * included is whatever the platform's default trust store exposes to the app;
 * certificate verification is never disabled.
 */
object TlsTrust {
    private const val CA_FILE_NAME = "mpv-system-ca.pem"

    /**
     * Returns the exported bundle, or null when the platform store cannot be
     * read. Callers must keep certificate verification enabled even then.
     */
    fun prepareCaFile(context: Context): File? {
        val target = File(context.filesDir, CA_FILE_NAME)
        val temporary = File(context.filesDir, "$CA_FILE_NAME.tmp")

        return try {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            val certificates = factory.trustManagers
                .filterIsInstance<X509TrustManager>()
                .flatMap { it.acceptedIssuers.asList() }
                .filterIsInstance<X509Certificate>()
                .map { it.encoded }

            val pem = CaPem.encode(certificates)
            if (pem.isEmpty()) return null

            temporary.writeText(pem)
            if (temporary.renameTo(target)) {
                target
            } else {
                temporary.delete()
                target.takeIf { it.isFile && it.length() > 0L }
            }
        } catch (_: Throwable) {
            temporary.delete()
            null
        }
    }
}