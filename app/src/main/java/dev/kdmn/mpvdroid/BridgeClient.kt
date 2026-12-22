package dev.kdmn.mpvdroid

import android.os.Handler
import android.os.Looper
import dev.kdmn.mpvdroid.core.BridgeChannel
import dev.kdmn.mpvdroid.core.BridgeReason
import dev.kdmn.mpvdroid.core.BridgeRecording
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

/** Talks to stream-bridge about the channel being watched. Addresses are never logged. */
class BridgeClient {
    enum class Recording { STARTED, SCHEDULED, ALREADY, UNAVAILABLE, FAILED }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "bridge-client").apply { isDaemon = true }
    }

    /** Why the channel is not playing; [done] gets [BridgeReason.NONE] when nothing is wrong. */
    fun reason(channel: BridgeChannel, done: (BridgeReason, String?) -> Unit) {
        run(
            work = {
                val connection = open("${channel.baseUrl}/api/channel-health/${channel.id}", "GET")
                try {
                    when (connection.responseCode) {
                        HttpURLConnection.HTTP_OK -> {
                            val body = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                            val health = body.getJSONObject("channel")
                            BridgeReason.of(health.getString("state"), true) to
                                health.optString("provider").takeIf { it.isNotEmpty() && it != "null" }
                        }
                        // An older bridge without the endpoint is still reachable.
                        HttpURLConnection.HTTP_NOT_FOUND -> BridgeReason.NONE to null
                        else -> BridgeReason.BRIDGE_DOWN to null
                    }
                } finally {
                    connection.disconnect()
                }
            },
            failed = { BridgeReason.BRIDGE_DOWN to null },
            done = { done(it.first, it.second) },
        )
    }

    fun record(channel: BridgeChannel, title: String, done: (Recording) -> Unit) {
        run(
            work = {
                val scheduled = post(channel, title, BridgeRecording.SCHEDULE)
                if (BridgeRecording.fallsBack(scheduled.first)) {
                    post(channel, title, BridgeRecording.RECORD_NOW).second
                } else {
                    scheduled.second
                }
            },
            failed = { Recording.FAILED },
            done = done,
        )
    }

    private fun post(channel: BridgeChannel, title: String, action: String): Pair<Int, Recording> {
        val connection = open("${channel.baseUrl}/api/recordings", "POST")
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject()
                .put("action", action)
                .put("channelId", channel.id)
                .put("title", title.take(200))
                .put("requestId", UUID.randomUUID().toString())
            if (action == BridgeRecording.SCHEDULE) body.put("postRollSec", BridgeRecording.POST_ROLL_SECONDS)
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = connection.responseCode
            val result = when (status) {
                HttpURLConnection.HTTP_OK -> {
                    val reply = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    when {
                        reply.optBoolean("duplicate") -> Recording.ALREADY
                        reply.optJSONObject("job")?.optString("state") == "scheduled" -> Recording.SCHEDULED
                        else -> Recording.STARTED
                    }
                }
                HttpURLConnection.HTTP_UNAVAILABLE -> Recording.UNAVAILABLE
                else -> Recording.FAILED
            }
            return status to result
        } finally {
            connection.disconnect()
        }
    }

    fun close() {
        executor.shutdownNow()
    }

    private fun <T> run(work: () -> T, failed: () -> T, done: (T) -> Unit) {
        if (executor.isShutdown) return
        executor.execute {
            val result = runCatching(work).getOrElse { failed() }
            mainHandler.post { done(result) }
        }
    }

    private fun open(url: String, method: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 4_000
        connection.readTimeout = 6_000
        connection.requestMethod = method
        connection.useCaches = false
        return connection
    }
}
