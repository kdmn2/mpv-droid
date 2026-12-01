package dev.kdmn.mpvdroid

import android.animation.AnimatorInflater
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import dev.jdtech.mpv.MPVLib
import dev.kdmn.mpvdroid.core.CenterPressTracker
import dev.kdmn.mpvdroid.core.ContextMenuFeature
import dev.kdmn.mpvdroid.core.PlaybackStatus
import dev.kdmn.mpvdroid.core.TimeFormat
import dev.kdmn.mpvdroid.core.TrackChoice
import dev.kdmn.mpvdroid.core.TrackInfo
import dev.kdmn.mpvdroid.core.TrackKind
import dev.kdmn.mpvdroid.core.UrlValidation
import dev.kdmn.mpvdroid.core.UrlValidator
import kotlin.math.roundToInt

class MainActivity : Activity(), MpvController.Listener {

    private enum class Screen { URL, LIST, PLAYER }

    private lateinit var savedUrls: SavedUrlStore
    private lateinit var menuSettings: MenuSettingsStore

    private lateinit var urlScreen: ScrollView
    private lateinit var listScreen: LinearLayout
    private lateinit var playerScreen: FrameLayout
    private lateinit var urlInput: EditText
    private lateinit var urlError: TextView
    private lateinit var openButton: Button
    private lateinit var urlSettingsButton: Button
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

    private lateinit var transportOverlay: LinearLayout
    private lateinit var transportTitle: TextView
    private lateinit var transportPosition: TextView
    private lateinit var transportDuration: TextView
    private lateinit var transportProgress: SeekBar
    private lateinit var playPauseButton: Button
    private lateinit var rewindButton: Button
    private lateinit var forwardButton: Button
    private lateinit var tracksButton: Button
    private lateinit var channelsButton: Button
    private lateinit var settingsButton: Button

    private lateinit var settingsOverlay: FrameLayout
    private lateinit var settingsList: LinearLayout

    private lateinit var diagnosticsOverlay: FrameLayout
    private lateinit var diagnosticsTitle: TextView
    private lateinit var diagnosticsScroll: ScrollView
    private lateinit var diagnosticsList: LinearLayout
    private lateinit var diagnosticsEmpty: TextView

    private lateinit var contextOverlay: FrameLayout
    private lateinit var contextTitle: TextView
    private lateinit var contextList: ListView
    private lateinit var contextAdapter: ArrayAdapter<MenuRow>

    private var controller: MpvController? = null
    private var playerAvailable = false
    private var screen = Screen.URL
    private var channels: List<String> = emptyList()
    private var currentIndex = -1
    private var lastFocusedChannel = 0
    private var currentUrl: String? = null
    private var pausedForLifecycle = false
    private var destroyed = false

    private enum class MenuLevel { MAIN, CATEGORY }

    private enum class SettingsReturn { URL, TRANSPORT, MENU }

    private enum class DiagnosticsMode { STREAM_INFORMATION, STATISTICS }

    private var settingsReturn = SettingsReturn.URL
    private var lastSettingsFocusIndex = 0
    private var diagnosticsMode: DiagnosticsMode? = null
    private var diagnosticRows: List<DiagnosticRow> = emptyList()

    // Async mpv events can arrive after the user left the player. Keep the
    // latest terminal state pending instead of showing it on a hidden screen.
    private var pendingFailureMessage: Int? = null
    private var pendingEnded = false

    private var lastDurationSeconds: Double? = null
    private var lastPositionSeconds: Double? = null
    private var lastSeekable = false

    private class MenuRow(
        private val label: String,
        val action: (() -> Unit)?,
    ) {
        override fun toString(): String = label
    }

    private val uiHandler = Handler(Looper.getMainLooper())
    private val centerTracker = CenterPressTracker()
    private var centerPressActive = false
    private var centerLongTriggered = false

    private val centerLongPress = Runnable {
        if (!centerPressActive || centerLongTriggered) return@Runnable
        centerLongTriggered = true
        centerTracker.longPress()
        showTrackMenu()
    }

    private val transportTicker = object : Runnable {
        override fun run() {
            if (!transportActive()) return
            updateTransport()
            uiHandler.postDelayed(this, TRANSPORT_TICK_MS)
        }
    }

    private val diagnosticsTicker = object : Runnable {
        override fun run() {
            if (!diagnosticsVisible()) return
            // Do not keep reading mpv properties while the user has paused.
            // The ticker stays armed so updates resume if playback resumes.
            val paused = controller?.readPlaybackStatus()?.paused == true
            if (!paused) refreshDiagnostics()
            uiHandler.postDelayed(this, DIAGNOSTICS_TICK_MS)
        }
    }

    private class DiagnosticRow(
        val root: View,
        val label: TextView,
        val value: TextView,
    )

