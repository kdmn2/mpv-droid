package dev.kdmn.mpvdroid

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import dev.kdmn.mpvdroid.core.ReleaseVersion
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Looks for a newer release of this app on GitHub and hands it to Android's
 * installer. Android refuses a package signed with a different key.
 */
class AppUpdater(private val context: Context) {
    data class Release(val name: String, val url: String, val size: Long, val sha256: String?)

    sealed interface Check {
        data class Available(val release: Release) : Check
        data object UpToDate : Check
        data object Failed : Check
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "app-updater").apply { isDaemon = true }
    }
    private var receiver: BroadcastReceiver? = null

    fun check(done: (Check) -> Unit) {
        if (executor.isShutdown) return
        executor.execute {
            val result = runCatching(::latest).getOrDefault(Check.Failed)
            mainHandler.post { done(result) }
        }
    }

    /** Downloads [release] and asks Android to install it; [failed] runs if it cannot. */
    fun install(release: Release, failed: (reason: String) -> Unit) {
        if (executor.isShutdown) return
        listen(failed)
        executor.execute {
            runCatching { commit(download(release)) }
                .onFailure { error -> mainHandler.post { failed(error.message ?: error.javaClass.simpleName) } }
        }
    }

    fun close() {
        executor.shutdownNow()
        receiver?.let(context::unregisterReceiver)
        receiver = null
    }

    private fun latest(): Check {
        val connection = open(LATEST)
        val json = try {
            // No release published yet is not an error.
            if (connection.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return Check.UpToDate
            check(connection.responseCode == HttpURLConnection.HTTP_OK)
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
        val tag = json.getString("tag_name")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        if (!ReleaseVersion.isNewer(tag, installed)) return Check.UpToDate
        val assets = json.getJSONArray("assets")
        for (abi in Build.SUPPORTED_ABIS) {
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                if (!asset.getString("name").endsWith("-$abi.apk")) continue
                val digest = asset.optString("digest").takeIf { it.startsWith("sha256:") }
                return Check.Available(
                    Release(
                        name = tag.removePrefix("v"),
                        url = asset.getString("browser_download_url"),
                        size = asset.getLong("size"),
                        sha256 = digest?.removePrefix("sha256:"),
                    ),
                )
            }
        }
        return Check.Failed
    }

    private fun download(release: Release): File {
        check(release.url.startsWith("https://"))
        check(release.size in 1..MAX_BYTES)
        val target = File(context.cacheDir, "update.apk")
        val hash = MessageDigest.getInstance("SHA-256")
        val connection = open(release.url)
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK)
            var total = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= release.size)
                        hash.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            check(total == release.size)
        } finally {
            connection.disconnect()
        }
        val actual = hash.digest().joinToString("") { "%02x".format(it) }
        check(release.sha256 == null || release.sha256 == actual)
        return target
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        // Where Android allows it, the confirmation shown after pressing Update is skipped.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val status = Intent(ACTION_STATUS).setPackage(context.packageName)
            session.commit(PendingIntent.getBroadcast(context, id, status, flags).intentSender)
        }
        apk.delete()
    }

    private fun listen(failed: (String) -> Unit) {
        if (receiver != null) return
        val created = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION")
                        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        if (confirm == null) return failed("No confirmation screen")
                        runCatching {
                            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { failed("No confirmation screen") }
                    }
                    PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
                    else -> failed(
                        intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android refused it",
                    )
                }
            }
        }
        val filter = IntentFilter(ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(created, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            // Before Android 13 there is no flag; the broadcast is addressed to this package.
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(created, filter)
        }
        receiver = created
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "mpv-droid")
        return connection
    }

    private companion object {
        const val LATEST = "https://api.github.com/repos/kdmn2/mpv-droid/releases/latest"
        const val ACTION_STATUS = "dev.kdmn.mpvdroid.UPDATE_STATUS"
        const val MAX_BYTES = 200L * 1024 * 1024
    }
}
