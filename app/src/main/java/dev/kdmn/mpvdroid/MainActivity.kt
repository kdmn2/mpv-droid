package dev.kdmn.mpvdroid

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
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
import dev.kdmn.mpvdroid.core.CenterPressTracker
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

    private lateinit var transportOverlay: LinearLayout
    private lateinit var transportPosition: TextView
    private lateinit var transportDuration: TextView
    private lateinit var transportProgress: ProgressBar
    private lateinit var playPauseButton: Button
    private lateinit var rewindButton: Button
    private lateinit var forwardButton: Button
    private lateinit var tracksButton: Button
    private lateinit var channelsButton: Button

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
        transportPosition = findViewById(R.id.transportPosition)
        transportDuration = findViewById(R.id.transportDuration)
        transportProgress = findViewById(R.id.transportProgress)
        playPauseButton = findViewById(R.id.playPauseButton)
        rewindButton = findViewById(R.id.rewindButton)
        forwardButton = findViewById(R.id.forwardButton)
        tracksButton = findViewById(R.id.tracksButton)
        channelsButton = findViewById(R.id.channelsButton)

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
        focusCurrentScreen()
    }

    override fun onStop() {
        hidePlayerControls()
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
                    if (event.action == KeyEvent.ACTION_DOWN) showTransport()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN) hideTransport()
                    return true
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
            contextOverlay.visibility != View.VISIBLE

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
        if (transportOverlay.visibility == View.VISIBLE &&
            focused is Button &&
            focused.isEnabled &&
            isTransportButton(focused)
        ) {
            focused.performClick()
        } else {
            controller?.togglePause()
        }
    }

    private fun isTransportButton(view: View): Boolean =
        view == playPauseButton ||
            view == rewindButton ||
            view == forwardButton ||
            view == tracksButton ||
            view == channelsButton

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
        // Every screen transition drops transport, menus and their timers.
        hidePlayerControls()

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
            Screen.PLAYER -> restorePlayerFocus()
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

    private fun restorePlayerFocus() {
        if (destroyed || screen != Screen.PLAYER) return
        when {
            contextOverlay.visibility == View.VISIBLE -> contextList.requestFocus()
            transportOverlay.visibility == View.VISIBLE -> playPauseButton.requestFocus()
            else -> focusPlayer()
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
        hidePlayerControls()
        playerProgress.visibility = View.VISIBLE
        playerMessage.setText(messageRes)
        retryButton.visibility = View.GONE
        editButton.visibility = View.GONE
        playerOverlay.visibility = View.VISIBLE
        focusPlayer()
    }

    private fun showPlayerFailure(messageRes: Int) {
        hidePlayerControls()
        playerProgress.visibility = View.GONE
        playerMessage.setText(messageRes)
        retryButton.setText(R.string.retry)
        retryButton.visibility = View.VISIBLE
        editButton.visibility = View.VISIBLE
        playerOverlay.visibility = View.VISIBLE
        focusPlayer()
    }

    private fun showPlayerEnded() {
        hidePlayerControls()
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
        if (screen == Screen.PLAYER && contextOverlay.visibility != View.VISIBLE) {
            playerInputLayer.requestFocus()
        }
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
        transportPosition.text = TimeFormat.clock(status.positionSeconds)
        transportDuration.text = TimeFormat.clock(status.durationSeconds)
        playPauseButton.setText(
            if (status.paused) R.string.transport_play else R.string.transport_pause,
        )

        val duration = status.durationSeconds
        val durationKnown = duration != null && duration.isFinite() && duration > 0.0
        val seekable = status.seekable && durationKnown
        rewindButton.isEnabled = seekable
        forwardButton.isEnabled = seekable
        transportProgress.isEnabled = seekable

        val position = status.positionSeconds
        if (seekable && position != null && position.isFinite()) {
            val total = duration ?: return
            val fraction = (position / total).coerceIn(0.0, 1.0)
            transportProgress.progress =
                (fraction * transportProgress.max).roundToInt()
        } else {
            transportProgress.progress = 0
        }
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
        restorePlayerFocus()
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

    private fun showMenuMain() {
        menuLevel = MenuLevel.MAIN
        contextTitle.setText(R.string.menu_title)
        populateMenu(mainMenuRows(), 0)
    }

    private fun showMenuCategory(kind: TrackKind) {
        menuLevel = MenuLevel.CATEGORY
        contextTitle.setText(categoryTitleRes(kind))
        populateMenu(categoryMenuRows(kind), selectedCategoryIndex(kind))
    }

    private fun mainMenuRows(): List<MenuRow> {
        val rows = ArrayList<MenuRow>(4)
        for (kind in menuKindOrder()) {
            val title = getString(categoryTitleRes(kind))
            rows.add(
                MenuRow(getString(R.string.menu_row_format, title, selectionLabel(kind))) {
                    showMenuCategory(kind)
                },
            )
        }
        val channelValue = if (channels.isEmpty()) {
            getString(R.string.menu_channel_none)
        } else {
            getString(R.string.menu_channel_count, channels.size)
        }
        rows.add(
            MenuRow(
                getString(R.string.menu_row_format, getString(R.string.menu_channels), channelValue),
            ) { openChannelsFromPlayer() },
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

    private fun categoryTitleRes(kind: TrackKind): Int = when (kind) {
        TrackKind.AUDIO -> R.string.menu_audio
        TrackKind.SUBTITLE -> R.string.menu_subtitles
        TrackKind.VIDEO -> R.string.menu_video
    }

    /** Drops every player control and every timer owned by this layer. */
    private fun hidePlayerControls() {
        stopTransportTicker()
        hideContextMenu()
        transportOverlay.visibility = View.GONE
        cancelCenterPress()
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

    private companion object {
        const val SEEK_STEP_SECONDS = 10
        const val TRANSPORT_TICK_MS = 500L
    }
}
