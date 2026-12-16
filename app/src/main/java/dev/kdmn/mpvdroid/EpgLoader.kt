package dev.kdmn.mpvdroid

import android.os.Handler
import android.os.Looper
import dev.kdmn.mpvdroid.core.EpgGuide
import dev.kdmn.mpvdroid.core.GroupMetadataEntry
import dev.kdmn.mpvdroid.core.XmltvParser
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream

/**
 * Downloads and parses an XMLTV guide (plain or gzip) off the main thread.
 * Failure delivers null; playback is never affected. URLs are never logged.
 */
class EpgLoader {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "epg-loader").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private val generation = AtomicInteger(0)

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    /** A newer request or [cancel] silences the callback of an older one. */
    fun load(url: String, entries: List<GroupMetadataEntry>, callback: (EpgGuide?) -> Unit) {
        cancel()
        val request = generation.get()
        if (executor.isShutdown) return
        executor.execute {
            if (generation.get() != request) return@execute
            val guide = try {
                fetch(url, entries)
            } catch (_: Throwable) {
                null
            }
            mainHandler.post { if (generation.get() == request) callback(guide) }
        }
    }

    fun cancel() {
        generation.incrementAndGet()
        val connection = activeConnection
        activeConnection = null
        runCatching { connection?.disconnect() }
    }

    fun close() {
        cancel()
        executor.shutdownNow()
    }

    private fun fetch(url: String, entries: List<GroupMetadataEntry>): EpgGuide? {
        // An uploaded guide is already on this device.
        if (url.startsWith("/")) return parse(File(url).inputStream(), entries)
        var current = URI(url.trim())
        repeat(MAX_REDIRECTS + 1) {
            val scheme = current.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            val connection = current.toURL().openConnection() as HttpURLConnection
            activeConnection = connection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 30_000
                val code = connection.responseCode
                if (code in 300..399) {
                    current = current.resolve(connection.getHeaderField("Location") ?: return null)
                } else {
                    if (code !in 200..299) return null
                    return parse(connection.inputStream, entries)
                }
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    private fun parse(raw: InputStream, entries: List<GroupMetadataEntry>): EpgGuide {
        val now = System.currentTimeMillis()
        return decompressed(raw).use { XmltvParser.parse(it, entries, now - PAST_MS, now + AHEAD_MS) }
    }

    private fun decompressed(raw: InputStream): InputStream {
        val buffered = BufferedInputStream(raw)
        buffered.mark(2)
        val gzip = buffered.read() == 0x1f && buffered.read() == 0x8b
        buffered.reset()
        return if (gzip) GZIPInputStream(buffered) else buffered
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val PAST_MS = 3 * 60 * 60 * 1000L
        const val AHEAD_MS = 36 * 60 * 60 * 1000L
    }
}
