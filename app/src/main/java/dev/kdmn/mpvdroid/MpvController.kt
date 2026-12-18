package dev.kdmn.mpvdroid

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import dev.jdtech.mpv.MPVLib
import dev.kdmn.mpvdroid.core.CompactPlaybackStats
import dev.kdmn.mpvdroid.core.CompactPlaybackStatsReader
import dev.kdmn.mpvdroid.core.PlaybackIndicators
import dev.kdmn.mpvdroid.core.ComponentVersion
import dev.kdmn.mpvdroid.core.ComponentVersions
import dev.kdmn.mpvdroid.core.MpvConf
import dev.kdmn.mpvdroid.core.DiagnosticPropertySource
import dev.kdmn.mpvdroid.core.PlaybackDiagnostics
import dev.kdmn.mpvdroid.core.PlaybackDiagnosticsReader
import dev.kdmn.mpvdroid.core.PlaybackStatus
import dev.kdmn.mpvdroid.core.PictureSettings
import dev.kdmn.mpvdroid.core.PlayerProfile
import dev.kdmn.mpvdroid.core.PlayerRole
import dev.kdmn.mpvdroid.core.PlaylistSync
import dev.kdmn.mpvdroid.core.TrackInfo
import dev.kdmn.mpvdroid.core.TrackKind
import dev.kdmn.mpvdroid.core.TrackListReader
import dev.kdmn.mpvdroid.core.TrackPropertySource

/**
 * Thin lifecycle/event wrapper around the prebuilt libmpv AAR.
 *
 * Playback, playlist parsing and HLS handling stay inside mpv. This class only
 * sends `loadfile ... replace`, reads the playlist properties mpv exposes, and
 * selects an entry through `playlist-pos`.
 */
