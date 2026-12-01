package dev.kdmn.mpvdroid

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import dev.jdtech.mpv.MPVLib
import dev.kdmn.mpvdroid.core.UrlValidation
import dev.kdmn.mpvdroid.core.UrlValidator

class MainActivity : Activity(), MpvController.Listener {

    private enum class Screen { URL, LIST, PLAYER }

    private lateinit var savedUrls: SavedUrlStore

    private lateinit var urlScreen: ScrollView
    private lateinit var listScreen: LinearLayout
    private lateinit var playerScreen: FrameLayout
    private lateinit var urlInput: EditText
    private lateinit var urlError: TextView
    private lateinit var openButton: Button
    private lateinit var listHeader: TextView
    private lateinit var channelList: ListView
    private lateinit var emptyMessage: TextView
    private lateinit var playerInputLayer: View
    private lateinit var playerOverlay: FrameLayout
    private lateinit var playerProgress: ProgressBar
    private lateinit var playerMessage: TextView
    private lateinit var retryButton: Button
    private lateinit var editButton: Button
    private lateinit var channelAdapter: ArrayAdapter<String>

    private var controller: MpvController? = null
    private var playerAvailable = false
    private var screen = Screen.URL
    private var channels: List<String> = emptyList()
    private var currentIndex = -1
    private var lastFocusedChannel = 0
    private var currentUrl: String? = null
    private var pausedForLifecycle = false
    private var destroyed = false

