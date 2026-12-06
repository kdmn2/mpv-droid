package dev.kdmn.mpvdroid

import android.content.Context
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import dev.kdmn.mpvdroid.core.PlayerRole
import dev.kdmn.mpvdroid.core.SecondStreamGeometry

/**
 * Owns the experimental in-app second stream (Phase 1).
 *
 * The coordinator is deliberately separate from [MainActivity]'s main-player
 * state: it has its own [MpvController], its own [MpvController.Listener], its
 * own surface callback and its own generic status text. A secondary failure or
 * playlist change can therefore never reach the main channel, index, recall
 * history or UI callbacks.
 *
 * The secondary mpv instance is created lazily on first use and reused for the
 * activity's lifetime. Closing the inset only stops playback and hides the
 * surface; the native instance stays alive until [release] is called after the
 * main controller has been released.
 */
class SecondStreamCoordinator(
    context: Context,
    private val container: FrameLayout,
    private val surfaceView: SurfaceView,
    private val statusView: TextView,
) {
    private val appContext = context.applicationContext
    private val resources = context.resources

    private var controller: MpvController? = null
    private var startFailed = false
    private var destroyed = false
    private var active = false
    private var playingBeforeLifecycle = false

    private val listener = object : MpvController.Listener {
        override fun onFileLoaded() {
            if (destroyed) return
            statusView.visibility = View.GONE
        }

        override fun onPlaylistChanged() = Unit

        override fun onPlaybackFailed(error: Int) {
            if (destroyed) return
            // Generic text only: never a URL, path or mpv error detail.
            showStatus(R.string.second_stream_unavailable)
        }

        override fun onPlaybackEnded() {
            if (destroyed) return
            showStatus(R.string.second_stream_ended)
        }
    }

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            if (destroyed || !active) return
            controller?.attachSurface(holder.surface)
        }

        override fun surfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int,
        ) {
            if (destroyed || !active) return
            controller?.surfaceSizeChanged(width, height)
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            controller?.detachSurface()
        }
    }

    init {
        // The inset surface sits above the main video surface but below the
        // activity window, so the input layer and all player controls remain
        // above it. Never put it on top of the window.
        //
        // setZOrderOnTop() must not follow this call: it resets the sublayer to
        // the same default the main surface uses, which makes the two surfaces'
        // relative order undefined. Media-overlay already leaves the surface
        // behind the window, which is the "not on top" state we want.
        surfaceView.setZOrderMediaOverlay(true)
        surfaceView.holder.addCallback(surfaceCallback)
    }

    /** True while the inset is open, including while it shows an error. */
    fun isActive(): Boolean = active

    /**
     * Shows the inset and loads [url] into the secondary player.
     *
     * [url] is the canonical playlist entry URL. It is passed straight to mpv
     * and is never logged or rendered.
     */
    fun show(url: String) {
        if (destroyed) return
        active = true
        container.visibility = View.VISIBLE
        applyGeometry()
        showStatus(R.string.second_stream_loading)

        val player = ensureController() ?: run {
            showStatus(R.string.second_stream_unavailable)
            return
        }
        player.load(url)
    }

    /** Shows the inset with a generic unavailable status and no load attempt. */
    fun showUnavailable() {
        if (destroyed) return
        active = true
        container.visibility = View.VISIBLE
        applyGeometry()
        showStatus(R.string.second_stream_unavailable)
    }

    /**
     * Stops the secondary playback and hides the inset, but keeps the native
     * instance for reuse. Safe to call when nothing is open.
     */
    fun close() {
        if (destroyed) return
        active = false
        playingBeforeLifecycle = false
        controller?.stop()
        controller?.detachSurface()
        statusView.visibility = View.GONE
        container.visibility = View.GONE
    }

    /** Pauses the secondary player for an explicit screen change (e.g. URL). */
    fun pause() {
        if (destroyed || !active) return
        playingBeforeLifecycle = false
        controller?.pause()
    }

    /**
     * Pauses for an activity stop and remembers whether the inset was playing,
     * so [resumeAfterLifecycle] can restore only that previous state.
     */
    fun pauseForLifecycle() {
        if (destroyed || !active) return
        val player = controller ?: return
        if (!player.isPaused()) {
            player.pause()
            playingBeforeLifecycle = true
        }
    }

    fun resumeAfterLifecycle() {
        if (destroyed || !active || !playingBeforeLifecycle) return
        playingBeforeLifecycle = false
        controller?.play()
    }

    /**
     * Releases the secondary player. Must be called only after the main
     * controller has been released: the published AAR shares process-global
     * native state, so the main instance is always torn down first.
     */
    fun release() {
        if (destroyed) return
        destroyed = true
        active = false
        playingBeforeLifecycle = false
        container.visibility = View.GONE
        surfaceView.holder.removeCallback(surfaceCallback)
        controller?.detachSurface()
        controller?.release()
        controller = null
    }

    private fun ensureController(): MpvController? {
        if (destroyed) return null
        controller?.let { existing ->
            if (startFailed) return null
            return existing
        }

        val created = MpvController(appContext, listener, PlayerRole.SECONDARY)
        controller = created
        if (!created.start()) {
            // Keep the failed handle: release() will destroy it after main.
            startFailed = true
            return null
        }
        if (surfaceView.holder.surface?.isValid == true) {
            created.attachSurface(surfaceView.holder.surface)
        }
        return created
    }

    private fun showStatus(messageRes: Int) {
        statusView.setText(messageRes)
        statusView.visibility = View.VISIBLE
    }

    private fun applyGeometry() {
        val parent = container.parent as? View
        val screenWidth = parent?.width?.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        val screenHeight = parent?.height?.takeIf { it > 0 }
            ?: resources.displayMetrics.heightPixels
        val frame = SecondStreamGeometry.frame(screenWidth, screenHeight, dp(12))

        val params = (container.layoutParams as? FrameLayout.LayoutParams)
            ?: FrameLayout.LayoutParams(frame.width, frame.height)
        params.width = frame.width
        params.height = frame.height
        params.gravity = Gravity.TOP or Gravity.START
        params.leftMargin = frame.left
        params.topMargin = frame.top
        container.layoutParams = params
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
