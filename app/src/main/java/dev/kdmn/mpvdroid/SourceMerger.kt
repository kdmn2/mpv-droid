package dev.kdmn.mpvdroid

import android.os.Handler
import android.os.Looper
import dev.kdmn.mpvdroid.core.PlaylistGroupText
import dev.kdmn.mpvdroid.core.PlaylistMerger
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Builds the combined playlist file off the main thread. URLs are never logged. */
class SourceMerger {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "source-merger").apply { isDaemon = true }
    }

    /**
     * Writes [target] from the sources (URLs or local paths). A source that cannot
     * be read is left out. When [keepExisting] is set, [target] is only replaced
     * if every source was read, so a passing failure does not shrink the list.
     */
    fun merge(
        sources: List<String>,
        target: File,
        keepExisting: Boolean,
        dedupe: Set<Int> = emptySet(),
        firstIndex: Int = 0,
        done: (Boolean) -> Unit,
    ) {
        if (executor.isShutdown) return
        executor.execute {
            val ok = runCatching {
                val read = sources.mapIndexedNotNull { index, source ->
                    runCatching {
                        PlaylistMerger.Source(firstIndex + index, read(source), source, (firstIndex + index) in dedupe)
                    }.getOrNull()
                }
                if (keepExisting && read.size < sources.size) return@runCatching false
                val text = PlaylistMerger.merge(read) ?: return@runCatching false
                target.parentFile?.mkdirs()
                val part = File(target.path + ".part")
                part.writeText(text)
                part.renameTo(target)
            }.getOrDefault(false)
            mainHandler.post { done(ok) }
        }
    }

    fun close() {
        executor.shutdownNow()
    }

    private fun read(source: String): String {
        if (source.startsWith("/")) return File(source).inputStream().use(::decode)
        val connection = URL(source).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            check(connection.responseCode in 200..299)
            return connection.inputStream.use(::decode)
        } finally {
            connection.disconnect()
        }
    }

    private fun decode(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
            check(out.size() <= MAX_BYTES)
        }
        return PlaylistGroupText.decode(out.toByteArray())
    }

    private companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}