    private val backCallback: OnBackInvokedCallback? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            OnBackInvokedCallback { handleBack() }
        } else {
            null
        }

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            controller?.attachSurface(holder.surface)
        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            controller?.surfaceSizeChanged(width, height)
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            controller?.detachSurface()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        savedUrls = SavedUrlStore(this)

        channelAdapter = ArrayAdapter(
            this,
            R.layout.item_channel,
            android.R.id.text1,
            mutableListOf(),
        )
        channelList.adapter = channelAdapter
        channelList.setOnItemClickListener { _, _, position, _ -> selectChannel(position) }
        channelList.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                if (position >= 0) lastFocusedChannel = position
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        })

        urlInput.setText(savedUrls.load())
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                openUrl()
                true
            } else {
                false
            }
        }

        openButton.setOnClickListener { openUrl() }
        retryButton.setOnClickListener { retryCurrent() }
        editButton.setOnClickListener { editUrl() }

        controller = MpvController(applicationContext, this)
        playerAvailable = controller?.start() == true
        if (!playerAvailable) {
            showUrlError(R.string.url_error_player)
            openButton.isEnabled = false
        }

        listenToSurfaceIfAvailable()
        showScreen(Screen.URL)
        registerBackCallback()
    }

    private fun registerBackCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    it,
                )
            }
        }
    }

    private fun unregisterBackCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
    }

    private fun bindViews() {
        urlScreen = findViewById(R.id.urlScreen)
        listScreen = findViewById(R.id.listScreen)
        playerScreen = findViewById(R.id.playerScreen)
        urlInput = findViewById(R.id.urlInput)
        urlError = findViewById(R.id.urlError)
        openButton = findViewById(R.id.openButton)
        listHeader = findViewById(R.id.listHeader)
        channelList = findViewById(R.id.channelList)
        emptyMessage = findViewById(R.id.emptyMessage)
        playerInputLayer = findViewById(R.id.playerInputLayer)
        playerOverlay = findViewById(R.id.playerOverlay)
        playerProgress = findViewById(R.id.playerProgress)
        playerMessage = findViewById(R.id.playerMessage)
        retryButton = findViewById(R.id.retryButton)
        editButton = findViewById(R.id.editButton)
    }

    private fun listenToSurfaceIfAvailable() {
        val surfaceView = findViewById<SurfaceView>(R.id.surfaceView)
        surfaceView.holder.addCallback(surfaceCallback)
    }

    override fun onStart() {
        super.onStart()
        if (pausedForLifecycle) {
            pausedForLifecycle = false
            // Only resume if the player is the visible screen; returning to the
            // URL screen must never start audio in the background.
            if (screen == Screen.PLAYER) controller?.play()
        }
    }

    override fun onResume() {
        super.onResume()
        focusCurrentScreen()
    }

    override fun onStop() {
        val player = controller
        // Audio must not keep playing once the activity is no longer visible.
        if (!isFinishing && player != null && !player.isPaused()) {
            player.pause()
            pausedForLifecycle = true
        }
        super.onStop()
    }

    override fun onDestroy() {
        destroyed = true
        unregisterBackCallback()
        findViewById<SurfaceView>(R.id.surfaceView).holder.removeCallback(surfaceCallback)
        controller?.release()
        controller = null
        super.onDestroy()
    }

    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        handleBack()
    }

    /** Single Back behaviour for both the API 33+ dispatcher and older APIs. */
    private fun handleBack() {
        when (screen) {
            Screen.PLAYER -> {
                controller?.pause()
                // With a single stream there is no meaningful channel list.
                showScreen(if (channels.isEmpty()) Screen.URL else Screen.LIST)
            }
            Screen.LIST -> showScreen(Screen.URL)
            Screen.URL -> finish()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (screen == Screen.PLAYER && playerOverlay.visibility != View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                -> {
                    controller?.togglePause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    controller?.pause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    controller?.play()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    controller?.seekRelative(-10)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    controller?.seekRelative(10)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun openUrl() {
        if (!playerAvailable) {
            showUrlError(R.string.url_error_player)
            return
        }

        when (val validation = UrlValidator.validate(urlInput.text?.toString().orEmpty())) {
            is UrlValidation.Valid -> {
                urlError.visibility = View.GONE
                if (!savedUrls.save(validation.url)) {
                    showUrlError(R.string.url_error_save)
                    return
                }
                currentUrl = validation.url
                startPlayback(validation.url)
            }
            UrlValidation.Empty -> showUrlError(R.string.url_error_empty)
            UrlValidation.UnsupportedScheme -> showUrlError(R.string.url_error_scheme)
            UrlValidation.MissingHost -> showUrlError(R.string.url_error_host)
        }
    }

    private fun startPlayback(url: String) {
        currentUrl = url
        channels = emptyList()
        currentIndex = -1
        lastFocusedChannel = 0

        showScreen(Screen.PLAYER)
        showPlayerLoading(R.string.loading_stream)
        controller?.load(url)
    }

    private fun retryCurrent() {
        val url = currentUrl
        if (url == null) {
            showScreen(Screen.URL)
            focusUrlInput()
            return
        }
        startPlayback(url)
    }

    private fun editUrl() {
        controller?.pause()
        showScreen(Screen.URL)
        focusUrlInput()
    }

    private fun selectChannel(position: Int) {
        val player = controller ?: return
        if (position !in channels.indices) return

        when (player.selectChannel(position)) {
            MpvController.SelectionResult.UNAVAILABLE -> {
                showScreen(Screen.LIST)
            }
            MpvController.SelectionResult.ALREADY_CURRENT -> {
                currentIndex = position
                lastFocusedChannel = position
                showScreen(Screen.PLAYER)
                hidePlayerOverlay()
            }
            MpvController.SelectionResult.STARTED -> {
                currentIndex = position
                lastFocusedChannel = position
                showScreen(Screen.PLAYER)
                showPlayerLoading(R.string.loading_channel)
            }
        }
    }

    private fun showScreen(target: Screen) {
        if (destroyed) return
        screen = target

        // Leaving the player must not leave audio running behind the URL or
        // list screen.
        if (target != Screen.PLAYER) controller?.pause()

        urlScreen.visibility = if (target == Screen.URL) View.VISIBLE else View.GONE
        listScreen.visibility = if (target == Screen.LIST) View.VISIBLE else View.GONE
        playerScreen.visibility = if (target == Screen.PLAYER) View.VISIBLE else View.GONE

        if (target != Screen.URL) hideKeyboard()

        when (target) {
            Screen.URL -> focusUrlInput()
            Screen.LIST -> {
                refreshChannels()
                applyChannelsToAdapter()
                channelList.post { restoreListSelection() }
            }
            Screen.PLAYER -> playerInputLayer.post { focusPlayer() }
        }
    }

    private fun focusCurrentScreen() {
        when (screen) {
            Screen.URL -> focusUrlInput()
            Screen.LIST -> {
                if (channels.isEmpty()) {
                    emptyMessage.post { emptyMessage.requestFocus() }
                } else {
                    channelList.post { restoreListSelection() }
                }
            }
            Screen.PLAYER -> focusPlayer()
        }
    }

    private fun focusUrlInput() {
        urlInput.post {
            if (destroyed || screen != Screen.URL) return@post
            urlInput.requestFocus()
            urlInput.setSelection(urlInput.text.length)
        }
    }

    private fun focusPlayer() {
        if (destroyed || screen != Screen.PLAYER) return
        if (playerOverlay.visibility == View.VISIBLE && retryButton.visibility == View.VISIBLE) {
            retryButton.requestFocus()
        } else {
            playerInputLayer.requestFocus()
        }
    }

    private fun restoreListSelection() {
        if (channels.isEmpty()) {
            emptyMessage.requestFocus()
            return
        }

        val target = when {
            currentIndex in channels.indices -> currentIndex
            else -> lastFocusedChannel.coerceIn(0, channels.lastIndex)
        }
        lastFocusedChannel = target
        channelList.setItemChecked(target, true)
        channelList.setSelection(target)
        channelList.requestFocus()
    }

    private fun refreshChannels() {
        val snapshot = controller?.readPlaylist() ?: return
        channels = snapshot.labels
        currentIndex = snapshot.currentIndex

        if (screen == Screen.LIST) {
            applyChannelsToAdapter()
            restoreListSelection()
        }
    }

    private fun applyChannelsToAdapter() {
        listHeader.text = if (channels.isEmpty()) {
            getString(R.string.channels_header)
        } else {
            getString(R.string.channels_header_count, channels.size)
        }

        channelList.visibility = if (channels.isEmpty()) View.GONE else View.VISIBLE
        emptyMessage.visibility = if (channels.isEmpty()) View.VISIBLE else View.GONE

        channelAdapter.setNotifyOnChange(false)
        channelAdapter.clear()
        channelAdapter.addAll(channels)
        channelAdapter.notifyDataSetChanged()
        channelAdapter.setNotifyOnChange(true)
    }

    private fun showPlayerLoading(messageRes: Int) {
        playerProgress.visibility = View.VISIBLE
        playerMessage.setText(messageRes)
        retryButton.visibility = View.GONE
        editButton.visibility = View.GONE
        playerOverlay.visibility = View.VISIBLE
        focusPlayer()
    }

    private fun showPlayerFailure(messageRes: Int) {
        playerProgress.visibility = View.GONE
        playerMessage.setText(messageRes)
        retryButton.setText(R.string.retry)
        retryButton.visibility = View.VISIBLE
        editButton.visibility = View.VISIBLE
        playerOverlay.visibility = View.VISIBLE
        focusPlayer()
    }

    private fun showPlayerEnded() {
        playerProgress.visibility = View.GONE
        playerMessage.setText(R.string.playback_ended)
        retryButton.setText(R.string.replay)
        retryButton.visibility = View.VISIBLE
        editButton.visibility = View.VISIBLE
        playerOverlay.visibility = View.VISIBLE
        focusPlayer()
    }

    private fun hidePlayerOverlay() {
        playerOverlay.visibility = View.GONE
        if (screen == Screen.PLAYER) playerInputLayer.requestFocus()
    }

    private fun showUrlError(messageRes: Int) {
        urlError.setText(messageRes)
        urlError.visibility = View.VISIBLE
        focusUrlInput()
    }

    private fun hideKeyboard() {
        val inputMethodManager = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        inputMethodManager?.hideSoftInputFromWindow(urlInput.windowToken, 0)
    }

    override fun onFileLoaded() {
        if (destroyed) return
        refreshChannels()

        // playlist-count == 0 means mpv did not produce anything playable.
        // Keep the overlay up so the user sees the empty/error state.
        if (channels.isEmpty()) {
            showPlayerFailure(R.string.channels_empty)
            return
        }
        hidePlayerOverlay()
    }

    override fun onPlaylistChanged() {
        if (destroyed) return
        refreshChannels()
    }

    override fun onPlaybackFailed(error: Int) {
        if (destroyed) return
        val message = when (error) {
            MPVLib.MpvError.MPV_ERROR_LOADING_FAILED,
            MPVLib.MpvError.MPV_ERROR_UNKNOWN_FORMAT,
            MPVLib.MpvError.MPV_ERROR_NOTHING_TO_PLAY,
            MPVLib.MpvError.MPV_ERROR_UNSUPPORTED,
            -> R.string.source_failed
            else -> R.string.playback_failed
        }
        showPlayerFailure(message)
    }

    override fun onPlaybackEnded() {
        if (destroyed) return
        showPlayerEnded()
    }
}