class MpvController(
    context: Context,
    private val listener: Listener,
    private val role: PlayerRole = PlayerRole.MAIN,
) : MPVLib.EventObserver {

    interface Listener {
        fun onFileLoaded()
        fun onPlaylistChanged()
        fun onPlaybackFailed(error: Int)
        fun onPlaybackEnded()

        /** Width over height when the video is sent straight to the surface. */
        fun onDirectVideoShape(aspect: Float?) = Unit
    }

    data class PlaylistSnapshot(
        val currentIndex: Int,
        val labels: List<String>,
    )

    enum class SelectionResult { STARTED, ALREADY_CURRENT, UNAVAILABLE }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mpv: MPVLib? = null
    private var started = false
    private var released = false
    // App-owned request generation, not native metadata. It advances whenever
    // a new load/selection actually starts (and on stop/release). FILE_LOADED
    // and END_FILE events capture it on arrival, so a callback queued before a
    // newer request is dropped instead of being mistaken for the current one.
    // This is what prevents a stale inset load from confirming a later swap.
    @Volatile
    private var loadToken: Long = 0L
    // A secondary instance that failed before init is kept alive until the
    // activity releases it after the main player. Destroying it earlier is not
    // safe with the AAR's shared global context, and recreating it on every
    // retry would leak native handles.
    private var retainedAfterStartFailure = false
    private var surfaceAttached = false
    private var pendingUrl: String? = null
    private var loadedOnce = false
    private var failureShown = false
    private var endedNotified = false
    private var cachedCount = -1
    private var cachedLabels: List<String> = emptyList()
    private val playlistChanged = Runnable { if (!released) listener.onPlaylistChanged() }

    /**
     * Direct output hands decoded frames to the screen without drawing them on
     * the GPU. mpv cannot draw subtitles or scale the picture in this mode.
     */
    private var directVideo = role == PlayerRole.MAIN && VideoOutputStore(context).isDirect()
    private var directAttempts = 0

    private val videoOutput: String get() = if (directVideo) "mediacodec_embed" else "gpu"

    /** A stream the hardware cannot decode has no picture directly, so draw it. */
    private val directCheck = object : Runnable {
        override fun run() {
            val library = mpv
            if (released || library == null || !directVideo) return
            val decoder = library.getPropertyString("hwdec-current").orEmpty()
            val width = library.getPropertyInt("video-params/dw") ?: 0
            val height = library.getPropertyInt("video-params/dh") ?: 0
            if (decoder == "mediacodec" && width > 0 && height > 0) {
                listener.onDirectVideoShape(width.toFloat() / height)
            } else if (decoder.isNotEmpty() && decoder != "mediacodec" && width > 0) {
                runCatching { library.setPropertyString("vo", "gpu") }
                listener.onDirectVideoShape(null)
            } else if (++directAttempts < DIRECT_CHECKS) {
                mainHandler.postDelayed(this, DIRECT_CHECK_MS)
            }
        }
    }

    /** Switches between direct and GPU output while playing. */
    fun setDirectVideo(enabled: Boolean) {
        val library = mpv
        if (role != PlayerRole.MAIN) return
        directVideo = enabled
        if (!started || released || library == null) return
        val hwdec = if (enabled) {
            "mediacodec"
        } else {
            MpvOptionsStore(appContext).options()["hwdec"] ?: PlayerProfile.options(role).hwdec
        }
        runCatching { library.setPropertyString("hwdec", hwdec) }
        if (surfaceAttached) runCatching { library.setPropertyString("vo", videoOutput) }
        listener.onDirectVideoShape(null)
        restartDirectCheck()
    }

    private fun restartDirectCheck() {
        mainHandler.removeCallbacks(directCheck)
        directAttempts = 0
        if (directVideo) mainHandler.postDelayed(directCheck, DIRECT_CHECK_MS)
    }

    private val idleCheck = Runnable {
        if (released || failureShown || endedNotified || !loadedOnce) return@Runnable
        if (mpv?.getPropertyBoolean("idle-active") == true) {
            endedNotified = true
            listener.onPlaybackEnded()
        }
    }

    private val loadWatchdog = Runnable {
        if (released || loadedOnce || failureShown) return@Runnable
        failureShown = true
        pendingUrl = null
        stopPlayback()
        listener.onPlaybackFailed(MPVLib.MpvError.MPV_ERROR_LOADING_FAILED)
    }

    fun start(): Boolean {
        if (started) return true
        if (released) return false
        // A secondary start failure keeps its native handle for later cleanup.
        // Never create a second instance or retry the same failed one here.
        if (retainedAfterStartFailure) return false

        return try {
            val library = MPVLib.create(appContext) ?: return false
            mpv = library
            val profile = PlayerProfile.options(role)

            // nativeCreate() asks for verbose logs. Drop them immediately so
            // mpv can never echo a source URL (or its credentials) to logcat.
            library.requestLogMessages("no")
            library.setOptionString("msg-level", "all=no")

            // Keep playback behaviour inside the app and avoid reading config
            // or running scripts from storage.
            library.setOptionString("config", "no")
            library.setOptionString("load-scripts", "no")
            library.setOptionString("osc", "no")

            // TLS verification stays enabled. FFmpeg on Android has no default
            // CA path, so hand it the platform trust store as a PEM bundle.
            // If the export fails we still keep verification on: HTTPS streams
            // then fail visibly instead of silently being accepted insecurely.
            library.setOptionString("tls-verify", "yes")
            TlsTrust.prepareCaFile(appContext)?.let { caFile ->
                library.setOptionString("tls-ca-file", caFile.absolutePath)
            }

            // These mirror the known-good mpv-android Android surface setup.
            library.setOptionString("vo", "gpu")
            library.setOptionString("gpu-context", "android")
            library.setOptionString("opengl-es", "yes")
            library.setOptionString("hwdec", profile.hwdec)
            library.setOptionString("hwdec-codecs", HW_CODECS)
            profile.hwdecSoftwareFallback?.let {
                library.setOptionString("hwdec-software-fallback", it)
            }
            library.setOptionString("ao", profile.audioOutput)
            profile.audioTrack?.let { library.setOptionString("aid", it) }
            library.setOptionString("audio-set-media-role", profile.audioSetMediaRole)
            // Tuning is best-effort: an option this mpv build rejects must not
            // stop playback from starting.
            profile.tuning.forEach { (name, value) ->
                runCatching { library.setOptionString(name, value) }
            }

            // The user's own choices override the defaults above. They apply to
            // the main player only; the inset keeps its fixed light profile.
            if (role == PlayerRole.MAIN) {
                MpvOptionsStore(appContext).options().forEach { (name, value) ->
                    runCatching { library.setOptionString(name, value) }
                }
            }

            if (directVideo) {
                library.setOptionString("vo", videoOutput)
                library.setOptionString("hwdec", "mediacodec")
            }

            // The surface is only attached while the player screen is visible.
            library.setOptionString("force-window", "no")
            library.setOptionString("idle", "yes")

            // Never advance through the playlist on our own: the channel list
            // is the only way to move between entries, so a broken entry cannot
            // silently be skipped or trap the app in a retry/skip loop. On EOF
            // mpv pauses on the last frame instead; on errors we stop playback
            // explicitly in handleFailure().
            library.setOptionString("keep-open", "always")

            library.init()
            library.addObserver(this)
            library.observeProperty("playlist-pos", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            library.observeProperty("playlist-count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            library.observeProperty("idle-active", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            library.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG)

            started = true
            true
        } catch (_: Throwable) {
            if (role == PlayerRole.SECONDARY) {
                // Keep the handle for release() after the main player. The AAR
                // shares process-global native state, so destroying a failed
                // secondary while main is alive is not safe. Keeping it also
                // avoids a create/destroy retry loop on later menu openings.
                retainedAfterStartFailure = true
                started = false
                false
            } else {
                // Main player: original cleanup path, unchanged.
                mpv?.let { library -> runCatching { library.destroy() } }
                mpv = null
                started = false
                false
            }
        }
    }

    /**
     * Stops the current load but keeps the native instance for reuse.
     *
     * Used by the second stream on Close: hiding the inset must not destroy the
     * lazily created player, and must not clear the playlist metadata.
     */
    fun stop() {
        if (released) return
        advanceLoadToken()
        mainHandler.removeCallbacks(idleCheck)
        mainHandler.removeCallbacks(loadWatchdog)
        pendingUrl = null
        loadedOnce = false
        failureShown = false
        endedNotified = false
        if (started) stopPlayback()
    }

    fun load(url: String) {
        advanceLoadToken()
        val library = mpv
        if (!started || released || library == null) {
            listener.onPlaybackFailed(MPVLib.MpvError.MPV_ERROR_UNINITIALIZED)
            return
        }

        resetAttempt()
        library.setPropertyBoolean("pause", false)
        // Also covers waiting for a surface; startLoad() re-arms it.
        armLoadWatchdog()
        if (surfaceAttached) {
            startLoad(library, url)
        } else {
            pendingUrl = url
        }
    }

    fun selectChannel(index: Int): SelectionResult {
        val library = mpv
        if (!started || released || library == null) return SelectionResult.UNAVAILABLE

        val count = library.getPropertyInt("playlist-count") ?: 0
        if (index !in 0 until count) return SelectionResult.UNAVAILABLE

        val current = library.getPropertyInt("playlist-pos") ?: -1
        val atEnd = library.getPropertyBoolean("eof-reached") == true

        if (index == current && loadedOnce && !atEnd) {
            // Already loaded: just make sure it is unpaused. Setting the same
            // playlist-pos again would not emit FILE_LOADED and the UI would
            // wait forever for it.
            mainHandler.removeCallbacks(idleCheck)
            pendingUrl = null
            failureShown = false
            endedNotified = false
            library.setPropertyBoolean("pause", false)
            return SelectionResult.ALREADY_CURRENT
        }

        resetAttempt()
        // Only a selection that actually starts a new load invalidates queued
        // FILE_LOADED/END_FILE callbacks. ALREADY_CURRENT and UNAVAILABLE above
        // must not drop the current entry's still-pending success callback.
        advanceLoadToken()
        pendingUrl = null
        library.setPropertyBoolean("pause", false)
        if (index == current) {
            // Force a reload of the current entry (e.g. after an error or EOF)
            // where a property write to the same value would be a no-op.
            library.command(arrayOf("playlist-play-index", index.toString()))
        } else {
            library.setPropertyInt("playlist-pos", index)
        }
        armLoadWatchdog()
        return SelectionResult.STARTED
    }

    /**
     * Brings the loaded playlist up to date with the M3U file at [path] without
     * restarting playback. [current] is the playing entry; returns where it is
     * afterwards, or null when the list could not be updated.
     */
    fun syncPlaylist(path: String, current: Int): Int? {
        val library = mpv
        if (!started || released || library == null) return null
        fun entry(index: Int) = PlaylistSync.Entry(
            library.getPropertyString("playlist/$index/filename") ?: "",
            library.getPropertyString("playlist/$index/title") ?: "",
        )

        val count = library.getPropertyInt("playlist-count") ?: 0
        val playing = library.getPropertyInt("playlist/$current/id") ?: return null
        val old = List(count, ::entry)
        library.command(arrayOf("loadlist", path, "append"))
        val total = library.getPropertyInt("playlist-count") ?: 0
        if (total <= count) return null
        val newer = List(total - count) { entry(count + it) }
        for (step in PlaylistSync.plan(old, newer, current)) {
            when (step) {
                is PlaylistSync.Step.Remove ->
                    library.command(arrayOf("playlist-remove", step.index.toString()))
                is PlaylistSync.Step.Move -> library.command(
                    arrayOf("playlist-move", step.from.toString(), step.to.toString()),
                )
            }
        }
        cachedCount = -1
        val size = library.getPropertyInt("playlist-count") ?: 0
        return (0 until size).firstOrNull { library.getPropertyInt("playlist/$it/id") == playing }
    }

    fun readPlaylist(): PlaylistSnapshot {
        val library = mpv
        if (!started || released || library == null) {
            return PlaylistSnapshot(currentIndex = -1, labels = emptyList())
        }

        val count = library.getPropertyInt("playlist-count") ?: 0
        val currentIndex = library.getPropertyInt("playlist-pos") ?: -1
        if (count <= 0) {
            cachedCount = 0
            cachedLabels = emptyList()
            return PlaylistSnapshot(currentIndex, emptyList())
        }

        // Channel changes only change playlist-pos, so rebuild labels only when
        // the entry count changes (or after a load invalidates the cache).
        val labels = if (count == cachedCount && cachedLabels.size == count) {
            cachedLabels
        } else {
            val built = ArrayList<String>(count)
            for (index in 0 until count) {
                val title = library.getPropertyString("playlist/$index/title")
                val filename = library.getPropertyString("playlist/$index/filename")
                built.add(dev.kdmn.mpvdroid.core.ChannelLabels.label(index, title, filename))
            }
            cachedCount = count
            cachedLabels = built
            built
        }
        return PlaylistSnapshot(currentIndex, labels)
    }

    /**
     * Returns the raw playlist filenames in playlist order.
     *
     * Values are exactly what mpv exposes as `playlist/N/filename`, including
     * the protocol, query string and any userinfo. They are intended only for
     * in-memory metadata matching and must never be logged or rendered. A
     * missing property becomes an empty string so indices stay aligned with
     * [readPlaylist].
     */
    fun readPlaylistUrls(): List<String> {
        val library = mpv
        if (!started || released || library == null) return emptyList()

        val count = library.getPropertyInt("playlist-count") ?: 0
        if (count <= 0) return emptyList()

        val urls = ArrayList<String>(count)
        for (index in 0 until count) {
            urls.add(library.getPropertyString("playlist/$index/filename") ?: "")
        }
        return urls
    }

    /**
     * Returns mpv's stable `playlist/N/id` for one canonical entry.
     *
     * The id is unique for the lifetime of the mpv core, so it identifies a
     * channel even when two entries share a URL, and it changes when the
     * playlist is replaced. Returns null for an invalid index or an
     * uninitialised player. The value is never persisted.
     */
    fun readPlaylistEntryId(index: Int): Int? {
        val library = mpv
        if (!started || released || library == null) return null

        val count = library.getPropertyInt("playlist-count") ?: 0
        if (index !in 0 until count) return null
        return library.getPropertyInt("playlist/$index/id")
    }

    fun isPaused(): Boolean {
        val library = mpv
        if (!started || released || library == null) return false
        return library.getPropertyBoolean("pause") ?: false
    }

    fun pause() {
        val library = mpv
        if (!started || released || library == null) return
        library.setPropertyBoolean("pause", true)
    }

    fun play() {
        val library = mpv
        if (!started || released || library == null) return
        library.setPropertyBoolean("pause", false)
    }

    fun togglePause() {
        val library = mpv
        if (!started || released || library == null) return
        val paused = library.getPropertyBoolean("pause") ?: true
        library.setPropertyBoolean("pause", !paused)
    }

    fun seekRelative(seconds: Int) {
        val library = mpv
        if (!started || released || library == null) return
        // The caller only supplies the fixed -10/+10 steps; never a raw user
        // command.
        library.command(arrayOf("seek", seconds.toString(), "relative"))
    }

    /** Snapshot used by the 500 ms transport ticker while the overlay is open. */
    fun readPlaybackStatus(): PlaybackStatus {
        val library = mpv
        if (!started || released || library == null) return PlaybackStatus()
        return PlaybackStatus(
            positionSeconds = library.getPropertyDouble("time-pos"),
            durationSeconds = library.getPropertyDouble("duration"),
            paused = library.getPropertyBoolean("pause") ?: false,
            seekable = library.getPropertyBoolean("seekable") ?: false,
        )
    }

    /**
     * Reads a read-only diagnostics snapshot for the stats overlay.
     *
     * This performs no observation and starts no ticker: the UI only calls it
     * while the diagnostics view is visible. Only the fixed property names in
     * [PlaybackDiagnosticsReader] are read; missing values stay absent.
     */
    fun readDiagnostics(): PlaybackDiagnostics {
        val library = mpv
        if (!started || released || library == null) return PlaybackDiagnostics()

        return try {
            val source = object : DiagnosticPropertySource {
                override fun string(name: String): String? =
                    library.getPropertyString(name)

                override fun double(name: String): Double? =
                    library.getPropertyDouble(name)

                override fun long(name: String): Long? =
                    library.getPropertyInt(name)?.toLong()
            }
            PlaybackDiagnosticsReader.read(source)
        } catch (_: Throwable) {
            PlaybackDiagnostics()
        }
    }

    /**
     * Reads only the five mpv properties needed by the compact on-screen
     * display: width, height, video-bitrate, audio-bitrate and cache-speed.
     *
     * This intentionally does not call [readDiagnostics]; the compact display
     * is polled while visible and should not cross JNI for unrelated fields.
     */
    fun readCompactPlaybackStats(): CompactPlaybackStats {
        val library = mpv
        if (!started || released || library == null) {
            return CompactPlaybackStats.unavailable()
        }

        return try {
            val source = object : DiagnosticPropertySource {
                override fun string(name: String): String? =
                    library.getPropertyString(name)

                override fun double(name: String): Double? =
                    library.getPropertyDouble(name)

                override fun long(name: String): Long? =
                    library.getPropertyInt(name)?.toLong()
            }
            CompactPlaybackStatsReader.read(source)
        } catch (_: Throwable) {
            CompactPlaybackStats.unavailable()
        }
    }

    fun readIndicators(): String {
        val library = mpv
        if (!started || released || library == null) return ""
        return try {
            PlaybackIndicators.read(
                object : DiagnosticPropertySource {
                    override fun string(name: String): String? = library.getPropertyString(name)

                    override fun double(name: String): Double? = library.getPropertyDouble(name)

                    override fun long(name: String): Long? = library.getPropertyInt(name)?.toLong()
                },
            )
        } catch (_: Throwable) {
            ""
        }
    }

    /**
     * Reads the current track list once, only when a menu is opened. The
     * property source caps `track-list/count` so a bad count cannot make the
     * bounded loop read endlessly.
     */
    fun readTracks(): List<TrackInfo> {
        val library = mpv
        if (!started || released || library == null) return emptyList()

        return try {
            val source = object : TrackPropertySource {
                override fun int(name: String): Int? {
                    val value = library.getPropertyInt(name) ?: return null
                    return if (name == "track-list/count") {
                        value.coerceIn(0, MAX_TRACK_READS)
                    } else {
                        value
                    }
                }

                override fun string(name: String): String? = library.getPropertyString(name)

                override fun boolean(name: String): Boolean? = library.getPropertyBoolean(name)
            }
            TrackListReader.read(source)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** Returns `no`, `auto`, a track id, or null when mpv has no value yet. */
    fun readTrackSelection(kind: TrackKind): String? {
        val library = mpv
        if (!started || released || library == null) return null
        return library.getPropertyString(kind.mpvProperty)
    }

    /**
     * Writes only `no`, `auto`, or a numeric track id to the fixed property
     * named by [TrackKind]. Arbitrary strings can never reach mpv here.
     */
    fun selectTrack(kind: TrackKind, value: String): Boolean {
        val library = mpv
        if (!started || released || library == null) return false
        if (!isTrackValue(value)) return false
        return try {
            library.setPropertyString(kind.mpvProperty, value)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Applies the fixed picture properties derived from [settings].
     *
     * Only the five documented mpv properties in [PICTURE_PROPERTIES] are ever
     * written, and only with values matching each property's fixed shape. The
     * controller does not store the settings: the UI reapplies them after start
     * and after each file-loaded event.
     *
     * Does nothing if mpv is not started; a property write that fails is
     * ignored so one unsupported property cannot abort the others.
     */
    /** True when this mpv build has an option called [name]. */
    fun hasOption(name: String): Boolean {
        val library = mpv
        if (!started || released || library == null) return true
        return runCatching { library.getPropertyString("option-info/$name/name") }
            .getOrNull() != null
    }

    /**
     * Changes one user option on the running player. A null [value] restores
     * the app's default, or mpv's own when the app sets none. `profile` cannot
     * be undone at runtime and takes full effect on the next start.
     */
    fun applyUserOption(name: String, value: String?) {
        val library = mpv
        if (!started || released || library == null || !MpvConf.isAllowed(name)) return
        if (directVideo && name == "hwdec") return
        runCatching {
            val profile = PlayerProfile.options(role)
            val target = value
                ?: profile.tuning[name]
                ?: profile.hwdec.takeIf { name == "hwdec" }
                ?: library.getPropertyString("option-info/$name/default-value")
                ?: return
            library.setPropertyString(name, target)
        }
    }

    fun applyPictureSettings(settings: PictureSettings) {
        val library = mpv
        if (!started || released || library == null) return

        for ((property, value) in settings.properties()) {
            if (property !in PICTURE_PROPERTIES) continue
            if (!isPictureValue(property, value)) continue
            runCatching { library.setPropertyString(property, value) }
        }
    }

    /**
     * Returns the app version followed by the bundled component inventory.
     *
     * Safe to call before [start] or after a failed start: runtime values are
     * then absent and the static bundled build versions are returned. Only the
     * documented scalar properties `mpv-version` and `ffmpeg-version` are read;
     * no file, URL, configuration or log is touched.
     */
    fun readComponentVersions(): List<ComponentVersion> {
        val runtime = runCatching {
            val library = mpv
            if (!started || released || library == null) {
                null to null
            } else {
                library.getPropertyString("mpv-version") to
                    library.getPropertyString("ffmpeg-version")
            }
        }.getOrDefault(null to null)

        val appVersion = runCatching {
            appContext.packageManager
                .getPackageInfo(appContext.packageName, 0)
                .versionName
        }.getOrNull()

        return buildList {
            add(ComponentVersions.app(appVersion))
            addAll(ComponentVersions.withRuntime(runtime.first, runtime.second))
        }
    }

    fun attachSurface(surface: Surface) {
        val library = mpv
        if (!started || released || library == null || surfaceAttached) return

        try {
            library.attachSurface(surface)
            surfaceAttached = true
            library.setPropertyString("force-window", "yes")
            library.setPropertyString("vo", videoOutput)
            pendingUrl?.let { url ->
                pendingUrl = null
                startLoad(library, url)
            }
        } catch (_: Throwable) {
            failureShown = true
            mainHandler.removeCallbacks(loadWatchdog)
            listener.onPlaybackFailed(MPVLib.MpvError.MPV_ERROR_VO_INIT_FAILED)
        }
    }

    fun surfaceSizeChanged(width: Int, height: Int) {
        val library = mpv
        if (!started || released || library == null || !surfaceAttached) return
        library.setPropertyString("android-surface-size", "${width}x$height")
    }

    fun detachSurface() {
        val library = mpv
        if (!started || released || library == null || !surfaceAttached) return

        // Disable video output before releasing the surface, as mpv-android does.
        runCatching { library.setPropertyString("vo", "null") }
        runCatching { library.setPropertyString("force-window", "no") }
        runCatching { library.detachSurface() }
        surfaceAttached = false
    }

    fun release() {
        if (released) return
        advanceLoadToken()
        released = true
        pendingUrl = null
        mainHandler.removeCallbacksAndMessages(null)

        val library = mpv
        mpv = null
        if (library != null) {
            runCatching { library.removeObserver(this) }
            if (surfaceAttached) {
                runCatching { library.setPropertyString("vo", "null") }
                runCatching { library.setPropertyString("force-window", "no") }
                runCatching { library.detachSurface() }
            }
            runCatching { library.destroy() }
        }

        started = false
        surfaceAttached = false
    }

    override fun event(eventId: Int) {
        postForCurrentLoad {
            when (eventId) {
                MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> handleFileLoaded()
            }
        }
    }

    override fun eventEndFile(reason: Int, error: Int) {
        postForCurrentLoad {
            if (reason == MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_ERROR || error < 0) {
                handleFailure(error)
            }
        }
    }

    override fun eventProperty(property: String, value: Long) {
        // Property events describe current state, not a specific request. They
        // are not generation-filtered: dropping a playlist-count/pos snapshot
        // because a load/select happened in between could leave the UI showing
        // a stale playlist. The listener re-reads the live values anyway.
        if (property == "playlist-pos" || property == "playlist-count") {
            // Editing the list raises many of these; one re-read covers them all.
            mainHandler.removeCallbacks(playlistChanged)
            mainHandler.post(playlistChanged)
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        // Same as above: idle/eof handlers re-check the live property before
        // acting, so a queued snapshot from an older load is harmless.
        mainHandler.post {
            if (released) return@post
            when (property) {
                "idle-active" -> {
                    if (value) {
                        scheduleIdleCheck()
                    } else {
                        mainHandler.removeCallbacks(idleCheck)
                    }
                }
                "eof-reached" -> {
                    if (value) handleEnded()
                }
            }
        }
    }

    /**
     * Captures the current request generation on the native event thread and
     * delivers the callback only if no newer load/selection/stop has started
     * in the meantime. This drops events that were already queued for an older
     * request, without inventing any native metadata.
     */
    private fun postForCurrentLoad(callback: () -> Unit) {
        val token = loadToken
        mainHandler.post {
            if (released || token != loadToken) return@post
            callback()
        }
    }

    private fun advanceLoadToken() {
        loadToken += 1
    }

    private fun startLoad(library: MPVLib, url: String) {
        library.setPropertyBoolean("pause", false)
        // Let mpv detect M3U/HLS itself. Do not use loadlist or a custom parser.
        library.command(arrayOf("loadfile", url, "replace"))
        armLoadWatchdog()
    }

    private fun armLoadWatchdog() {
        mainHandler.removeCallbacks(loadWatchdog)
        mainHandler.postDelayed(loadWatchdog, LOAD_TIMEOUT_MS)
    }

    private fun resetAttempt() {
        mainHandler.removeCallbacks(idleCheck)
        mainHandler.removeCallbacks(loadWatchdog)
        pendingUrl = null
        loadedOnce = false
        failureShown = false
        endedNotified = false
        cachedCount = -1
        cachedLabels = emptyList()
    }

    private fun handleFileLoaded() {
        loadedOnce = true
        mainHandler.removeCallbacks(idleCheck)
        mainHandler.removeCallbacks(loadWatchdog)
        // Titles may only be final now; drop the cached labels once.
        cachedCount = -1
        cachedLabels = emptyList()

        if (failureShown) {
            // A failed entry should not silently auto-advance the UI.
            stopPlayback()
            return
        }
        listener.onFileLoaded()
        if (directVideo) {
            // The previous channel may have fallen back to the GPU.
            if (surfaceAttached) runCatching { mpv?.setPropertyString("vo", videoOutput) }
            restartDirectCheck()
        }
    }

    private fun handleFailure(error: Int) {
        mainHandler.removeCallbacks(idleCheck)
        mainHandler.removeCallbacks(loadWatchdog)

        if (failureShown) {
            // Already reported this attempt; keep playback stopped instead of
            // letting mpv skip through the rest of the playlist.
            stopPlayback()
            return
        }

        failureShown = true
        // Stop immediately but keep the playlist so the channel list is still
        // usable. This bounds recovery to one explicit user retry.
        stopPlayback()
        listener.onPlaybackFailed(error)
    }

    private fun handleEnded() {
        if (!loadedOnce || failureShown || endedNotified) return
        // Guard against a stale queued event from the previous entry.
        if (mpv?.getPropertyBoolean("eof-reached") != true) return
        endedNotified = true
        listener.onPlaybackEnded()
    }

    private fun stopPlayback() {
        pendingUrl = null
        val library = mpv ?: return
        runCatching { library.command(arrayOf("stop", "keep-playlist")) }
        runCatching { library.setPropertyBoolean("pause", true) }
    }

    private fun scheduleIdleCheck() {
        if (!loadedOnce || failureShown || endedNotified) return
        mainHandler.removeCallbacks(idleCheck)
        // Allow mpv to settle before declaring the player idle.
        mainHandler.postDelayed(idleCheck, 400L)
    }

    private fun isTrackValue(value: String): Boolean {
        if (value == "no" || value == "auto") return true
        if (value.isEmpty() || value.length > 9) return false
        return value.all { it in '0'..'9' }
    }

    /**
     * Allows only the value shapes produced by [PictureSettings]: a no/ratio
     * aspect, yes/no booleans, a 0..1 panscan, and a bounded finite zoom.
     */
    private fun isPictureValue(property: String, value: String): Boolean {
        if (value.isEmpty() || value.length > MAX_PICTURE_VALUE_LENGTH) return false
        return when (property) {
            "video-aspect-override" ->
                value == "no" || ASPECT_VALUE.matches(value)

            "keepaspect" -> value == "yes" || value == "no"

            "video-unscaled" ->
                value == "yes" || value == "no" || value == "downscale-only"

            "panscan" -> {
                val number = value.toDoubleOrNull() ?: return false
                number.isFinite() && number in 0.0..1.0
            }

            "video-zoom" -> {
                val number = value.toDoubleOrNull() ?: return false
                number.isFinite() && number in -20.0..20.0
            }

            else -> false
        }
    }

    private companion object {
        const val DIRECT_CHECKS = 10
        const val DIRECT_CHECK_MS = 1_500L
        const val HW_CODECS = "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1"
        const val LOAD_TIMEOUT_MS = 30_000L
        const val MAX_TRACK_READS = 64
        const val MAX_PICTURE_VALUE_LENGTH = 32

        val PICTURE_PROPERTIES = setOf(
            "video-aspect-override",
            "keepaspect",
            "panscan",
            "video-unscaled",
            "video-zoom",
        )
        val ASPECT_VALUE = Regex("\\d{1,3}:\\d{1,3}")
    }
}