    private var menuLevel = MenuLevel.MAIN
    private var menuTracks: Map<TrackKind, List<TrackInfo>> = emptyMap()
    private var menuSelections: Map<TrackKind, String?> = emptyMap()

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
        menuSettings = MenuSettingsStore(this)
        buildSettingsRows()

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
        urlSettingsButton.setOnClickListener { openSettings(SettingsReturn.URL) }
        retryButton.setOnClickListener { retryCurrent() }
        editButton.setOnClickListener { editUrl() }

        playPauseButton.setOnClickListener {
            controller?.togglePause()
            updateTransport()
        }
        rewindButton.setOnClickListener {
            controller?.seekRelative(-SEEK_STEP_SECONDS)
            updateTransport()
        }
        forwardButton.setOnClickListener {
            controller?.seekRelative(SEEK_STEP_SECONDS)
            updateTransport()
        }
        tracksButton.setOnClickListener { showTrackMenu() }
        channelsButton.setOnClickListener { openChannelsFromPlayer() }
        settingsButton.setOnClickListener { openSettings(SettingsReturn.TRANSPORT) }

        transportProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || !lastSeekable) return
                val duration = lastDurationSeconds ?: return
                transportPosition.text = TimeFormat.clock(progress / SEEK_MAX.toDouble() * duration)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val bar = seekBar ?: return
                val duration = lastDurationSeconds
                val position = lastPositionSeconds
                if (!lastSeekable || duration == null || position == null) {
                    updateTransport()
                    return
                }
                val target = bar.progress / SEEK_MAX.toDouble() * duration
                val delta = (target - position).roundToInt()
                if (delta != 0) controller?.seekRelative(delta)
                updateTransport()
            }
        })

        contextList.setOnItemClickListener { _, _, position, _ ->
            contextAdapter.getItem(position)?.action?.invoke()
        }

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
        urlSettingsButton = findViewById(R.id.urlSettingsButton)
        listHeader = findViewById(R.id.listHeader)
        channelList = findViewById(R.id.channelList)
        emptyMessage = findViewById(R.id.emptyMessage)
        playerInputLayer = findViewById(R.id.playerInputLayer)
        playerOverlay = findViewById(R.id.playerOverlay)
        playerProgress = findViewById(R.id.playerProgress)
        playerMessage = findViewById(R.id.playerMessage)
        retryButton = findViewById(R.id.retryButton)
        editButton = findViewById(R.id.editButton)

        transportOverlay = findViewById(R.id.transportOverlay)
        transportTitle = findViewById(R.id.transportTitle)
        transportPosition = findViewById(R.id.transportPosition)
        transportDuration = findViewById(R.id.transportDuration)
        transportProgress = findViewById(R.id.transportProgress)
        playPauseButton = findViewById(R.id.playPauseButton)
        rewindButton = findViewById(R.id.rewindButton)
        forwardButton = findViewById(R.id.forwardButton)
        tracksButton = findViewById(R.id.tracksButton)
        channelsButton = findViewById(R.id.channelsButton)
        settingsButton = findViewById(R.id.settingsButton)

        settingsOverlay = findViewById(R.id.settingsOverlay)
        settingsList = findViewById(R.id.settingsList)

        diagnosticsOverlay = findViewById(R.id.diagnosticsOverlay)
        diagnosticsTitle = findViewById(R.id.diagnosticsTitle)
        diagnosticsScroll = findViewById(R.id.diagnosticsScroll)
        diagnosticsList = findViewById(R.id.diagnosticsList)
        diagnosticsEmpty = findViewById(R.id.diagnosticsEmpty)

        contextOverlay = findViewById(R.id.contextOverlay)
        contextTitle = findViewById(R.id.contextTitle)
        contextList = findViewById(R.id.contextList)
        contextAdapter = ArrayAdapter(
            this,
            R.layout.item_channel,
            android.R.id.text1,
            mutableListOf(),
        )
        contextList.adapter = contextAdapter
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
        resumeVisibleTickers()
        requestTopmostFocus()
    }

    override fun onStop() {
        // Panels are kept across a lifecycle stop; only their timers stop.
        // They are restored with the correct focus and ticker on resume.
        stopTransportTicker()
        stopDiagnosticsTicker()
        cancelCenterPress()
        val player = controller
        // Audio must not keep playing once the activity is no longer visible.
        if (!isFinishing && player != null && !player.isPaused()) {
            player.pause()
            pausedForLifecycle = true
        }
        super.onStop()
    }

    private fun resumeVisibleTickers() {
        if (transportActive()) startTransportTicker()
        if (diagnosticsVisible() && diagnosticsMode == DiagnosticsMode.STATISTICS) {
            startDiagnosticsTicker()
        }
    }

    override fun onDestroy() {
        destroyed = true
        uiHandler.removeCallbacksAndMessages(null)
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
        if (settingsOverlay.visibility == View.VISIBLE) {
            dismissSettings()
            return
        }
        if (diagnosticsOverlay.visibility == View.VISIBLE) {
            dismissDiagnostics()
            return
        }
        if (screen == Screen.PLAYER) {
            if (contextOverlay.visibility == View.VISIBLE) {
                if (menuLevel == MenuLevel.CATEGORY) {
                    showMenuMain()
                } else {
                    dismissTrackMenu()
                }
                return
            }
            if (transportOverlay.visibility == View.VISIBLE) {
                hideTransport()
                return
            }
        }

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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (screen != Screen.PLAYER) return super.dispatchKeyEvent(event)

        if (isCenterKey(event.keyCode)) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (centerPressActive) {
                        if (event.isLongPress) triggerCenterLongPress()
                        return true
                    }
                    if (canUsePlayerShortcuts()) {
                        beginCenterPress(event.isLongPress)
                        return true
                    }
                }
                KeyEvent.ACTION_UP -> {
                    // Consume the release even if the menu opened while held, so
                    // a long press can never also toggle play/pause.
                    if (centerPressActive) {
                        finishCenterPress()
                        return true
                    }
                }
            }
        }

        if (canUsePlayerShortcuts()) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    // While the transport is open let native focus navigation
                    // move Up from the buttons to the timeline.
                    if (event.action == KeyEvent.ACTION_DOWN &&
                        transportOverlay.visibility != View.VISIBLE
                    ) {
                        showTransport()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        // Let Down move focus from the focused timeline to the
                        // button row instead of hiding the whole transport.
                        val onTimeline = transportOverlay.visibility == View.VISIBLE &&
                            currentFocus === transportProgress
                        if (!onTimeline) {
                            hideTransport()
                            return true
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                -> {
                    // Focused timeline: fixed 10 s seeks instead of the
                    // SeekBar's much larger default key step.
                    if (event.action == KeyEvent.ACTION_DOWN &&
                        transportOverlay.visibility == View.VISIBLE &&
                        currentFocus === transportProgress
                    ) {
                        val direction = if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                        seekFromTimeline(direction * SEEK_STEP_SECONDS)
                        return true
                    }
                }
            }
        }

        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (screen == Screen.PLAYER && canUsePlayerShortcuts()) {
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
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
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun isCenterKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER ||
            keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

    private fun canUsePlayerShortcuts(): Boolean =
        screen == Screen.PLAYER &&
            playerOverlay.visibility != View.VISIBLE &&
            contextOverlay.visibility != View.VISIBLE &&
            settingsOverlay.visibility != View.VISIBLE &&
            diagnosticsOverlay.visibility != View.VISIBLE

    private fun beginCenterPress(platformLongPress: Boolean) {
        centerPressActive = true
        centerLongTriggered = false
        centerTracker.begin()
        uiHandler.removeCallbacks(centerLongPress)
        uiHandler.postDelayed(centerLongPress, ViewConfiguration.getLongPressTimeout().toLong())
        if (platformLongPress) triggerCenterLongPress()
    }

    private fun triggerCenterLongPress() {
        if (!centerPressActive || centerLongTriggered) return
        centerLongTriggered = true
        uiHandler.removeCallbacks(centerLongPress)
        centerTracker.longPress()
        showTrackMenu()
    }

    private fun finishCenterPress() {
        centerPressActive = false
        centerLongTriggered = false
        uiHandler.removeCallbacks(centerLongPress)
        if (centerTracker.release()) handleShortCenter()
    }

    private fun cancelCenterPress() {
        centerPressActive = false
        centerLongTriggered = false
        uiHandler.removeCallbacks(centerLongPress)
        centerTracker.cancel()
    }

    /** Short OK only fires on release, once, and never while held. */
    private fun handleShortCenter() {
        val focused = currentFocus
        when {
            transportOverlay.visibility != View.VISIBLE -> controller?.togglePause()
            focused is Button && focused.isEnabled && isTransportButton(focused) ->
                focused.performClick()
            // The timeline only reacts to Left/Right and touch. A short OK on
            // it must not toggle playback behind the controls.
            focused === transportProgress -> Unit
            else -> controller?.togglePause()
        }
    }

    private fun isTransportButton(view: View): Boolean =
        view == playPauseButton ||
            view == rewindButton ||
            view == forwardButton ||
            view == tracksButton ||
            view == channelsButton ||
            view == settingsButton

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
        clearPendingPlaybackState()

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
                clearPendingPlaybackState()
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
        // Every screen transition drops transport, menus and their timers.
        hidePlayerControls()

        // Leaving the player must not leave audio running behind the URL or
        // list screen.
        if (target != Screen.PLAYER) controller?.pause()

        urlScreen.visibility = if (target == Screen.URL) View.VISIBLE else View.GONE
        listScreen.visibility = if (target == Screen.LIST) View.VISIBLE else View.GONE
        playerScreen.visibility = if (target == Screen.PLAYER) View.VISIBLE else View.GONE

        if (target != Screen.URL) hideKeyboard()

        if (target == Screen.PLAYER) applyPendingPlaybackState()

        when (target) {
            Screen.URL -> focusUrlInput()
            Screen.LIST -> {
                refreshChannels()
                applyChannelsToAdapter()
                channelList.post { restoreListSelection() }
            }
            Screen.PLAYER -> playerInputLayer.post { requestTopmostFocus() }
        }
    }

    /**
     * Sends focus to the topmost layer that is actually visible.
     *
     * Priority mirrors drawing order: player loading/error, Settings,
     * diagnostics, the context menu, the transport, then the screen beneath.
     * Hidden views are never focused.
     */
    private fun requestTopmostFocus() {
        if (destroyed) return
        when {
            screen == Screen.PLAYER && playerOverlay.visibility == View.VISIBLE -> {
                if (retryButton.visibility == View.VISIBLE && retryButton.isEnabled) {
                    retryButton.requestFocus()
                } else {
                    playerInputLayer.requestFocus()
                }
            }
            settingsOverlay.visibility == View.VISIBLE -> focusSettingsRow()
            diagnosticsOverlay.visibility == View.VISIBLE -> diagnosticsScroll.requestFocus()
            contextOverlay.visibility == View.VISIBLE -> contextList.requestFocus()
            transportOverlay.visibility == View.VISIBLE -> focusTransportControl()
            else -> when (screen) {
                Screen.URL -> focusUrlInput()
                Screen.LIST -> restoreListSelection()
                Screen.PLAYER -> playerInputLayer.requestFocus()
            }
        }
    }

    private fun focusSettingsRow() {
        val count = settingsList.childCount
        if (count == 0) {
            settingsOverlay.requestFocus()
            return
        }
        val index = lastSettingsFocusIndex.coerceIn(0, count - 1)
        settingsList.getChildAt(index)?.requestFocus()
    }

    private fun focusTransportControl() {
        val focused = currentFocus
        if (focused != null &&
            focused.isShown &&
            focused.isEnabled &&
            (isTransportButton(focused) || focused === transportProgress)
        ) {
            focused.requestFocus()
        } else {
            playPauseButton.requestFocus()
        }
    }

    private fun focusUrlInput() {
        urlInput.post {
            if (destroyed || screen != Screen.URL) return@post
            urlInput.requestFocus()
            urlInput.setSelection(urlInput.text.length)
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
        clearPendingPlaybackState()
        hidePlayerControls()
        playerProgress.visibility = View.VISIBLE
        playerMessage.setText(messageRes)
        retryButton.visibility = View.GONE
        editButton.visibility = View.GONE
        playerOverlay.visibility = View.VISIBLE
        requestTopmostFocus()
    }

    private fun showPlayerFailure(messageRes: Int) {
        clearPendingPlaybackState()
        hidePlayerControls()
        playerProgress.visibility = View.GONE
        playerMessage.setText(messageRes)
        retryButton.setText(R.string.retry)
        retryButton.visibility = View.VISIBLE
        editButton.visibility = View.VISIBLE
        playerOverlay.visibility = View.VISIBLE
        requestTopmostFocus()
    }

    private fun showPlayerEnded() {
        clearPendingPlaybackState()
        hidePlayerControls()
        playerProgress.visibility = View.GONE
        playerMessage.setText(R.string.playback_ended)
        retryButton.setText(R.string.replay)
        retryButton.visibility = View.VISIBLE
        editButton.visibility = View.VISIBLE
        playerOverlay.visibility = View.VISIBLE
        requestTopmostFocus()
    }

    private fun hidePlayerOverlay() {
        playerOverlay.visibility = View.GONE
        // Never steal focus from an open menu, Settings, diagnostics or the
        // transport; only route focus when the player layer is on top.
        if (screen == Screen.PLAYER) requestTopmostFocus()
    }

    // --- Native transport and track menu -----------------------------------

    private fun transportActive(): Boolean =
        !destroyed &&
            screen == Screen.PLAYER &&
            transportOverlay.visibility == View.VISIBLE &&
            playerOverlay.visibility != View.VISIBLE

    private fun showTransport() {
        if (destroyed || screen != Screen.PLAYER) return
        if (playerOverlay.visibility == View.VISIBLE) return
        if (contextOverlay.visibility == View.VISIBLE) return
        if (settingsOverlay.visibility == View.VISIBLE) return
        if (diagnosticsOverlay.visibility == View.VISIBLE) return
        transportOverlay.visibility = View.VISIBLE
        startTransportTicker()
        playPauseButton.post {
            if (!destroyed && transportOverlay.visibility == View.VISIBLE) {
                playPauseButton.requestFocus()
            }
        }
    }

    private fun hideTransport() {
        stopTransportTicker()
        transportOverlay.visibility = View.GONE
        requestTopmostFocus()
    }

    private fun startTransportTicker() {
        uiHandler.removeCallbacks(transportTicker)
        uiHandler.post(transportTicker)
    }

    private fun stopTransportTicker() {
        uiHandler.removeCallbacks(transportTicker)
    }

    private fun updateTransport() {
        if (!transportActive()) return
        val status = controller?.readPlaybackStatus() ?: PlaybackStatus()
        val title = channels.getOrNull(currentIndex)
            ?: getString(R.string.transport_title_default)
        if (transportTitle.text != title) transportTitle.text = title

        transportPosition.text = TimeFormat.clock(status.positionSeconds)
        transportDuration.text = TimeFormat.clock(status.durationSeconds)
        updatePlayPause(status.paused)

        val duration = status.durationSeconds
        val durationKnown = duration != null && duration.isFinite() && duration > 0.0
        val position = status.positionSeconds
        val positionKnown = position != null && position.isFinite()

        lastDurationSeconds = if (durationKnown) duration else null
        lastPositionSeconds = if (positionKnown) position else null
        lastSeekable = status.seekable && durationKnown

        rewindButton.isEnabled = lastSeekable
        forwardButton.isEnabled = lastSeekable
        // Keep the timeline visible and focusable even when mpv cannot seek it;
        // seek attempts are no-ops. The time labels already show --:-- for an
        // unknown duration; no LIVE label is invented for live streams.
        transportProgress.isEnabled = true
        if (durationKnown && positionKnown) {
            val total = duration ?: return
            val current = position ?: return
            val fraction = (current / total).coerceIn(0.0, 1.0)
            transportProgress.progress = (fraction * SEEK_MAX).roundToInt()
        } else {
            transportProgress.progress = 0
        }
        transportProgress.contentDescription = getString(
            R.string.transport_seek_description,
            transportPosition.text,
            transportDuration.text,
        )
    }

    private fun updatePlayPause(paused: Boolean) {
        playPauseButton.setText(
            if (paused) R.string.transport_play else R.string.transport_pause,
        )
        playPauseButton.setCompoundDrawablesWithIntrinsicBounds(
            0,
            if (paused) R.drawable.ic_play else R.drawable.ic_pause,
            0,
            0,
        )
        playPauseButton.contentDescription = getString(
            if (paused) R.string.transport_play_description
            else R.string.transport_pause_description,
        )
    }

    /** The fixed ±10 s timeline step; seeking stays no-op when unseekable. */
    private fun seekFromTimeline(deltaSeconds: Int) {
        if (!lastSeekable) return
        controller?.seekRelative(deltaSeconds)
        updateTransport()
    }

    private fun openChannelsFromPlayer() {
        if (destroyed || screen != Screen.PLAYER) return
        if (channels.isEmpty()) refreshChannels()
        hidePlayerControls()
        showScreen(Screen.LIST)
    }

    private fun showTrackMenu() {
        if (destroyed || screen != Screen.PLAYER) return
        // Loading and error states always win; no shortcut may open behind them.
        if (playerOverlay.visibility == View.VISIBLE) return
        if (settingsOverlay.visibility == View.VISIBLE) return
        if (diagnosticsOverlay.visibility == View.VISIBLE) return
        refreshMenuTracks()
        menuLevel = MenuLevel.MAIN
        contextOverlay.visibility = View.VISIBLE
        showMenuMain()
    }

    private fun hideContextMenu() {
        contextOverlay.visibility = View.GONE
        menuLevel = MenuLevel.MAIN
    }

    private fun dismissTrackMenu() {
        hideContextMenu()
        requestTopmostFocus()
    }

    private fun refreshMenuTracks() {
        val tracks = controller?.readTracks().orEmpty()
        menuTracks = TrackKind.entries.associateWith { kind ->
            tracks.filter { it.kind == kind }
        }
        menuSelections = TrackKind.entries.associateWith { kind ->
            controller?.readTrackSelection(kind)
        }
    }

    private fun showMenuMain(selection: Int = 0) {
        menuLevel = MenuLevel.MAIN
        contextTitle.setText(R.string.menu_title)
        populateMenu(mainMenuRows(), selection)
    }

    private fun showMenuCategory(kind: TrackKind) {
        menuLevel = MenuLevel.CATEGORY
        contextTitle.setText(categoryTitleRes(kind))
        populateMenu(categoryMenuRows(kind), selectedCategoryIndex(kind))
    }

    private fun mainMenuRows(): List<MenuRow> {
        val visible = menuSettings.visibleFeatures().toSet()
        val rows = ArrayList<MenuRow>(visible.size + 1)
        for (kind in menuKindOrder()) {
            if (kind.contextMenuFeature !in visible) continue
            val title = getString(categoryTitleRes(kind))
            rows.add(
                MenuRow(getString(R.string.menu_row_format, title, selectionLabel(kind))) {
                    showMenuCategory(kind)
                },
            )
        }
        if (ContextMenuFeature.CHANNELS in visible) {
            val channelValue = if (channels.isEmpty()) {
                getString(R.string.menu_channel_none)
            } else {
                getString(R.string.menu_channel_count, channels.size)
            }
            rows.add(
                MenuRow(
                    getString(
                        R.string.menu_row_format,
                        getString(R.string.menu_channels),
                        channelValue,
                    ),
                ) { openChannelsFromPlayer() },
            )
        }
        if (ContextMenuFeature.STREAM_INFORMATION in visible) {
            rows.add(
                MenuRow(getString(R.string.menu_stream_information)) {
                    showDiagnostics(DiagnosticsMode.STREAM_INFORMATION)
                },
            )
        }
        if (ContextMenuFeature.STATISTICS in visible) {
            rows.add(
                MenuRow(getString(R.string.menu_statistics)) {
                    showDiagnostics(DiagnosticsMode.STATISTICS)
                },
            )
        }
        // Settings is never filtered: it is the way back to hidden entries.
        rows.add(
            MenuRow(getString(R.string.menu_settings)) {
                openSettings(SettingsReturn.MENU)
            },
        )
        return rows
    }

    private fun categoryMenuRows(kind: TrackKind): List<MenuRow> {
        val rows = ArrayList<MenuRow>()
        val value = currentMenuValue(kind)
        val selectedId = value?.toIntOrNull()

        rows.add(
            MenuRow(marked(getString(R.string.menu_off), value == "no")) {
                chooseTrack(kind, TrackChoice.Off)
            },
        )
        rows.add(
            MenuRow(
                marked(
                    getString(R.string.menu_auto),
                    value == null || value.isEmpty() || value == "auto",
                ),
            ) { chooseTrack(kind, TrackChoice.Auto) },
        )

        val tracks = menuTracks[kind].orEmpty()
        if (tracks.isEmpty()) {
            rows.add(MenuRow(getString(R.string.menu_no_tracks), null))
        } else {
            for (track in tracks) {
                rows.add(
                    MenuRow(marked(track.label, selectedId == track.id)) {
                        chooseTrack(kind, TrackChoice.Track(track.id))
                    },
                )
            }
        }
        return rows
    }

    private fun selectedCategoryIndex(kind: TrackKind): Int {
        val value = currentMenuValue(kind)
        if (value == "no") return 0
        if (value == null || value.isEmpty() || value == "auto") return 1
        val id = value.toIntOrNull() ?: return 0
        val trackIndex = menuTracks[kind].orEmpty().indexOfFirst { it.id == id }
        return if (trackIndex >= 0) trackIndex + 2 else 0
    }

    private fun currentMenuValue(kind: TrackKind): String? =
        menuSelections[kind]?.trim()?.lowercase()

    private fun selectionLabel(kind: TrackKind): String {
        val value = currentMenuValue(kind)
        val id = value?.toIntOrNull()
        return when {
            value == "no" -> getString(R.string.menu_off)
            value == null || value.isEmpty() || value == "auto" ->
                getString(R.string.menu_auto)
            id != null ->
                menuTracks[kind].orEmpty().firstOrNull { it.id == id }?.label
                    ?: "${kind.displayName} $id"
            else -> getString(R.string.menu_auto)
        }
    }

    private fun marked(label: String, selected: Boolean): String =
        if (selected) getString(R.string.menu_selected_format, label) else label

    private fun chooseTrack(kind: TrackKind, choice: TrackChoice) {
        if (controller?.selectTrack(kind, choice.propertyValue) == true) {
            menuSelections = menuSelections + (kind to choice.propertyValue)
        }
        showMenuMain()
    }

    private fun populateMenu(rows: List<MenuRow>, selection: Int) {
        val target = selection.coerceIn(0, maxOf(rows.lastIndex, 0))
        contextAdapter.setNotifyOnChange(false)
        contextAdapter.clear()
        contextAdapter.addAll(rows)
        contextAdapter.notifyDataSetChanged()
        contextAdapter.setNotifyOnChange(true)
        contextList.setSelection(target)
        contextList.post {
            if (destroyed || contextOverlay.visibility != View.VISIBLE) return@post
            contextList.requestFocus()
            contextList.setSelection(target)
        }
    }

    private fun menuKindOrder(): List<TrackKind> =
        listOf(TrackKind.AUDIO, TrackKind.SUBTITLE, TrackKind.VIDEO)

    private val TrackKind.contextMenuFeature: ContextMenuFeature
        get() = when (this) {
            TrackKind.AUDIO -> ContextMenuFeature.AUDIO
            TrackKind.SUBTITLE -> ContextMenuFeature.SUBTITLES
            TrackKind.VIDEO -> ContextMenuFeature.VIDEO
        }

    private fun categoryTitleRes(kind: TrackKind): Int = when (kind) {
        TrackKind.AUDIO -> R.string.menu_audio
        TrackKind.SUBTITLE -> R.string.menu_subtitles
        TrackKind.VIDEO -> R.string.menu_video
    }

    /** Drops every player control and every timer owned by this layer. */
    private fun hidePlayerControls() {
        stopTransportTicker()
        hideContextMenu()
        dismissSettings(restoreFocus = false)
        dismissDiagnostics(restoreFocus = false)
        transportOverlay.visibility = View.GONE
        cancelCenterPress()
    }

    // --- Settings and diagnostics windows ----------------------------------

    private fun buildSettingsRows() {
        settingsList.removeAllViews()
        ContextMenuFeature.entries.forEachIndexed { index, feature ->
            val checkBox = CheckBox(this).apply {
                text = getString(featureLabelRes(feature))
                isChecked = menuSettings.isVisible(feature)
                background = getDrawable(R.drawable.settings_row_background)
                buttonTintList = ColorStateList.valueOf(getColor(R.color.accent))
                setTextColor(getColor(R.color.text))
                textSize = 19f
                gravity = android.view.Gravity.CENTER_VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                minHeight = dp(64)
                setPadding(dp(18), dp(8), dp(18), dp(8))
                stateListAnimator = AnimatorInflater.loadStateListAnimator(
                    this@MainActivity,
                    R.animator.transport_button_focus,
                )
                setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) lastSettingsFocusIndex = index
                }
            }
            var listener: CompoundButton.OnCheckedChangeListener? = null
            listener = CompoundButton.OnCheckedChangeListener { button, checked ->
                if (!menuSettings.setVisible(feature, checked)) {
                    // Keep the row honest if the preference write failed and
                    // tell the user instead of silently undoing the toggle.
                    button.setOnCheckedChangeListener(null)
                    button.isChecked = !checked
                    button.setOnCheckedChangeListener(listener)
                    Toast.makeText(
                        this@MainActivity,
                        R.string.settings_save_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            checkBox.setOnCheckedChangeListener(listener)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            params.bottomMargin = dp(6)
            settingsList.addView(checkBox, params)
        }
    }

    private fun featureLabelRes(feature: ContextMenuFeature): Int = when (feature) {
        ContextMenuFeature.AUDIO -> R.string.menu_audio
        ContextMenuFeature.SUBTITLES -> R.string.menu_subtitles
        ContextMenuFeature.VIDEO -> R.string.menu_video
        ContextMenuFeature.CHANNELS -> R.string.menu_channels
        ContextMenuFeature.STREAM_INFORMATION -> R.string.menu_stream_information
        ContextMenuFeature.STATISTICS -> R.string.menu_statistics
    }

    private fun openSettings(returnTo: SettingsReturn) {
        if (destroyed || settingsOverlay.visibility == View.VISIBLE) return
        if (diagnosticsOverlay.visibility == View.VISIBLE) return
        settingsReturn = returnTo
        cancelCenterPress()
        hideKeyboard()
        settingsOverlay.visibility = View.VISIBLE
        settingsOverlay.post {
            if (destroyed || settingsOverlay.visibility != View.VISIBLE) return@post
            requestTopmostFocus()
        }
    }

    private fun dismissSettings(restoreFocus: Boolean = true) {
        settingsOverlay.visibility = View.GONE
        if (!restoreFocus || destroyed) return

        when {
            settingsReturn == SettingsReturn.MENU && contextOverlay.visibility == View.VISIBLE -> {
                // Toggles may have removed rows, so rebuild and land on the
                // always-present Settings row rather than a stale position.
                showMenuMain(selection = mainMenuRows().lastIndex.coerceAtLeast(0))
            }
            settingsReturn == SettingsReturn.TRANSPORT &&
                transportOverlay.visibility == View.VISIBLE -> {
                settingsButton.requestFocus()
            }
            screen == Screen.URL -> urlSettingsButton.requestFocus()
            else -> requestTopmostFocus()
        }
    }

    private fun showDiagnostics(mode: DiagnosticsMode) {
        if (destroyed || screen != Screen.PLAYER) return
        if (playerOverlay.visibility == View.VISIBLE) return
        if (settingsOverlay.visibility == View.VISIBLE) return

        diagnosticsMode = mode
        diagnosticsTitle.setText(
            if (mode == DiagnosticsMode.STREAM_INFORMATION) {
                R.string.diagnostics_stream_title
            } else {
                R.string.diagnostics_statistics_title
            },
        )
        diagnosticsOverlay.visibility = View.VISIBLE
        refreshDiagnostics()
        if (mode == DiagnosticsMode.STATISTICS) startDiagnosticsTicker() else stopDiagnosticsTicker()
        diagnosticsScroll.post {
            if (destroyed || diagnosticsOverlay.visibility != View.VISIBLE) return@post
            diagnosticsScroll.requestFocus()
        }
    }

    private fun dismissDiagnostics(restoreFocus: Boolean = true) {
        stopDiagnosticsTicker()
        diagnosticsOverlay.visibility = View.GONE
        diagnosticsMode = null
        if (!restoreFocus || destroyed) return
        requestTopmostFocus()
    }

    private fun refreshDiagnostics() {
        if (!diagnosticsVisible()) return
        val diagnostics = try {
            controller?.readDiagnostics()
        } catch (_: Throwable) {
            null
        } ?: return

        val items = when (diagnosticsMode) {
            DiagnosticsMode.STREAM_INFORMATION -> diagnostics.stream
            DiagnosticsMode.STATISTICS -> diagnostics.statistics
            null -> return
        }

        val rows = ensureDiagnosticRows(items.size)
        items.forEachIndexed { index, item ->
            rows[index].label.text = item.label
            rows[index].value.text = item.value
        }
        diagnosticsEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        diagnosticsList.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun ensureDiagnosticRows(count: Int): List<DiagnosticRow> {
        val rows = diagnosticRows.toMutableList()
        while (rows.size < count) {
            val root = layoutInflater.inflate(R.layout.item_diagnostic, diagnosticsList, false)
            diagnosticsList.addView(root)
            rows.add(
                DiagnosticRow(
                    root = root,
                    label = root.findViewById(R.id.diagnosticLabel),
                    value = root.findViewById(R.id.diagnosticValue),
                ),
            )
        }
        while (rows.size > count) {
            val row = rows.removeAt(rows.lastIndex)
            diagnosticsList.removeView(row.root)
        }
        diagnosticRows = rows
        return rows
    }

    private fun diagnosticsVisible(): Boolean =
        !destroyed &&
            screen == Screen.PLAYER &&
            diagnosticsOverlay.visibility == View.VISIBLE

    private fun startDiagnosticsTicker() {
        uiHandler.removeCallbacks(diagnosticsTicker)
        uiHandler.post(diagnosticsTicker)
    }

    private fun stopDiagnosticsTicker() {
        uiHandler.removeCallbacks(diagnosticsTicker)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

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
            handlePlayerFailure(R.string.channels_empty)
            return
        }
        clearPendingPlaybackState()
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
        handlePlayerFailure(message)
    }

    override fun onPlaybackEnded() {
        if (destroyed) return
        handlePlayerEnded()
    }

    /**
     * A terminal mpv event belongs to the player layer. If the user is
     * elsewhere, keep it pending and announce it on the current screen instead
     * of manipulating the hidden player or stealing focus.
     */
    private fun handlePlayerFailure(messageRes: Int) {
        if (screen == Screen.PLAYER) {
            showPlayerFailure(messageRes)
            return
        }
        pendingFailureMessage = messageRes
        pendingEnded = false
        if (screen == Screen.URL) {
            urlError.setText(messageRes)
            urlError.visibility = View.VISIBLE
        } else {
            Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
        }
    }

    private fun handlePlayerEnded() {
        if (screen == Screen.PLAYER) {
            showPlayerEnded()
            return
        }
        if (pendingFailureMessage == null) pendingEnded = true
        Toast.makeText(this, R.string.playback_ended, Toast.LENGTH_SHORT).show()
    }

    private fun clearPendingPlaybackState() {
        pendingFailureMessage = null
        pendingEnded = false
    }

    /** Called only after the player screen is visible again. */
    private fun applyPendingPlaybackState() {
        val failure = pendingFailureMessage
        if (failure != null) {
            showPlayerFailure(failure)
            return
        }
        if (pendingEnded) showPlayerEnded()
    }

    private companion object {
        const val SEEK_STEP_SECONDS = 10
        const val SEEK_MAX = 1000
        const val TRANSPORT_TICK_MS = 500L
        const val DIAGNOSTICS_TICK_MS = 1000L
    }
}
