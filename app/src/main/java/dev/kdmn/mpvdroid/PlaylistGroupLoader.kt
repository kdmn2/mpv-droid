package dev.kdmn.mpvdroid

import android.os.Handler
import android.os.Looper
import dev.kdmn.mpvdroid.core.PlaylistGroupMetadata
import dev.kdmn.mpvdroid.core.PlaylistGroupParser
import dev.kdmn.mpvdroid.core.PlaylistGroupText
import dev.kdmn.mpvdroid.core.UrlValidation
import dev.kdmn.mpvdroid.core.UrlValidator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Downloads playlist metadata off the main thread on a dedicated executor.
 *
 * The initial URL must be http(s) and is the user's existing source URL; no
 * preferences, authorization headers or channel list data are read here. Only
 * the response body is used to extract group metadata. TLS verification is left
 * entirely to the platform: no custom trust manager or hostname verifier is
 * installed. Redirects are followed manually but only to http(s) locations.
 *
 * Failures always deliver null. The caller keeps its existing mpv playlist and
 * shows entries as "Ungrouped"; playback is never affected by this loader.
 * Raw URLs, redirect targets and exception text are never logged.
 */
class PlaylistGroupLoader {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "playlist-group-loader").apply { isDaemon = true }
    }
    private val generation = AtomicInteger(0)

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    @Volatile
    private var closed = false

    /**
     * Starts a load. A previous request is cancelled. [callback] is always
     * invoked on the main thread with metadata or null.
     */
    fun load(url: String, callback: (PlaylistGroupMetadata?) -> Unit) {
        val requestGeneration = generation.incrementAndGet()
        disconnectActiveConnection()

        if (closed) return

        // An uploaded playlist is already on this device.
        val local = url.takeIf { it.startsWith("/") }
        val source = local ?: validateSource(url)
        if (source == null) {
            postResult(requestGeneration, callback, null)
            return
        }

        try {
            executor.execute {
                val result = try {
                    if (local != null) {
                        read(local, requestGeneration)
                    } else {
                        fetch(source, requestGeneration)
                    }
                } catch (_: Throwable) {
                    null
                } finally {
                    activeConnection = null
                }
                postResult(requestGeneration, callback, result)
            }
        } catch (_: RejectedExecutionException) {
            postResult(requestGeneration, callback, null)
        }
    }

    /** Cancels the active request; its callback will not fire. */
    fun cancel() {
        generation.incrementAndGet()
        disconnectActiveConnection()
    }

    /** Cancels and stops the dedicated executor. Call from the owner's teardown. */
    fun close() {
        closed = true
        generation.incrementAndGet()
        disconnectActiveConnection()
        executor.shutdownNow()
    }

    private fun postResult(
        requestGeneration: Int,
        callback: (PlaylistGroupMetadata?) -> Unit,
        result: PlaylistGroupMetadata?,
    ) {
        mainHandler.post {
            if (!closed && generation.get() == requestGeneration) {
                runCatching { callback(result) }
            }
        }
    }

    private fun disconnectActiveConnection() {
        val connection = activeConnection
        activeConnection = null
        runCatching { connection?.disconnect() }
    }

    private fun read(path: String, requestGeneration: Int): PlaylistGroupMetadata? {
        val bytes = File(path).inputStream().use { readBounded(it, requestGeneration) } ?: return null
        return PlaylistGroupParser.parse(PlaylistGroupText.decode(bytes), path)
    }

    private fun fetch(initialUrl: String, requestGeneration: Int): PlaylistGroupMetadata? {
        var currentUrl = initialUrl
        var redirects = 0

        while (true) {
            if (isCancelled(requestGeneration)) return null

            val currentUri = runCatching { URI(currentUrl) }.getOrNull() ?: return null
            if (!isHttp(currentUri)) return null

            val connection = runCatching {
                currentUri.toURL().openConnection() as? HttpURLConnection
            }.getOrNull() ?: return null

            activeConnection = connection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.requestMethod = "GET"
                connection.useCaches = false

                val responseCode = connection.responseCode
                if (responseCode in REDIRECT_CODES) {
                    val location = connection.getHeaderField("Location")
                    if (location.isNullOrBlank() || redirects >= MAX_REDIRECTS) return null

                    val next = runCatching { currentUri.resolve(location) }.getOrNull()
                        ?: return null
                    if (!isHttp(next)) return null

                    currentUrl = next.toString()
                    redirects++
                    continue
                }

                if (responseCode !in 200..299) return null

                val declaredLength = connection.contentLengthLong
                if (declaredLength > MAX_BYTES) return null

                val bytes = connection.inputStream.use { stream ->
                    readBounded(stream, requestGeneration)
                } ?: return null
                if (isCancelled(requestGeneration)) return null

                val text = PlaylistGroupText.decode(bytes)
                return PlaylistGroupParser.parse(text, currentUrl)
            } catch (_: Throwable) {
                return null
            } finally {
                if (activeConnection === connection) activeConnection = null
                runCatching { connection.disconnect() }
            }
        }
    }

    private fun readBounded(stream: InputStream, requestGeneration: Int): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(READ_BUFFER_SIZE)
        var total = 0

        while (true) {
            if (isCancelled(requestGeneration)) return null
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_BYTES) return null
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun isCancelled(requestGeneration: Int): Boolean =
        closed || generation.get() != requestGeneration

    private fun validateSource(raw: String): String? {
        val validated = when (val result = UrlValidator.validate(raw)) {
            is UrlValidation.Valid -> result.url
            else -> return null
        }

        val uri = runCatching { URI(validated) }.getOrNull() ?: return null
        if (!isHttp(uri)) return null
        return validated
    }

    private fun isHttp(uri: URI): Boolean {
        val scheme = uri.scheme ?: return false
        if (!scheme.equals("http", ignoreCase = true) &&
            !scheme.equals("https", ignoreCase = true)
        ) {
            return false
        }
        return !uri.rawAuthority.isNullOrBlank()
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val MAX_REDIRECTS = 5
        const val MAX_BYTES = 16 * 1024 * 1024
        const val READ_BUFFER_SIZE = 8 * 1024
        val REDIRECT_CODES = 300..399
    }
}