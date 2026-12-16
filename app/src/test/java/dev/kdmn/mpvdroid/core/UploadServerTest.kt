package dev.kdmn.mpvdroid.core

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UploadServerTest {
    private val directory = Files.createTempDirectory("uploads").toFile()
    private val received = mutableListOf<String>()
    private val server = UploadServer(directory, "123456", "<page>") { source, kind, value ->
        received.add("$source $kind $value")
    }
    private val port = server.start(0)

    @After
    fun tearDown() {
        server.stop()
        directory.deleteRecursively()
    }

    private fun post(path: String, body: String, pin: String = "123456"): Int {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("X-Pin", pin)
        connection.outputStream.use { it.write(body.toByteArray()) }
        return connection.responseCode
    }

    @Test
    fun servesThePage() {
        assertEquals("<page>", URL("http://127.0.0.1:$port/").readText())
    }

    @Test
    fun storesAPlaylistFile() {
        val body = "#EXTM3U\n#EXTINF:-1,One\nhttp://h/1\n"
        assertEquals(200, post("/file/2/m3u", body))
        assertEquals(body, File(directory, "source2.m3u").readText())
        assertEquals(listOf("1 PLAYLIST uploaded:source2.m3u"), received)
    }

    @Test
    fun acceptsAddressesAndRejectsBadInput() {
        assertEquals(200, post("/url/1/epg", "http://h/g.xml"))
        assertEquals(400, post("/url/1/m3u", "file:///etc/passwd"))
        assertEquals(400, post("/file/1/epg", "not a guide"))
        assertEquals(404, post("/file/3/m3u", "#EXTM3U"))
        assertEquals(listOf("0 GUIDE http://h/g.xml"), received)
    }

    @Test
    fun wrongPinsLockTheServer() {
        repeat(10) { assertEquals(403, post("/url/1/m3u", "http://h/a", "000000")) }
        assertEquals(403, post("/url/1/m3u", "http://h/a"))
        assertEquals(emptyList<String>(), received)
    }

    @Test
    fun onlyOwnTokensResolve() {
        assertEquals(File(directory, "source1.m3u"), UploadedFiles.file(directory, "uploaded:source1.m3u"))
        assertNull(UploadedFiles.file(directory, "uploaded:../secret"))
    }
}
