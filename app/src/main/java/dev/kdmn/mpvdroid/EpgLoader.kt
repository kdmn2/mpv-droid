package dev.kdmn.mpvdroid

import android.os.Handler
import android.os.Looper
import dev.kdmn.mpvdroid.core.EpgGuide
import dev.kdmn.mpvdroid.core.GroupMetadataEntry
import dev.kdmn.mpvdroid.core.XmltvParser
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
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
class EpgLoader(private val cacheDirectory: File) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "epg-loader").apply {
            isDaemon = true
            // The lowest priority is starved while video decodes.
            priority = Thread.NORM_PRIORITY - 1
        }
    }
    private val generation = AtomicInteger(0)

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    /**
     * Delivers the saved copy of this guide at once, then downloads a new one
     * when that copy is missing or old. A failed download is tried again. A newer
     * request or [cancel] silences the callbacks of an older one.
     */
    fun load(url: String, entries: List<GroupMetadataEntry>, callback: (EpgGuide) -> Unit) {
        cancel()
        val request = generation.get()
        if (executor.isShutdown) return
        executor.execute {
            if (generation.get() != request) return@execute
            val cache = cacheFile(url, entries)
            val saved = runCatching {
                DataInputStream(cache.inputStream().buffered()).use(EpgGuide::read)
            }.getOrNull()
            if (saved != null) deliver(request, saved, callback)
            val age = System.currentTimeMillis() - cache.lastModified()
            if (saved == null || url.startsWith("/") || age > FRESH_MS) {
                download(request, url, entries, cache, callback, 0)
            }
        }
    }

    private fun download(
        request: Int,
        url: String,
        entries: List<GroupMetadataEntry>,
        cache: File,
        callback: (EpgGuide) -> Unit,
        attempt: Int,
    ) {
        if (generation.get() != request) return
        val guide = try {
            fetch(url, entries)
        } catch (_: Throwable) {
            null
        }
        if (guide != null && !guide.isEmpty) {
            deliver(request, guide, callback)
            save(cache, guide)
        } else if (attempt < RETRY_DELAYS_MS.size && generation.get() == request) {
            mainHandler.postDelayed({
                if (generation.get() == request && !executor.isShutdown) {
                    executor.execute {
                        download(request, url, entries, cache, callback, attempt + 1)
                    }
                }
            }, RETRY_DELAYS_MS[attempt])
        }
    }

    private fun deliver(request: Int, guide: EpgGuide, callback: (EpgGuide) -> Unit) {
        mainHandler.post { if (generation.get() == request) callback(guide) }
    }

    private fun save(cache: File, guide: EpgGuide) {
        runCatching {
            cacheDirectory.mkdirs()
            val part = File(cacheDirectory, cache.name + ".part")
            DataOutputStream(part.outputStream().buffered()).use(guide::write)
            part.renameTo(cache)
            // Guides of sources no longer used would otherwise pile up.
            cacheDirectory.listFiles().orEmpty()
                .sortedByDescending { it.lastModified() }
                .drop(MAX_CACHED)
                .forEach { it.delete() }
        }
    }

    private fun cacheFile(url: String, entries: List<GroupMetadataEntry>): File {
        val channels = entries.map { listOf(it.tvgId, it.tvgName, it.title) }.hashCode()
        return File(cacheDirectory, "${url.hashCode()}_$channels.bin")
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
        const val MAX_CACHED = 8
        const val FRESH_MS = 3 * 60 * 60 * 1000L
        val RETRY_DELAYS_MS = longArrayOf(10_000L, 30_000L, 120_000L)
        const val PAST_MS = 3 * 60 * 60 * 1000L
        const val AHEAD_MS = 36 * 60 * 60 * 1000L
    }
}
