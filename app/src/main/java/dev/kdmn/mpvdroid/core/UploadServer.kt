package dev.kdmn.mpvdroid.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** A source field filled by an upload, stored as `uploaded:<file name>`. */
object UploadedFiles {
    private const val PREFIX = "uploaded:"

    enum class Kind(val extension: String, val maxBytes: Long) {
        PLAYLIST("m3u", 16L * 1024 * 1024),
        GUIDE("epg", 200L * 1024 * 1024),
    }

    fun fileName(source: Int, kind: Kind): String = "source${source + 1}.${kind.extension}"

    fun token(source: Int, kind: Kind): String = PREFIX + fileName(source, kind)

    fun isToken(value: String): Boolean = value.startsWith(PREFIX)

    /** The stored file, or null when [value] is not a token this app made. */
    fun file(directory: File, value: String): File? {
        if (!isToken(value)) return null
        val name = value.removePrefix(PREFIX)
        if (!Regex("source[12]\\.(m3u|epg)").matches(name)) return null
        return File(directory, name)
    }
}

/**
 * A minimal HTTP server for filling in the sources from a browser. It serves one
 * page and accepts raw request bodies, one connection at a time. Changes need
 * the PIN shown on the TV, and repeated wrong PINs lock it until restarted.
 *
 * [onReceived] is called on the server thread with the new field value.
 */
class UploadServer(
    private val directory: File,
    private val pin: String,
    private val page: String,
    private val onReceived: (source: Int, kind: UploadedFiles.Kind, value: String) -> Unit,
) {
    private var server: ServerSocket? = null

    @Volatile
    private var client: Socket? = null
    private var wrongPins = 0

    /** Returns the port, preferring [port]. */
    fun start(port: Int): Int {
        val socket = try {
            ServerSocket(port)
        } catch (_: IOException) {
            ServerSocket(0)
        }
        server = socket
        thread(name = "upload-server", isDaemon = true) {
            while (!socket.isClosed) {
                try {
                    socket.accept().use { connection ->
                        client = connection
                        connection.soTimeout = 30_000
                        serve(connection)
                    }
                } catch (_: Exception) {
                    // A broken request only loses that request.
                }
            }
        }
        return socket.localPort
    }

    fun stop() {
        runCatching { server?.close() }
        runCatching { client?.close() }
        server = null
    }

    private fun serve(socket: Socket) {
        val input = socket.getInputStream().buffered()
        val head = readHead(input) ?: return
        val lines = head.split("\r\n")
        val request = lines.first().split(' ')
        if (request.size < 2) return
        val headers = lines.drop(1).filter { ':' in it }.associate {
            it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim()
        }
        val method = request[0]
        val path = request[1].substringBefore('?')

        if (method == "GET" && path == "/") {
            return reply(socket, 200, page, "text/html; charset=utf-8")
        }
        val match = Regex("/(file|url)/([12])/(m3u|epg)").matchEntire(path)
        if (method != "POST" || match == null) return reply(socket, 404, "Not found")

        val length = headers["content-length"]?.toLongOrNull()
            ?: return reply(socket, 411, "Length required")
        if (wrongPins >= MAX_WRONG_PINS) {
            return reject(socket, input, length, 403, "Locked. Close and reopen the screen on the TV.")
        }
        if (headers["x-pin"] != pin) {
            wrongPins++
            return reject(socket, input, length, 403, "Wrong PIN")
        }

        val (type, number, extension) = match.destructured
        val source = number.toInt() - 1
        val kind = UploadedFiles.Kind.entries.first { it.extension == extension }
        if (type == "url") {
            if (length > MAX_URL) return reject(socket, input, length, 413, "Address too long")
            val url = String(readExactly(input, length.toInt()), Charsets.UTF_8).trim()
            val clearable = url.isEmpty() && (kind == UploadedFiles.Kind.GUIDE || source > 0)
            if (!clearable && UrlValidator.validate(url) !is UrlValidation.Valid) {
                return reply(socket, 400, "Not a valid http(s) address")
            }
            onReceived(source, kind, url)
            return reply(socket, 200, "Saved")
        }

        if (length > kind.maxBytes) return reject(socket, input, length, 413, "File too large")
        directory.mkdirs()
        if (directory.usableSpace < length + SPARE_BYTES) {
            return reject(socket, input, length, 507, "Not enough storage on the TV")
        }
        val temporary = File(directory, "incoming.tmp")
        try {
            temporary.outputStream().use { copy(input, it::write, length) }
            if (!looksRight(temporary, kind)) {
                return reply(socket, 400, "That does not look like the right kind of file")
            }
            if (!temporary.renameTo(File(directory, UploadedFiles.fileName(source, kind)))) {
                return reply(socket, 500, "Could not save the file")
            }
        } finally {
            temporary.delete()
        }
        onReceived(source, kind, UploadedFiles.token(source, kind))
        reply(socket, 200, "Saved")
    }

    private fun looksRight(file: File, kind: UploadedFiles.Kind): Boolean {
        val start = ByteArray(65_536)
        val count = file.inputStream().use { it.read(start) }
        if (count <= 0) return false
        val text = String(start, 0, count, Charsets.ISO_8859_1)
        return when (kind) {
            UploadedFiles.Kind.PLAYLIST -> "#EXT" in text || "://" in text
            UploadedFiles.Kind.GUIDE ->
                text.startsWith("\u001f\u008b") ||
                    text.removePrefix("ï»¿").trimStart().startsWith("<")
        }
    }

    private fun readHead(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        var matched = 0
        while (bytes.size() < MAX_HEAD) {
            val next = input.read()
            if (next < 0) return null
            bytes.write(next)
            matched = when {
                next == "\r\n\r\n"[matched].code -> matched + 1
                next == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) return bytes.toString("ISO-8859-1").dropLast(4)
        }
        return null
    }

    private fun copy(input: InputStream, write: (ByteArray, Int, Int) -> Unit, length: Long) {
        val buffer = ByteArray(32 * 1024)
        var left = length
        while (left > 0) {
            val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) throw IOException("Upload cut short")
            write(buffer, 0, read)
            left -= read
        }
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray {
        val output = ByteArrayOutputStream(length)
        copy(input, output::write, length.toLong())
        return output.toByteArray()
    }

    /** Drains the body first, so the browser gets the answer instead of a reset. */
    private fun reject(socket: Socket, input: InputStream, length: Long, code: Int, message: String) {
        if (length in 0..UploadedFiles.Kind.GUIDE.maxBytes) {
            copy(input, { _, _, _ -> }, length)
        }
        reply(socket, code, message)
    }

    private fun reply(socket: Socket, code: Int, body: String, type: String = "text/plain; charset=utf-8") {
        val bytes = body.toByteArray()
        val output = socket.getOutputStream()
        output.write(
            (
                "HTTP/1.1 $code X\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
                    "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
                ).toByteArray(),
        )
        output.write(bytes)
        output.flush()
    }

    private companion object {
        const val MAX_HEAD = 16 * 1024
        const val MAX_URL = 8 * 1024
        const val MAX_WRONG_PINS = 10
        const val SPARE_BYTES = 100L * 1024 * 1024
    }
}
