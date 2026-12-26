package dev.kdmn.mpvdroid

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.format.DateFormat
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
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
import dev.kdmn.mpvdroid.core.ChannelLabels
import dev.kdmn.mpvdroid.core.BackRouting
import dev.kdmn.mpvdroid.core.BridgeChannel
import dev.kdmn.mpvdroid.core.BridgePlaylist
import dev.kdmn.mpvdroid.core.ChannelSearch
import dev.kdmn.mpvdroid.core.BridgeReason
import dev.kdmn.mpvdroid.core.FollowedTeams
import dev.kdmn.mpvdroid.core.ProgrammeLine
import dev.kdmn.mpvdroid.core.UrlBackDestination
import dev.kdmn.mpvdroid.core.BrowserBackDestination
import dev.kdmn.mpvdroid.core.CenterPressTracker
import dev.kdmn.mpvdroid.core.ChannelBrowserRow
import dev.kdmn.mpvdroid.core.ChannelBrowserRowMapper
import dev.kdmn.mpvdroid.core.ChannelBrowserRows
import dev.kdmn.mpvdroid.core.ChannelRecall
import dev.kdmn.mpvdroid.core.ChannelStep
import dev.kdmn.mpvdroid.core.ComponentVersion
import dev.kdmn.mpvdroid.core.ComponentVersions
import dev.kdmn.mpvdroid.core.ContextMenuFeature
import dev.kdmn.mpvdroid.core.DoubleTapDownTracker
import dev.kdmn.mpvdroid.core.EpgGuide
import dev.kdmn.mpvdroid.core.GroupMetadataEntry
import dev.kdmn.mpvdroid.core.MpvConf
import dev.kdmn.mpvdroid.core.MpvOption
import dev.kdmn.mpvdroid.core.MpvOptionCatalog
import dev.kdmn.mpvdroid.core.NowNext
import dev.kdmn.mpvdroid.core.PictureAspect
import dev.kdmn.mpvdroid.core.PictureScale
import dev.kdmn.mpvdroid.core.PictureSettings
import dev.kdmn.mpvdroid.core.DisplaySettings
import dev.kdmn.mpvdroid.core.Favorite
import dev.kdmn.mpvdroid.core.PlaylistMerger
import dev.kdmn.mpvdroid.core.ListSpacing
import dev.kdmn.mpvdroid.core.PanelSide
import dev.kdmn.mpvdroid.core.ProgrammeDisplay
import dev.kdmn.mpvdroid.core.PictureZoom
import dev.kdmn.mpvdroid.core.PlaybackStatus
import dev.kdmn.mpvdroid.core.PlayerBackDestination
import dev.kdmn.mpvdroid.core.PlaylistGroupMatcher
import dev.kdmn.mpvdroid.core.PlaylistGroupMetadata
import dev.kdmn.mpvdroid.core.PlaylistGroupParser
import dev.kdmn.mpvdroid.core.RefreshInterval
import dev.kdmn.mpvdroid.core.RecalledChannel
import dev.kdmn.mpvdroid.core.ReconnectPolicy
import dev.kdmn.mpvdroid.core.SecondStreamTargets
import dev.kdmn.mpvdroid.core.StreamIdentity
import dev.kdmn.mpvdroid.core.StreamSwapCoordinator
import dev.kdmn.mpvdroid.core.TimeFormat
import dev.kdmn.mpvdroid.core.TrackChoice
import dev.kdmn.mpvdroid.core.TrackInfo
import dev.kdmn.mpvdroid.core.TrackKind
import dev.kdmn.mpvdroid.core.UploadServer
import dev.kdmn.mpvdroid.core.UploadedFiles
import dev.kdmn.mpvdroid.core.UrlValidation
import dev.kdmn.mpvdroid.core.UrlValidator
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity(), MpvController.Listener {

    private enum class Screen { URL, LIST, PLAYER }

    private lateinit var savedUrls: SavedUrlStore
    private lateinit var menuSettings: MenuSettingsStore
    private lateinit var displayStore: DisplaySettingsStore
    private var display = DisplaySettings()
    private lateinit var behaviorSettings: BehaviorSettingsStore
    private lateinit var groupSettings: GroupSettingsStore
    private lateinit var pictureStore: PictureSettingsStore
    private var currentPicture: PictureSettings = PictureSettings.DEFAULT

    private lateinit var urlScreen: ScrollView
    private lateinit var playerScreen: FrameLayout
    private lateinit var urlInput: EditText
    private lateinit var urlError: TextView
    private lateinit var openButton: Button
    private lateinit var openButton2: Button
    private lateinit var refreshButtons: List<Button>
    private lateinit var upcomingButtons: List<Button>
    private lateinit var urlInputs: List<EditText>
    private lateinit var epgInputs: List<EditText>
    private lateinit var sourceButton: Button
    private lateinit var uploadButton: Button
    private var uploadServer: UploadServer? = null
    private var uploadDialog: AlertDialog? = null
    private val uploadDirectory by lazy { File(filesDir, "uploads") }
    private lateinit var transportEpg: TextView
    private var activeSource = 0

    private var channelEntries: List<GroupMetadataEntry?> = emptyList()
    private val epgGuides = arrayOfNulls<EpgGuide>(SavedUrlStore.SOURCES)
    private var sourceMerger: SourceMerger? = null
    private var mergeGeneration = 0
    private lateinit var favoritesStore: FavoritesStore
    private var favorites: List<Favorite> = emptyList()
    private var epgLoadedAt = 0L
    private val epgLoaders = arrayOfNulls<EpgLoader>(SavedUrlStore.SOURCES)
    private lateinit var urlSettingsButton: Button
    private lateinit var versionsSummary: TextView
    private lateinit var versionsScroll: ScrollView
    private lateinit var versionsList: LinearLayout
    private lateinit var browserOverlay: FrameLayout
    private lateinit var listHeader: TextView
    private lateinit var channelList: ListView
    private lateinit var emptyMessage: TextView
    private lateinit var browserSettingsButton: Button
    private lateinit var recordButton: Button
    private lateinit var followButton: Button
    private lateinit var moreButton: Button
    private lateinit var secondStreamContainer: FrameLayout
    private lateinit var secondarySurfaceView: SurfaceView
    private lateinit var secondStreamStatus: TextView
    private lateinit var playerInputLayer: View
    private lateinit var playerOverlay: FrameLayout
    private lateinit var playerProgress: ProgressBar
    private lateinit var playerMessage: TextView
    private lateinit var retryButton: Button
    private lateinit var editButton: Button
    private lateinit var channelAdapter: ChannelBrowserAdapter

    private lateinit var transportOverlay: LinearLayout
    private lateinit var transportTitle: TextView
    private lateinit var transportStats: TextView
    private lateinit var transportPosition: TextView
    private lateinit var transportDuration: TextView
    private lateinit var transportProgress: SeekBar
    private lateinit var playPauseButton: Button
    private lateinit var rewindButton: Button
    private lateinit var forwardButton: Button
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
    private lateinit var contextAdapter: MenuAdapter

    private var controller: MpvController? = null
    private lateinit var secondStream: SecondStreamCoordinator
    // True only while the shared channel browser is choosing a second stream.
    // The main channel, currentIndex and recall history are never touched.
    private var secondaryBrowserMode = false
    private var playerAvailable = false
    private var screen = Screen.URL
    private var channels: List<String> = emptyList()
    private var playlistUrls: List<String> = emptyList()
    private var groupAssignments: List<String?> = emptyList()
    private var browserRows: ChannelBrowserRows = ChannelBrowserRows.EMPTY

    /** Folded groups per source; forgotten when the app closes. */
    private val collapsedGroups = HashSet<Pair<Int, String?>>()
    private var favoritesCollapsed = false
    private var followedCollapsed = false
    private var savedListSaved = false
    private var searchQuery = ""
    private lateinit var searchButton: Button
    private var bridge: BridgeClient? = null
    private var failureReasonToken = 0
    private var upcomingTapIndex = -1
    private var upcomingTapAt = 0L
    private lateinit var followedStore: FollowedTeamsStore
    private var followedTeams: Set<String> = emptySet()
    private var currentIndex = -1
    private var playlistFetchedAt = 0L
    private val playlistRefresher = object : Runnable {
        override fun run() {
            val interval = refreshIntervalMs()
            if (interval > 0) {
                refreshPlaylist(interval / 2)
                uiHandler.postDelayed(this, interval)
            }
        }
    }
    private var lastFocusedCanonical = 0
    private var currentUrl: String? = null
    private var streamLoaded = false
    private var pausedForLifecycle = false
    private var destroyed = false

    // Group metadata is fetched once per source generation and never blocks
    // playback. A stale callback is ignored after the source changes.
    private var groupMetadata: PlaylistGroupMetadata? = null
    private var groupLoadUrl: String? = null
    private var groupGeneration = 0
    private var groupLoader: PlaylistGroupLoader? = null

    private enum class MenuLevel { MAIN, CATEGORY, SECOND_STREAM, TEAMS }

    private enum class SettingsReturn { URL, TRANSPORT, MENU, BROWSER }

    private enum class DiagnosticsMode { STREAM_INFORMATION, STATISTICS }

    private var settingsReturn = SettingsReturn.URL
    private var lastSettingsFocusIndex = 0

    // Null is the category list; otherwise the open settings page.
    private var settingsPage: String? = null
    private var settingsRootFocusIndex = 0
    private lateinit var mpvOptions: MpvOptionsStore
    private lateinit var settingsTitle: TextView
    private var diagnosticsMode: DiagnosticsMode? = null
    private var diagnosticRows: List<DiagnosticRow> = emptyList()

    // Async mpv events can arrive after the user left the player. Keep the
    // latest terminal state pending instead of showing it on a hidden screen.
    private var pendingFailureMessage: Int? = null
    private var pendingEnded = false
    private var exitDialog: AlertDialog? = null
    private var updateDialog: AlertDialog? = null
    private var updater: AppUpdater? = null
    private var updateCheckedAt = 0L
    private val updateCheck = Runnable { checkForUpdate(asked = false) }

    private var lastDurationSeconds: Double? = null
    private var lastPositionSeconds: Double? = null
    private var lastSeekable = false

    private lateinit var audioButton: Button
    private lateinit var subtitleButton: Button
    private lateinit var previousButton: Button
    private lateinit var nextButton: Button
    private lateinit var channelBanner: TextView
    private lateinit var channelSpinner: View

    // Channel to return to once the saved source has loaded; consumed once.
    private var resumeChannel: Int? = null
    private var resumeUrl: String? = null

    // Only a channel that actually played is reconnected automatically.
    private val reconnectPolicy = ReconnectPolicy()
    private var lastLoadedIndex = -1
    private val reconnect = Runnable { reconnectNow() }
    private var reconnectPending = false
    private var activityVisible = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val centerTracker = CenterPressTracker()
    private var centerPressActive = false
    private var centerLongTriggered = false

    // Double Down in bare playback toggles the two most recent successfully
    // loaded channels. The history is memory-only and never persisted.
    private val downDoubleTap = DoubleTapDownTracker(
        timeoutMs = ViewConfiguration.getDoubleTapTimeout().toLong(),
        longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong(),
    )
    private val channelRecall = ChannelRecall()

    // Swapping the main and inset streams is a two-step transaction. The
    // coordinator keeps the old main pending until the main FILE_LOADED and
    // then the inset FILE_LOADED confirm both sides. Only identities that were
    // actually loaded are stored here; nothing is persisted.
    private val streamSwap = StreamSwapCoordinator()
    private var pendingSecondary: StreamIdentity? = null
    private var loadedSecondary: StreamIdentity? = null

    private val centerLongPress = Runnable {
        if (!centerPressActive || centerLongTriggered) return@Runnable
        centerLongTriggered = true
        centerTracker.longPress()
        showTrackMenu()
    }

    private val transportHider = Runnable {
        // Stay up while paused; the ticker re-arms nothing, a key press does.
        if (controller?.isPaused() == true) return@Runnable
        if (transportOverlay.visibility == View.VISIBLE) hideTransport()
    }

    private val bannerHider = Runnable { channelBanner.visibility = View.GONE }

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
    /** A list opened by a bar button closes straight back to the video. */
    private var menuOpenedFromBar = false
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
        mpvOptions = MpvOptionsStore(this)
        menuSettings = MenuSettingsStore(this)
        favoritesStore = FavoritesStore(this)
        favorites = favoritesStore.load()
        displayStore = DisplaySettingsStore(this)
        findViewById<TextView>(R.id.splashVersion).text = getString(
            R.string.splash_version,
            packageManager.getPackageInfo(packageName, 0).versionName,
        )
        display = displayStore.load()
        behaviorSettings = BehaviorSettingsStore(this)
        groupSettings = GroupSettingsStore(this)
        followedStore = FollowedTeamsStore(this)
        followedTeams = followedStore.load()
        pictureStore = PictureSettingsStore(this)
        currentPicture = pictureStore.load()

        channelAdapter = ChannelBrowserAdapter(this)
        channelList.adapter = channelAdapter
        applyDisplaySettings()
        channelList.setOnItemClickListener { _, _, position, _ ->
            when (val row = browserRows.rowAt(position)) {
                is ChannelBrowserRow.Channel -> onBrowserChannelChosen(row.canonicalIndex)
                is ChannelBrowserRow.GroupHeader -> toggleGroup(row.group)
                is ChannelBrowserRow.FavoritesHeader -> toggleFavoritesGroup()
                is ChannelBrowserRow.FollowedHeader -> toggleFollowedGroup()
                is ChannelBrowserRow.FollowedChannel -> onBrowserChannelChosen(row.canonicalIndex)
                is ChannelBrowserRow.FavoriteChannel -> chooseFavorite(row)
                null -> Unit
            }
        }
        channelList.setOnItemLongClickListener { _, _, position, _ -> toggleFavorite(position) }
        channelList.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                onBrowserRowSelected(position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        })
        browserSettingsButton.setOnClickListener {
            openSettings(SettingsReturn.BROWSER)
        }

        activeSource = savedUrls.activeSource()
        for (source in 0 until SavedUrlStore.SOURCES) {
            upcomingButtons[source].setOnClickListener {
                savedUrls.saveUpcoming(source, !savedUrls.loadUpcoming(source))
                showUpcomingButton(source)
                toast(R.string.upcoming_applies_later)
            }
            urlInputs[source].addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) = showUpcomingButton(source)
            })
            showUpcomingButton(source)
            refreshButtons[source].text = refreshLabel(savedUrls.loadRefreshMinutes(source))
            refreshButtons[source].setOnClickListener {
                val minutes = RefreshInterval.next(savedUrls.loadRefreshMinutes(source))
                savedUrls.saveRefreshMinutes(source, minutes)
                refreshButtons[source].text = refreshLabel(minutes)
            }
            urlInputs[source].setText(savedUrls.load(source))
            epgInputs[source].setText(savedUrls.loadEpg(source))
            for (input in listOf(urlInputs[source], epgInputs[source])) {
                input.setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_GO ||
                        actionId == EditorInfo.IME_ACTION_DONE
                    ) {
                        openUrl(source)
                        true
                    } else {
                        false
                    }
                }
            }
        }

        openButton.setOnClickListener { openUrl(0) }
        openButton2.setOnClickListener { openUrl(1) }
        uploadButton.setOnClickListener { showUploadScreen() }
        sourceButton.setOnClickListener { switchSource() }
        channelAdapter.programme = ::rowDetail
        channelAdapter.status = ::rowStatus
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
        audioButton.setOnClickListener { showTrackCategory(TrackKind.AUDIO) }
        subtitleButton.setOnClickListener { showTrackCategory(TrackKind.SUBTITLE) }
        previousButton.setOnClickListener { stepChannel(-1) }
        nextButton.setOnClickListener { stepChannel(1) }
        channelsButton.setOnClickListener { openChannelsFromPlayer() }
        recordButton.setOnClickListener { recordThisGame() }
        followButton.setOnClickListener { openMenuFromBar { showMenuTeams() } }
        moreButton.setOnClickListener { openMenuFromBar { showMenuMain() } }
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
            openButton2.isEnabled = false
        }
        secondStream = SecondStreamCoordinator(
            this,
            secondStreamContainer,
            secondarySurfaceView,
            secondStreamStatus,
            object : SecondStreamCoordinator.Listener {
                override fun onSecondaryLoaded() = handleSecondaryLoaded()

                override fun onSecondaryFailed() = handleSecondaryFailed()

                override fun onSecondaryEnded() = handleSecondaryEnded()

                override fun onSecondaryClosed() = handleSecondaryClosed()
            },
        )

        applyPictureSettings(currentPicture)
        populateVersions()
        listenToSurfaceIfAvailable()
        showScreen(Screen.URL)
        registerBackCallback()
        // Reopen the saved source straight away on a fresh launch.
        if (savedInstanceState == null && playerAvailable &&
            (activeSource == SavedUrlStore.ALL || savedUrls.load(activeSource).isNotBlank())
        ) {
            resumeChannel = savedUrls.loadChannel(activeSource)
            if (viaFile(activeSource)) openCombined(activeSource) else openUrl(activeSource)
        }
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
        playerScreen = findViewById(R.id.playerScreen)
        urlInput = findViewById(R.id.urlInput)
        urlError = findViewById(R.id.urlError)
        openButton = findViewById(R.id.openButton)
        openButton2 = findViewById(R.id.openButton2)
        refreshButtons = listOf(findViewById(R.id.refreshButton), findViewById(R.id.refreshButton2))
        upcomingButtons = listOf(findViewById(R.id.upcomingButton), findViewById(R.id.upcomingButton2))
        urlInputs = listOf(urlInput, findViewById(R.id.urlInput2))
        epgInputs = listOf(findViewById(R.id.epgInput), findViewById(R.id.epgInput2))
        sourceButton = findViewById(R.id.sourceButton)
        searchButton = findViewById(R.id.searchButton)
        searchButton.setOnClickListener { showSearch() }
        uploadButton = findViewById(R.id.uploadButton)
        transportEpg = findViewById(R.id.transportEpg)
        urlSettingsButton = findViewById(R.id.urlSettingsButton)
        versionsSummary = findViewById(R.id.versionsSummary)
        versionsScroll = findViewById(R.id.versionsScroll)
        versionsList = findViewById(R.id.versionsList)
        browserOverlay = findViewById(R.id.browserOverlay)
        listHeader = findViewById(R.id.listHeader)
        channelList = findViewById(R.id.channelList)
        emptyMessage = findViewById(R.id.emptyMessage)
        browserSettingsButton = findViewById(R.id.browserSettingsButton)
        secondStreamContainer = findViewById(R.id.secondStreamContainer)
        secondarySurfaceView = findViewById(R.id.secondarySurfaceView)
        secondStreamStatus = findViewById(R.id.secondStreamStatus)
        playerInputLayer = findViewById(R.id.playerInputLayer)
        playerOverlay = findViewById(R.id.playerOverlay)
        playerProgress = findViewById(R.id.playerProgress)
        playerMessage = findViewById(R.id.playerMessage)
        retryButton = findViewById(R.id.retryButton)
        editButton = findViewById(R.id.editButton)

        transportOverlay = findViewById(R.id.transportOverlay)
        transportTitle = findViewById(R.id.transportTitle)
        transportStats = findViewById(R.id.transportStats)
        transportPosition = findViewById(R.id.transportPosition)
        transportDuration = findViewById(R.id.transportDuration)
        transportProgress = findViewById(R.id.transportProgress)
        playPauseButton = findViewById(R.id.playPauseButton)
        rewindButton = findViewById(R.id.rewindButton)
        forwardButton = findViewById(R.id.forwardButton)
        audioButton = findViewById(R.id.audioButton)
        subtitleButton = findViewById(R.id.subtitleButton)
        previousButton = findViewById(R.id.previousButton)
        nextButton = findViewById(R.id.nextButton)
        channelBanner = findViewById(R.id.channelBanner)
        channelSpinner = findViewById(R.id.channelSpinner)
        channelsButton = findViewById(R.id.channelsButton)
        settingsButton = findViewById(R.id.settingsButton)
        recordButton = findViewById(R.id.recordButton)
        followButton = findViewById(R.id.followButton)
        moreButton = findViewById(R.id.moreButton)

        settingsOverlay = findViewById(R.id.settingsOverlay)
        settingsList = findViewById(R.id.settingsList)
        settingsTitle = findViewById(R.id.settingsTitle)

        diagnosticsOverlay = findViewById(R.id.diagnosticsOverlay)
        diagnosticsTitle = findViewById(R.id.diagnosticsTitle)
        diagnosticsScroll = findViewById(R.id.diagnosticsScroll)
        diagnosticsList = findViewById(R.id.diagnosticsList)
        diagnosticsEmpty = findViewById(R.id.diagnosticsEmpty)

        contextOverlay = findViewById(R.id.contextOverlay)
        contextTitle = findViewById(R.id.contextTitle)
        contextList = findViewById(R.id.contextList)
        contextAdapter = MenuAdapter(this)
        contextList.adapter = contextAdapter
    }

    private fun listenToSurfaceIfAvailable() {
        val surfaceView = findViewById<SurfaceView>(R.id.surfaceView)
        surfaceView.holder.addCallback(surfaceCallback)
    }

    override fun onStart() {
        super.onStart()
        activityVisible = true
        if (pausedForLifecycle) {
            pausedForLifecycle = false
            // Resume only while the player surface is visible. The channel
            // browser overlays that same surface, so browsing does not pause.
            if (playerSurfaceVisible()) controller?.play()
        }
        // The inset resumes only if it was actually playing before the stop.
        secondStream.resumeAfterLifecycle()
        // Events may have come and gone while the app was in the background.
        refreshPlaylist(staleAfterMs())
        uiHandler.removeCallbacks(updateCheck)
        uiHandler.postDelayed(updateCheck, UPDATE_DELAY_MS)
        scheduleRefresh()
    }

    override fun onResume() {
        super.onResume()
        resumeVisibleTickers()
        requestTopmostFocus()
    }

    override fun onStop() {
        uiHandler.removeCallbacks(playlistRefresher)
        uiHandler.removeCallbacks(updateCheck)
        closeUploadScreen()
        // Panels are kept across a lifecycle stop; only their timers stop.
        // They are restored with the correct focus and ticker on resume.
        stopTransportTicker()
        stopDiagnosticsTicker()
        activityVisible = false
        // Nothing may start playing off screen; offer Retry on return instead.
        if (reconnectPending) {
            cancelReconnect()
            showPlayerFailure(R.string.playback_failed)
        }
        cancelCenterPress()
        downDoubleTap.cancel()
        val player = controller
        // Audio must not keep playing once the activity is no longer visible.
        if (!isFinishing && player != null && !player.isPaused()) {
            player.pause()
            pausedForLifecycle = true
        }
        // Both players must be silent while the activity is off screen. The
        // inset remembers its own playing state so only that state resumes.
        secondStream.pauseForLifecycle()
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
        streamSwap.cancel()
        pendingSecondary = null
        loadedSecondary = null
        exitDialog?.dismiss()
        exitDialog = null
        updateDialog?.dismiss()
        updateDialog = null
        updater?.close()
        updater = null
        bridge?.close()
        bridge = null
        uiHandler.removeCallbacksAndMessages(null)
        unregisterBackCallback()
        cancelGroupLoad()
        groupLoader?.close()
        groupLoader = null
        epgLoaders.forEach { it?.close() }
        epgLoaders.fill(null)
        sourceMerger?.close()
        sourceMerger = null
        findViewById<SurfaceView>(R.id.surfaceView).holder.removeCallback(surfaceCallback)
        // Release order matters: the AAR shares process-global native state, so
        // the main instance is always torn down before the secondary one.
        controller?.release()
        controller = null
        secondStream.release()
        super.onDestroy()
    }

    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        handleBack()
    }

    /** Single Back behaviour for both the API 33+ dispatcher and older APIs. */
    private fun handleBack() {
        if (exitDialog?.isShowing == true) {
            exitDialog?.dismiss()
            return
        }
        if (settingsOverlay.visibility == View.VISIBLE) {
            if (settingsPage != null) showSettingsPage(null) else dismissSettings()
            return
        }
        if (diagnosticsOverlay.visibility == View.VISIBLE) {
            dismissDiagnostics()
            return
        }
        if (screen == Screen.PLAYER) {
            if (contextOverlay.visibility == View.VISIBLE) {
                when (menuLevel) {
                    MenuLevel.CATEGORY ->
                        if (menuOpenedFromBar) dismissTrackMenu() else showMenuMain()
                    MenuLevel.SECOND_STREAM, MenuLevel.TEAMS -> showMenuMain()
                    MenuLevel.MAIN -> dismissTrackMenu()
                }
                return
            }
            if (transportOverlay.visibility == View.VISIBLE) {
                hideTransport()
                return
            }
        }

        when (screen) {
            // A loaded stream leaves through an explicit confirmation rather
            // than opening the browser, so Back can never loop PLAYER/LIST.
            // Only a player with no loaded stream falls back to the URL screen.
            Screen.PLAYER -> when (BackRouting.fromPlayer(streamLoaded)) {
                PlayerBackDestination.CONFIRM_EXIT -> showExitConfirmation()
                PlayerBackDestination.URL_SCREEN -> showScreen(Screen.URL)
            }
            // Back from the browser returns to the stream it was overlaying;
            // it never pauses, reopens the URL or quits the app. In secondary
            // selection mode Back cancels the chooser and changes nothing.
            Screen.LIST -> if (secondaryBrowserMode) {
                cancelSecondaryBrowser()
            } else {
                when (BackRouting.fromBrowser(streamLoaded)) {
                    BrowserBackDestination.PLAYER -> showScreen(Screen.PLAYER)
                    BrowserBackDestination.URL_SCREEN -> showScreen(Screen.URL)
                }
            }
            Screen.URL -> when (BackRouting.fromUrlScreen(streamLoaded)) {
                UrlBackDestination.PLAYER -> {
                    hideKeyboard()
                    showScreen(Screen.PLAYER)
                    controller?.play()
                }
                UrlBackDestination.EXIT_APP -> finish()
            }
        }
    }

    /**
     * Explicit exit path from normal playback. Back never destroys the session
     * silently: it offers Exit/Cancel, and only Exit pauses and finishes.
     */
    private fun showExitConfirmation() {
        if (destroyed || exitDialog != null) return
        cancelCenterPress()
        hideKeyboard()
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.exit_title)
            .setMessage(R.string.exit_message)
            .setPositiveButton(R.string.exit_confirm) { _, _ ->
                exitDialog = null
                exitPlayer()
            }
            .setNegativeButton(R.string.exit_cancel, null)
            .setOnCancelListener {
                exitDialog = null
                if (!destroyed && !isFinishing) requestTopmostFocus()
            }
            .create()
        dialog.setOnDismissListener {
            if (exitDialog === dialog) {
                exitDialog = null
                if (!destroyed && !isFinishing) requestTopmostFocus()
            }
        }
        exitDialog = dialog
        dialog.show()
    }

    private fun exitPlayer() {
        if (destroyed) return
        // Pause before finishing: onStop intentionally skips the lifecycle
        // pause for a finishing activity, and no audio may outlive the UI.
        controller?.pause()
        secondStream.pause()
        finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (screen != Screen.PLAYER) {
            downDoubleTap.cancel()
            return super.dispatchKeyEvent(event)
        }
        // Any key other than Down abandons a pending double-Down pair. This
        // covers Up/OK/Back/media keys and any other remote button.
        if (event.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) downDoubleTap.cancel()
        if (transportOverlay.visibility == View.VISIBLE) scheduleTransportHide()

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
                    when (event.action) {
                        KeyEvent.ACTION_DOWN -> {
                            // Let Down move focus from the focused timeline to
                            // the button row instead of hiding the transport.
                            val onTimeline = transportOverlay.visibility == View.VISIBLE &&
                                currentFocus === transportProgress
                            when {
                                onTimeline -> downDoubleTap.cancel()
                                transportOverlay.visibility == View.VISIBLE -> {
                                    // Hiding the OSC is a single-Down action and
                                    // never counts as the first tap.
                                    downDoubleTap.cancel()
                                    hideTransport()
                                    return true
                                }
                                streamLoaded -> {
                                    // Bare playback: count only complete,
                                    // non-repeated Down taps.
                                    val repeats = if (event.isLongPress) {
                                        maxOf(event.repeatCount, 1)
                                    } else {
                                        event.repeatCount
                                    }
                                    downDoubleTap.beginPress(event.eventTime, repeats)
                                    return true
                                }
                                else -> {
                                    downDoubleTap.cancel()
                                    hideTransport()
                                    return true
                                }
                            }
                        }
                        KeyEvent.ACTION_UP -> {
                            if (transportOverlay.visibility != View.VISIBLE &&
                                downDoubleTap.isTracking()
                            ) {
                                if (downDoubleTap.finishPress(event.eventTime)) {
                                    handleDoubleDownGesture()
                                }
                                return true
                            }
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                -> {
                    // Focused timeline: fixed 10 s seeks instead of the
                    // SeekBar's much larger default key step.
                    if (transportOverlay.visibility != View.VISIBLE) {
                        // One channel per press; holding the key does not race.
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                            stepChannel(
                                if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1,
                            )
                        }
                        return true
                    }
                    if (event.action == KeyEvent.ACTION_DOWN &&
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
                KeyEvent.KEYCODE_CHANNEL_UP,
                KeyEvent.KEYCODE_MEDIA_NEXT,
                -> {
                    stepChannel(1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                -> {
                    stepChannel(-1)
                    return true
                }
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
            view == audioButton ||
            view == subtitleButton ||
            view == previousButton ||
            view == nextButton ||
            view == channelsButton ||
            view == settingsButton ||
            view == recordButton ||
            view == followButton ||
            view == moreButton

    /** Saves every source as typed, then plays [source]. */
    private fun openUrl(source: Int) {
        if (!playerAvailable) {
            showUrlError(R.string.url_error_player)
            return
        }

        val urls = ArrayList<String>(SavedUrlStore.SOURCES)
        for (index in 0 until SavedUrlStore.SOURCES) {
            val url = urlInputs[index].text?.toString().orEmpty().trim()
            val epg = epgInputs[index].text?.toString().orEmpty().trim()
            // Only the source being opened has to be filled in.
            for ((text, required) in listOf(url to (index == source), epg to false)) {
                if (text.isEmpty() && !required) continue
                if (UploadedFiles.isToken(text)) {
                    if (UploadedFiles.file(uploadDirectory, text)?.isFile != true) {
                        return showUrlError(R.string.url_error_upload_missing)
                    }
                    continue
                }
                when (UrlValidator.validate(text)) {
                    is UrlValidation.Valid -> Unit
                    UrlValidation.Empty -> return showUrlError(R.string.url_error_empty)
                    UrlValidation.UnsupportedScheme ->
                        return showUrlError(R.string.url_error_scheme)
                    UrlValidation.MissingHost -> return showUrlError(R.string.url_error_host)
                }
            }
            if (!savedUrls.save(index, url, epg)) return showUrlError(R.string.url_error_save)
            urls.add(url)
        }

        urlError.visibility = View.GONE
        if (source != activeSource) resumeChannel = savedUrls.loadChannel(source)
        if (viaFile(source)) return openCombined(source, rebuild = true)
        useSource(source)
        mergeGeneration++
        startPlayback(sourceAddress(source, urls[source]))
    }

    /**
     * Plays the combined list. A list built earlier is used at once and rebuilt
     * behind it for next time; otherwise the splash shows while it is built.
     */
    private fun openAll(rebuild: Boolean = false) = openCombined(SavedUrlStore.ALL, rebuild)

    /** [source] is ALL, or one source that is read through a merged file. */
    private fun openCombined(source: Int, rebuild: Boolean = false) {
        if (!playerAvailable) return
        val all = source == SavedUrlStore.ALL
        val sources = if (all) allSources() else listOf(sourceAddress(source))
        val first = if (all) 0 else source
        val target = mergedTarget(source)
        val merger = sourceMerger ?: SourceMerger().also { sourceMerger = it }
        val generation = ++mergeGeneration
        useSource(source)
        if (target.isFile && !rebuild) {
            startPlayback(target.path)
            merger.merge(sources, target, keepExisting = true, dedupe = dedupeSet(), firstIndex = first) {}
            return
        }
        showScreen(Screen.PLAYER)
        showPlayerLoading(R.string.loading_stream)
        merger.merge(sources, target, keepExisting = false, dedupe = dedupeSet(), firstIndex = first) { ok ->
            if (destroyed || generation != mergeGeneration) return@merge
            if (ok || target.isFile) {
                startPlayback(target.path)
            } else {
                currentUrl = target.path
                showPlayerFailure(R.string.source_failed)
            }
        }
    }

    /** Where a source is read from: its saved address, or the bridge's guide version of it. */
    private fun sourceAddress(source: Int, value: String = savedUrls.load(source)): String {
        val resolved = resolveSource(value)
        return if (savedUrls.loadUpcoming(source)) BridgePlaylist.guideUrl(resolved) else resolved
    }

    /** A source with upcoming games goes through a merged file so duplicate feeds collapse. */
    private fun viaFile(source: Int): Boolean =
        source == SavedUrlStore.ALL || (savedUrls.loadUpcoming(source) &&
            BridgePlaylist.isBridgePlaylist(savedUrls.load(source)))

    private fun dedupeSet(): Set<Int> =
        (0 until SavedUrlStore.SOURCES).filterTo(HashSet()) { viaFile(it) && it != SavedUrlStore.ALL }

    private fun allSources(): List<String> =
        (0 until SavedUrlStore.SOURCES).map { sourceAddress(it) }

    private fun mergedTarget(source: Int): File =
        if (source == SavedUrlStore.ALL) allTarget(allSources())
        else File(uploadDirectory, "src${source}_${sourceAddress(source).hashCode()}.m3u")

    private fun allTarget(sources: List<String>): File =
        File(uploadDirectory, "all_${sources.joinToString("\n").hashCode()}.m3u")

    // --- App updates ---------------------------------------------------------

    /** On its own it speaks up only when there is an update; [asked] always answers. */
    private fun checkForUpdate(asked: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!asked && updateCheckedAt > 0L && now - updateCheckedAt < UPDATE_INTERVAL_MS) return
        updateCheckedAt = now
        val current = updater ?: AppUpdater(applicationContext).also { updater = it }
        current.check { result ->
            if (destroyed || !activityVisible) return@check
            when (result) {
                is AppUpdater.Check.Available -> offerUpdate(current, result.release)
                AppUpdater.Check.UpToDate -> if (asked) toast(R.string.update_none)
                AppUpdater.Check.Failed -> if (asked) toast(R.string.update_failed)
            }
        }
    }

    private fun offerUpdate(current: AppUpdater, release: AppUpdater.Release) {
        if (updateDialog?.isShowing == true) return
        updateDialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.update_title, release.name))
            .setMessage(R.string.update_message)
            .setPositiveButton(R.string.update_now) { _, _ ->
                toast(R.string.update_downloading)
                current.install(release) { reason ->
                    if (destroyed) return@install
                    val message = getString(R.string.update_failed_reason, reason)
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.update_later, null)
            .show()
        // A stray OK press from the remote must not start an install.
        updateDialog?.getButton(AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    // --- Quiet playlist refresh ---------------------------------------------

    /** The channel list of the playing source; the combined list follows the busiest source. */
    private fun refreshIntervalMs(): Long {
        val minutes = if (activeSource == SavedUrlStore.ALL) {
            RefreshInterval.shortest((0 until SavedUrlStore.SOURCES).map(savedUrls::loadRefreshMinutes))
        } else {
            savedUrls.loadRefreshMinutes(activeSource)
        }
        return minutes * 60_000L
    }

    /** Coming back or opening the list fetches again once a minute has passed, if refreshing is on. */
    private fun staleAfterMs(): Long {
        val interval = refreshIntervalMs()
        return if (interval == 0L) Long.MAX_VALUE else minOf(interval, PLAYLIST_STALE_MS)
    }

    private fun scheduleRefresh() {
        uiHandler.removeCallbacks(playlistRefresher)
        val interval = refreshIntervalMs()
        if (interval > 0) uiHandler.postDelayed(playlistRefresher, interval)
    }

    /** Only a stream-bridge playlist has an upcoming-games version, so only it gets the switch. */
    private fun showUpcomingButton(source: Int) {
        val button = upcomingButtons[source]
        val bridge = BridgePlaylist.isBridgePlaylist(urlInputs[source].text?.toString().orEmpty())
        button.visibility = if (bridge) View.VISIBLE else View.GONE
        button.setText(if (savedUrls.loadUpcoming(source)) R.string.upcoming_on else R.string.upcoming_off)
        refreshButtons[source].nextFocusDownId = if (bridge) button.id else
            if (source == 0) R.id.openButton else R.id.openButton2
        (if (source == 0) openButton else openButton2).nextFocusUpId = if (bridge) button.id else refreshButtons[source].id
    }

    private fun refreshLabel(minutes: Int): String = when {
        minutes == 0 -> getString(R.string.refresh_off)
        minutes == 60 -> getString(R.string.refresh_hour)
        minutes % 60 == 0 -> getString(R.string.refresh_hours, minutes / 60)
        else -> getString(R.string.refresh_minutes, minutes)
    }

    private fun canRefreshPlaylist(): Boolean =
        playerAvailable && !destroyed && activityVisible && screen != Screen.URL &&
            !secondaryBrowserMode && !secondStream.isActive() && !streamSwap.isSwapping &&
            !reconnectPending && resumeUrl == null && resumeChannel == null &&
            currentIndex in playlistUrls.indices

    /**
     * Fetches the channel list again behind the video, unless it was fetched
     * less than [minAgeMs] ago. Playback is not interrupted.
     */
    private fun refreshPlaylist(minAgeMs: Long) {
        val now = SystemClock.elapsedRealtime()
        if (now - playlistFetchedAt < minAgeMs || !canRefreshPlaylist()) return
        val url = currentUrl ?: return
        val all = activeSource == SavedUrlStore.ALL
        val merged = viaFile(activeSource)
        val sources = if (all) allSources() else listOf(sourceAddress(activeSource))
        // A single stream is not a list of channels, so there is nothing to refresh.
        if (!merged && playlistUrls == sources) return
        playlistFetchedAt = now
        val target = if (merged) mergedTarget(activeSource) else File(cacheDir, "refresh.m3u")
        val merger = sourceMerger ?: SourceMerger().also { sourceMerger = it }
        val generation = mergeGeneration
        merger.merge(
            sources, target, keepExisting = true, dedupe = dedupeSet(),
            firstIndex = if (all) 0 else activeSource,
        ) { ok ->
            if (ok && generation == mergeGeneration && url == currentUrl && canRefreshPlaylist()) {
                applyRefreshedPlaylist(target, url)
            }
        }
    }

    private fun applyRefreshedPlaylist(file: File, url: String) {
        val player = controller ?: return
        val before = channels.toHashSet()
        val entries = runCatching {
            PlaylistGroupParser.parse(file.readText(), file.path).entries
        }.getOrNull() ?: return
        if (entries.isEmpty()) return
        val labels = entries.mapIndexed { index, it -> ChannelLabels.label(index, it.title, it.url) }
        if (entries.map { it.url } == playlistUrls && labels == channels) return

        fun idAt(index: Int) = player.readPlaylistEntryId(index)
        val focusedId = idAt(lastFocusedCanonical)
        val recalledIds = channelRecall.entries().associate { it.canonicalIndex to idAt(it.canonicalIndex) }
        val index = player.syncPlaylist(file.path, currentIndex) ?: return
        val positions = HashMap<Int, Int>()
        for (position in 0 until player.readPlaylist().labels.size) {
            idAt(position)?.let { positions[it] = position }
        }
        channelRecall.remap { entry ->
            val id = entry.playlistId ?: recalledIds[entry.canonicalIndex]
            positions[id]?.let { entry.copy(canonicalIndex = it) }
        }
        currentIndex = index
        lastLoadedIndex = index
        lastFocusedCanonical = positions[focusedId] ?: index
        savedUrls.saveChannel(activeSource, index)
        refreshChannels()
        loadGroupMetadata(url, keepShown = true)
        FollowedTeams.channels(channels, followedTeams)
            .map { channels[it] }
            .firstOrNull { it !in before }
            ?.let { Toast.makeText(this, getString(R.string.team_live, it), Toast.LENGTH_LONG).show() }
    }

    /** Changes source and returns to its last channel, or to [channelUrl]. */
    private fun switchTo(source: Int, channelUrl: String? = null) {
        hideContextMenu()
        resumeUrl = channelUrl
        resumeChannel = savedUrls.loadChannel(source)
        if (viaFile(source)) {
            openCombined(source)
        } else {
            useSource(source)
            mergeGeneration++
            startPlayback(sourceAddress(source))
        }
    }

    private fun nextSource(): Int = (activeSource + 1) % (SavedUrlStore.ALL + 1)

    private fun sourceName(source: Int): String =
        if (source == SavedUrlStore.ALL) {
            getString(R.string.source_all)
        } else {
            getString(R.string.source_name, source + 1)
        }

    /** An uploaded file is stored as a token; players and loaders need its path. */
    private fun resolveSource(value: String): String =
        UploadedFiles.file(uploadDirectory, value)?.path ?: value

    // --- Upload from a browser ----------------------------------------------

    /** The server runs only while this dialog is open. */
    private fun showUploadScreen() {
        if (destroyed || uploadDialog != null) return
        hideKeyboard()
        val address = lanAddress()
        if (address == null) return showUrlError(R.string.upload_no_network)
        val pin = "%06d".format(Locale.ROOT, SecureRandom().nextInt(1_000_000))
        val page = resources.openRawResource(R.raw.upload).bufferedReader().use { it.readText() }
        val server = UploadServer(uploadDirectory, pin, page) { source, kind, value ->
            uiHandler.post { onSourceUploaded(source, kind, value) }
        }
        val port = try {
            server.start(UPLOAD_PORT)
        } catch (_: IOException) {
            return showUrlError(R.string.upload_failed)
        }
        uploadServer = server
        val instructions = getString(R.string.upload_instructions, "http://$address:$port", pin)
        uploadDialog = AlertDialog.Builder(this)
            .setTitle(R.string.upload_title)
            .setMessage(instructions)
            .setPositiveButton(R.string.upload_done, null)
            .setOnDismissListener { closeUploadScreen() }
            .show()
        uploadDialog?.setCanceledOnTouchOutside(false)
    }

    private fun closeUploadScreen() {
        uploadServer?.stop()
        uploadServer = null
        val dialog = uploadDialog ?: return
        uploadDialog = null
        dialog.dismiss()
    }

    private fun onSourceUploaded(source: Int, kind: UploadedFiles.Kind, value: String) {
        if (destroyed) return
        val inputs = if (kind == UploadedFiles.Kind.PLAYLIST) urlInputs else epgInputs
        inputs[source].setText(value)
        savedUrls.save(
            source,
            urlInputs[source].text.toString().trim(),
            epgInputs[source].text.toString().trim(),
        )
        val what = getString(
            if (kind == UploadedFiles.Kind.PLAYLIST) R.string.upload_playlist else R.string.upload_guide,
        )
        Toast.makeText(this, getString(R.string.upload_received, source + 1, what), Toast.LENGTH_SHORT)
            .show()
    }

    private fun lanAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.asSequence() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun useSource(source: Int) {
        activeSource = source
        savedUrls.setActiveSource(source)
        scheduleRefresh()
    }

    private fun hasTwoSources(): Boolean =
        (0 until SavedUrlStore.SOURCES).all { savedUrls.load(it).isNotBlank() }

    private fun switchSource() {
        if (!playerAvailable || !hasTwoSources()) return
        switchTo(nextSource())
    }

    private fun startPlayback(url: String) {
        // A new main source invalidates every secondary target. Close and hide
        // the inset before the main playlist is replaced.
        secondaryBrowserMode = false
        secondStream.close()
        streamSwap.cancel()
        pendingSecondary = null
        loadedSecondary = null
        currentUrl = url
        playlistFetchedAt = SystemClock.elapsedRealtime()
        savedListSaved = false
        channels = emptyList()
        playlistUrls = emptyList()
        groupAssignments = emptyList()
        browserRows = ChannelBrowserRows.EMPTY
        currentIndex = -1
        lastFocusedCanonical = 0
        streamLoaded = false
        // A source reload can change the playlist mapping, so the previous
        // channel pair must not survive it.
        channelRecall.clear()
        downDoubleTap.cancel()
        clearPendingPlaybackState()
        cancelReconnect()
        reconnectPolicy.reset()
        lastLoadedIndex = -1

        showScreen(Screen.PLAYER)
        showPlayerLoading(R.string.loading_stream)
        controller?.load(url)
        loadGroupMetadata(url)
    }

    private fun retryCurrent() {
        if (currentUrl == null) {
            showScreen(Screen.URL)
            focusUrlInput()
            return
        }
        reloadPlaylist()
    }

    /**
     * Fetches the source again and returns to the same channel, matched by its
     * URL first so that added or reordered entries do not move the selection.
     */
    private fun reloadPlaylist() {
        val url = currentUrl ?: return
        val channelUrl = playlistUrls.getOrNull(currentIndex) ?: resumeUrl
        val channel = currentIndex.takeIf { it >= 0 } ?: resumeChannel
        hideContextMenu()
        if (viaFile(activeSource)) {
            openCombined(activeSource, rebuild = true)
        } else if (url == savedListFile(activeSource).path) {
            startPlayback(sourceAddress(activeSource))
        } else {
            startPlayback(url)
        }
        resumeUrl = channelUrl
        resumeChannel = channel
    }

    /**
     * Moves to the remembered channel once the playlist is known. Returns true
     * when that started a load. Either way the memory is consumed.
     */
    private fun resumeRememberedChannel(): Boolean {
        val byUrl = resumeUrl?.let(playlistUrls::indexOf)?.takeIf { it >= 0 }
        val target = byUrl ?: resumeChannel
        resumeUrl = null
        resumeChannel = null
        if (target == null || target == currentIndex || target !in channels.indices) return false
        if (controller?.selectChannel(target) != MpvController.SelectionResult.STARTED) return false
        currentIndex = target
        lastFocusedCanonical = target
        return true
    }

    /** Schedules a reconnect for a dropped channel; false means give up. */
    private fun scheduleReconnect(): Boolean {
        if (!activityVisible || screen == Screen.URL ||
            currentIndex < 0 || currentIndex != lastLoadedIndex
        ) {
            return false
        }
        val delay = reconnectPolicy.nextDelayMs(SystemClock.elapsedRealtime()) ?: return false
        clearPendingPlaybackState()
        playerOverlay.visibility = View.GONE
        channelSpinner.visibility = View.VISIBLE
        val reconnecting = getString(R.string.reconnecting, reconnectPolicy.attempt)
        channelBanner.text = reconnecting
        channelBanner.visibility = View.VISIBLE
        explainFailure { reason ->
            if (reconnectPending) channelBanner.text = "$reconnecting\n$reason"
        }
        uiHandler.removeCallbacks(bannerHider)
        uiHandler.removeCallbacks(reconnect)
        uiHandler.postDelayed(reconnect, delay)
        reconnectPending = true
        requestTopmostFocus()
        return true
    }

    private fun reconnectNow() {
        reconnectPending = false
        if (destroyed || screen == Screen.URL) return
        when (controller?.selectChannel(currentIndex)) {
            MpvController.SelectionResult.STARTED -> Unit
            MpvController.SelectionResult.ALREADY_CURRENT -> {
                channelSpinner.visibility = View.GONE
                channelBanner.visibility = View.GONE
            }
            else -> showPlayerFailure(R.string.playback_failed)
        }
    }

    private fun cancelReconnect() {
        reconnectPending = false
        uiHandler.removeCallbacks(reconnect)
    }

    private fun editUrl() {
        controller?.pause()
        showScreen(Screen.URL)
        focusUrlInput()
    }

    /** Explicit "Change URL" path; ordinary Back must never land here. */
    private fun changeUrl() {
        editUrl()
    }

    private fun selectChannel(canonicalIndex: Int) {
        val player = controller ?: return
        if (canonicalIndex !in channels.indices) return

        // A manual main-channel choice contradicts any in-flight swap. Abort
        // it before the main playlist position changes under the transaction.
        streamSwap.cancel()
        cancelReconnect()
        when (player.selectChannel(canonicalIndex)) {
            MpvController.SelectionResult.UNAVAILABLE -> {
                showScreen(Screen.LIST)
            }
            MpvController.SelectionResult.ALREADY_CURRENT -> {
                currentIndex = canonicalIndex
                lastFocusedCanonical = canonicalIndex
                clearPendingPlaybackState()
                showScreen(Screen.PLAYER)
                hidePlayerOverlay()
            }
            MpvController.SelectionResult.STARTED -> {
                currentIndex = canonicalIndex
                lastFocusedCanonical = canonicalIndex
                showScreen(Screen.PLAYER)
                showChannelSwitching()
            }
        }
    }

    /**
     * Records the entry mpv actually loaded, not the entry the user attempted.
     * Called only from onFileLoaded after the playlist snapshot is refreshed.
     */
    private fun recordSuccessfulChannel() {
        val index = currentIndex
        if (index !in channels.indices) return
        val playlistId = try {
            controller?.readPlaylistEntryId(index)
        } catch (_: Throwable) {
            null
        }
        channelRecall.recordLoaded(
            RecalledChannel(playlistId = playlistId, canonicalIndex = index),
        )
    }

    /**
     * Bare-playback double Down.
     *
     * With the option off, this keeps the existing last-two main channel
     * recall even while the inset is open. With the option on and the inset
     * open, only a fully loaded, still-valid inset can start a swap. A
     * loading, failed or stale inset consumes the gesture instead of
     * unexpectedly changing the main channel. With no inset open, the normal
     * main-channel recall still runs.
     */
    private fun handleDoubleDownGesture() {
        if (streamSwap.isSwapping) return
        // Ignore the gesture until the channel being opened has loaded.
        if (channelSpinner.visibility == View.VISIBLE) return
        if (!behaviorSettings.doubleDownSwapsStreams()) {
            switchToRecalledChannel()
            return
        }
        if (secondStream.isActive()) {
            if (tryStartStreamSwap()) return
            // The inset is visible but not a valid swap target yet. Do not
            // fall through to recall: that would change the main channel
            // while the user asked to swap the two streams.
            Toast.makeText(
                this,
                R.string.settings_double_down_swap_not_ready,
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        switchToRecalledChannel()
    }

    /**
     * Starts a swap only when both players have a complete, distinct identity
     * that still maps to the current main playlist.
     *
     * The main selection is the first and only immediate action. The old inset
     * stays visible until the main `FILE_LOADED` arrives; a failed main load
     * therefore leaves the old inset untouched and surfaces the normal main
     * error/retry UI. `currentUrl` and the playlist are never replaced.
     */
    private fun tryStartStreamSwap(): Boolean {
        if (!behaviorSettings.doubleDownSwapsStreams()) return false
        if (!secondStream.isLoaded()) return false
        val secondary = loadedSecondary ?: return false
        if (!isIdentityCurrent(secondary)) {
            // The inset picture may still be visible, but its remembered entry
            // no longer maps to this playlist. Fall back to ordinary recall.
            loadedSecondary = null
            return false
        }
        val main = currentMainIdentity() ?: return false
        val target = streamSwap.begin(
            enabled = true,
            main = main,
            secondary = secondary,
            channelCount = channels.size,
        ) ?: return false

        val player = controller ?: run {
            streamSwap.cancel()
            return false
        }
        return when (player.selectChannel(target)) {
            MpvController.SelectionResult.UNAVAILABLE,
            MpvController.SelectionResult.ALREADY_CURRENT,
            -> {
                streamSwap.cancel()
                false
            }
            MpvController.SelectionResult.STARTED -> {
                // Keep the old inset visible until the main FILE_LOADED
                // confirms the new channel. The main playlist is unchanged:
                // selectChannel only moves playlist-pos. Track the requested
                // canonical entry now so the confirmed load can be matched.
                currentIndex = target
                streamLoaded = false
                lastFocusedCanonical = target
                showChannelSwitching()
                true
            }
        }
    }

    /** The main entry that mpv actually loaded, or null if it is not usable. */
    private fun currentMainIdentity(): StreamIdentity? {
        if (!streamLoaded) return null
        val index = currentIndex
        if (index !in channels.indices) return null
        val url = playlistUrls.getOrNull(index).orEmpty()
        if (url.isBlank()) return null
        val playlistId = try {
            controller?.readPlaylistEntryId(index)
        } catch (_: Throwable) {
            null
        } ?: return null
        return StreamIdentity(canonicalIndex = index, playlistId = playlistId, url = url)
    }

    /** True while [identity] still points at the same canonical playlist entry. */
    private fun isIdentityCurrent(identity: StreamIdentity): Boolean {
        if (identity.canonicalIndex !in channels.indices) return false
        if (identity.url.isBlank()) return false
        if (playlistUrls.getOrNull(identity.canonicalIndex) != identity.url) return false
        val playlistId = try {
            controller?.readPlaylistEntryId(identity.canonicalIndex)
        } catch (_: Throwable) {
            null
        }
        return identity.playlistId != null && playlistId == identity.playlistId
    }

    /**
     * Called from the main `onFileLoaded`. Confirms the main step and only then
     * asks the inset to load the old main canonical URL. The coordinator never
     * exposes the secondary URL before that confirmation.
     */
    private fun continuePendingSwap() {
        if (!streamSwap.isSwapping) return
        val loadedMain = currentMainIdentity() ?: run {
            streamSwap.cancel()
            return
        }
        val oldMain = streamSwap.onMainLoaded(loadedMain) ?: return
        if (!isIdentityCurrent(oldMain)) {
            // A stale old-main identity must not be loaded. Keep the new main
            // playing and leave the old inset picture as it is.
            streamSwap.cancel()
            return
        }
        pendingSecondary = oldMain
        secondStream.show(oldMain.url)
    }

    private fun handleSecondaryLoaded() {
        if (destroyed) return
        val loaded = pendingSecondary
        pendingSecondary = null
        if (loaded == null) {
            // A stale event with no matching request can never complete a swap.
            if (streamSwap.phase == StreamSwapCoordinator.Phase.AWAITING_SECONDARY) {
                streamSwap.onSecondaryFailed()
            }
            return
        }
        loadedSecondary = loaded
        if (streamSwap.phase == StreamSwapCoordinator.Phase.AWAITING_SECONDARY) {
            // A mismatch aborts in the coordinator; the actually loaded
            // identity stays available for a later, still-valid pair.
            streamSwap.onSecondaryLoaded(loaded)
        }
    }

    private fun handleSecondaryFailed() {
        if (destroyed) return
        pendingSecondary = null
        loadedSecondary = null
        // Aborts only an in-flight inset step; the new main keeps playing and
        // the coordinator never starts an automatic retry.
        streamSwap.onSecondaryFailed()
    }

    private fun handleSecondaryEnded() {
        if (destroyed) return
        pendingSecondary = null
        loadedSecondary = null
        // An ended inset is not a valid swap target until it successfully
        // reloads, so abort any in-flight inset step.
        streamSwap.onSecondaryFailed()
    }

    private fun handleSecondaryClosed() {
        pendingSecondary = null
        loadedSecondary = null
        streamSwap.cancel()
    }

    /**
     * Double Down in bare playback: reselect the other channel of the last two
     * successful loads. Canonical indices are used directly, so hidden groups
     * and browser reordering do not affect recall. A stale playlist entry or
     * missing history is a no-op with a short, URL-free message.
     */
    private fun switchToRecalledChannel() {
        if (destroyed || screen != Screen.PLAYER || !streamLoaded) return

        val target = channelRecall.previous()
        if (target == null) {
            showRecallUnavailable()
            return
        }
        if (target.canonicalIndex !in channels.indices) {
            channelRecall.clear()
            showRecallUnavailable()
            return
        }

        val currentId = try {
            controller?.readPlaylistEntryId(target.canonicalIndex)
        } catch (_: Throwable) {
            null
        }
        if (target.playlistId != null && currentId != target.playlistId) {
            // The playlist mapping changed under the remembered entry.
            channelRecall.clear()
            showRecallUnavailable()
            return
        }

        val player = controller ?: return
        when (player.selectChannel(target.canonicalIndex)) {
            MpvController.SelectionResult.UNAVAILABLE -> {
                channelRecall.clear()
                showRecallUnavailable()
            }
            MpvController.SelectionResult.ALREADY_CURRENT -> {
                currentIndex = target.canonicalIndex
                lastFocusedCanonical = target.canonicalIndex
                clearPendingPlaybackState()
                hidePlayerOverlay()
            }
            MpvController.SelectionResult.STARTED -> {
                currentIndex = target.canonicalIndex
                lastFocusedCanonical = target.canonicalIndex
                showChannelSwitching()
            }
        }
    }

    private fun showRecallUnavailable() {
        if (destroyed) return
        Toast.makeText(this, R.string.recall_no_previous, Toast.LENGTH_SHORT).show()
    }

    private fun showScreen(target: Screen) {
        if (destroyed) return
        screen = target
        // Every screen transition drops transport, menus and their timers.
        hidePlayerControls()

        // Leaving the player surface must not leave audio running behind the
        // URL screen. The browser (LIST) is an overlay on that surface, so it
        // never pauses playback. The URL screen also pauses the second stream
        // and cancels any pending secondary chooser.
        if (target == Screen.URL) {
            cancelReconnect()
            controller?.pause()
            secondStream.pause()
            secondaryBrowserMode = false
        }

        if (target != Screen.PLAYER) channelBanner.visibility = View.GONE
        urlScreen.visibility = if (target == Screen.URL) View.VISIBLE else View.GONE
        playerScreen.visibility = if (target == Screen.URL) View.GONE else View.VISIBLE
        browserOverlay.visibility = if (target == Screen.LIST) View.VISIBLE else View.GONE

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
            screen == Screen.PLAYER && transportOverlay.visibility == View.VISIBLE ->
                focusTransportControl()
            else -> when (screen) {
                Screen.URL -> focusUrlInput()
                Screen.LIST -> restoreListSelection()
                Screen.PLAYER -> playerInputLayer.requestFocus()
            }
        }
    }

    private fun playerSurfaceVisible(): Boolean =
        screen == Screen.PLAYER || screen == Screen.LIST

    private fun focusSettingsRow() {
        val count = settingsList.childCount
        if (count == 0) {
            settingsOverlay.requestFocus()
            return
        }
        val start = lastSettingsFocusIndex.coerceIn(0, count - 1)
        for (index in start until count) {
            val child = settingsList.getChildAt(index)
            if (child.isFocusable) {
                child.requestFocus()
                return
            }
        }
        for (index in start - 1 downTo 0) {
            val child = settingsList.getChildAt(index)
            if (child.isFocusable) {
                child.requestFocus()
                return
            }
        }
        settingsOverlay.requestFocus()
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
            // "All sources" has no address box of its own.
            val input = urlInputs.getOrElse(activeSource) { urlInput }
            input.requestFocus()
            input.setSelection(input.text.length)
        }
    }

    private fun restoreListSelection() {
        if (browserRows.isEmpty) {
            if (isBrowserTopmost()) emptyMessage.requestFocus()
            return
        }

        // Select the playing channel when it is on screen, or the heading of its
        // folded group. A hidden group leaves the stream alone and lands on a
        // visible row.
        val display = browserRows.displayOf(currentIndex)
            ?: currentIndex.takeIf { it in channels.indices }
                ?.let { browserRows.headerDisplayOf(groupAssignments.getOrNull(it)) }
            ?: browserRows.displayOf(lastFocusedCanonical)
            ?: browserRows.firstChannelDisplay()
            ?: 0
        browserRows.canonicalAt(display)?.let {
            lastFocusedCanonical = it
            channelList.setItemChecked(display, true)
        }
        // Leave room above the playing channel, so followed and favorite games stay in view.
        channelList.setSelectionFromTop(display, (LIST_LEAD_DP * resources.displayMetrics.density).toInt())
        if (isBrowserTopmost()) channelList.requestFocus()
    }

    private fun onBrowserRowSelected(position: Int) {
        browserRows.canonicalAt(position)?.let { lastFocusedCanonical = it }
    }

    private fun isBrowserTopmost(): Boolean =
        !destroyed &&
            screen == Screen.LIST &&
            settingsOverlay.visibility != View.VISIBLE &&
            diagnosticsOverlay.visibility != View.VISIBLE &&
            contextOverlay.visibility != View.VISIBLE &&
            transportOverlay.visibility != View.VISIBLE

    private fun refreshChannels() {
        val player = controller ?: return
        val snapshot = player.readPlaylist()
        channels = snapshot.labels
        // A stopped (failed) playlist reports no position; keep the channel we
        // were on so it can be reconnected.
        currentIndex = snapshot.currentIndex.takeIf { it >= 0 }
            ?: currentIndex.takeIf { it in channels.indices }
            ?: -1
        // A playlist replacement can invalidate old canonical positions.
        channelRecall.retainValid { entry -> entry.canonicalIndex in channels.indices }
        // Raw URLs stay in memory for metadata matching only. They are never
        // rendered or logged.
        playlistUrls = try {
            player.readPlaylistUrls()
        } catch (_: Throwable) {
            emptyList()
        }
        recomputeGroups()

        if (screen == Screen.LIST) {
            applyChannelsToAdapter()
            restoreListSelection()
        }
    }

    private fun recomputeGroups() {
        val metadata = groupMetadata
        channelEntries = if (metadata == null || playlistUrls.isEmpty()) {
            emptyList()
        } else {
            try {
                PlaylistGroupMatcher.entriesFor(playlistUrls, metadata)
            } catch (_: Throwable) {
                emptyList()
            }
        }
        groupAssignments = List(channels.size) { index -> channelEntries.getOrNull(index)?.group }
    }

    private fun visibleChannelRows(searching: Boolean = true): ChannelBrowserRows {
        val hiddenGroups = groupSettings.hiddenGroups()
        val query = if (searching) searchQuery else ""
        val marked = favorites.mapNotNull { favorite ->
            val index = favorite.indexIn(playlistUrls, channels, activeSource)
            // The second-stream chooser can only offer what is loaded.
            if (index == null && secondaryBrowserMode) null
            else ChannelBrowserRow.FavoriteChannel(favorite, index)
        }
        return ChannelBrowserRowMapper.build(
            labels = channels,
            groups = groupAssignments,
            isCollapsed = { group -> activeSource to group in collapsedGroups },
            isGroupVisible = { group ->
                if (group == null) {
                    groupSettings.isUngroupedVisible()
                } else {
                    group !in hiddenGroups
                }
            },
            isChannelVisible = { query.isEmpty() || ChannelSearch.matches(channels[it], query) },
        ).let { rows ->
            // Results are a plain list; the favourites and followed groups would only repeat them.
            if (query.isNotEmpty()) return@let rows
            rows.withFavorites(marked, favoritesCollapsed).withFollowed(
            FollowedTeams.channels(channels, followedTeams)
                .filter { index -> groupAssignments.getOrNull(index)?.let { it !in hiddenGroups } != false }
                .map { ChannelBrowserRow.FollowedChannel(it, channels[it]) },
                followedCollapsed,
            )
        }
    }

    private fun showSearch() {
        val input = EditText(this).apply {
            setText(searchQuery)
            setSelection(text.length)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            hint = getString(R.string.search_hint)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.search_title)
            .setView(input)
            .setPositiveButton(R.string.search_go) { _, _ -> applySearch(input.text.toString()) }
            .setNeutralButton(R.string.search_clear) { _, _ -> applySearch("") }
            .setNegativeButton(R.string.update_later, null)
            .create()
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) {
                applySearch(input.text.toString())
                dialog.dismiss()
                true
            } else {
                false
            }
        }
        dialog.show()
        input.requestFocus()
    }

    private fun applySearch(text: String) {
        searchQuery = text.trim()
        applyChannelsToAdapter()
        val first = browserRows.firstChannelDisplay() ?: 0
        channelList.setSelection(first)
        channelList.requestFocus()
    }

    private fun toggleFollowedGroup() {
        followedCollapsed = !followedCollapsed
        applyChannelsToAdapter()
        channelList.setSelection(0)
    }

    private fun toggleFavoritesGroup() {
        favoritesCollapsed = !favoritesCollapsed
        applyChannelsToAdapter()
        channelList.setSelection(0)
    }

    /** Long OK adds the channel to the favourites, or takes it out again. */
    private fun toggleFavorite(position: Int): Boolean {
        val row = browserRows.rowAt(position)
        val existing = when (row) {
            is ChannelBrowserRow.FavoriteChannel -> row.favorite
            is ChannelBrowserRow.Channel -> favorites.firstOrNull {
                it.indexIn(playlistUrls, channels, activeSource) == row.canonicalIndex
            }
            else -> return false
        }
        val updated = if (existing != null) {
            favorites - existing
        } else {
            val index = (row as ChannelBrowserRow.Channel).canonicalIndex
            val url = playlistUrls.getOrNull(index)?.takeIf { it.isNotEmpty() } ?: return true
            favorites + Favorite(url, row.label, activeSource)
        }
        if (!favoritesStore.save(updated)) {
            Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
            return true
        }
        favorites = updated
        val top = channelList.getChildAt(position - channelList.firstVisiblePosition)?.top ?: 0
        applyChannelsToAdapter()
        // Stay on the same channel although the group above it changed size.
        val target = (row as? ChannelBrowserRow.Channel)
            ?.let { browserRows.displayOf(it.canonicalIndex) }
            ?: position.coerceAtMost(channelAdapter.count - 1)
        channelList.setSelectionFromTop(target, top)
        val message = if (existing != null) R.string.favorite_removed else R.string.favorite_added
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        return true
    }

    private fun chooseFavorite(row: ChannelBrowserRow.FavoriteChannel) {
        val index = row.canonicalIndex
        if (index != null) return onBrowserChannelChosen(index)
        val source = row.favorite.source
        val available = source != activeSource &&
            if (source == SavedUrlStore.ALL) hasTwoSources() else savedUrls.load(source).isNotBlank()
        if (available) {
            switchTo(source, row.favorite.url)
        } else {
            Toast.makeText(this, R.string.favorite_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleGroup(group: String?) {
        val key = activeSource to group
        if (!collapsedGroups.remove(key)) collapsedGroups.add(key)
        applyChannelsToAdapter()
        // Stay on the heading that was just pressed.
        browserRows.headerDisplayOf(group)?.let(channelList::setSelection)
    }

    private fun applyChannelsToAdapter() {
        browserRows = visibleChannelRows()

        updateBrowserHeader()
        sourceButton.visibility =
            if (!secondaryBrowserMode && hasTwoSources()) View.VISIBLE else View.GONE
        sourceButton.text = getString(R.string.source_button, sourceName(activeSource))

        val hasChannels = !browserRows.isEmpty
        channelList.visibility = if (hasChannels) View.VISIBLE else View.GONE
        emptyMessage.visibility = if (hasChannels) View.GONE else View.VISIBLE
        if (!hasChannels) {
            emptyMessage.setText(
                if (channels.isEmpty()) R.string.channels_empty else R.string.channels_all_hidden,
            )
        }

        val starred = favorites.mapNotNullTo(HashSet()) {
            it.indexIn(playlistUrls, channels, activeSource)
        }
        channelAdapter.submit(browserRows, currentIndex, starred)
    }

    private fun updateBrowserHeader() {
        listHeader.text = when {
            secondaryBrowserMode -> getString(R.string.second_stream_browser_header)
            searchQuery.isNotEmpty() ->
                getString(R.string.search_results, searchQuery, browserRows.channelCount)
            browserRows.isEmpty -> getString(R.string.channels_header)
            else -> getString(R.string.channels_header_count, browserRows.totalCount)
        }
    }

    private fun openBrowser() {
        if (destroyed) return
        if (!streamLoaded) {
            showScreen(Screen.URL)
            return
        }
        secondaryBrowserMode = false
        searchQuery = ""
        refreshEpgIfStale()
        hidePlayerControls()
        refreshChannels()
        showScreen(Screen.LIST)
        refreshPlaylist(staleAfterMs())
    }

    /**
     * Reuses the grouped channel browser to choose the experimental second
     * stream. Selecting a row loads that canonical entry URL into the secondary
     * controller; the main channel, currentIndex and recall history stay put.
     */
    private fun openSecondaryBrowser() {
        if (destroyed || screen != Screen.PLAYER) return
        if (!streamLoaded || channels.isEmpty()) {
            secondStream.showUnavailable()
            return
        }
        hideContextMenu()
        secondaryBrowserMode = true
        hidePlayerControls()
        refreshChannels()
        showScreen(Screen.LIST)
    }

    private fun cancelSecondaryBrowser() {
        if (destroyed) return
        secondaryBrowserMode = false
        showScreen(Screen.PLAYER)
    }

    private fun onBrowserChannelChosen(canonicalIndex: Int) {
        // A game that has not begun cannot play yet; a second press tries anyway.
        val upcoming = channelProgramme(canonicalIndex) as? ProgrammeLine.Upcoming
        val bridged = BridgeChannel.parse(playlistUrls.getOrNull(canonicalIndex))
        if (upcoming != null && bridged != null) {
            offerUpcoming(canonicalIndex, bridged, upcoming.start)
            return
        }
        openChosenChannel(canonicalIndex, upcoming)
    }

    /** A stream-bridge game that has not begun can be scheduled, or opened anyway. */
    private fun offerUpcoming(index: Int, channel: BridgeChannel, start: Long) {
        val title = channels.getOrNull(index).orEmpty()
        val time = android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(start))
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(getString(R.string.upcoming_starts, time))
            .setPositiveButton(R.string.upcoming_record) { _, _ -> recordGame(channel, title) }
            .setNeutralButton(R.string.upcoming_open) { _, _ -> openChosenChannel(index, null) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus()
    }

    private fun openChosenChannel(canonicalIndex: Int, upcoming: ProgrammeLine.Upcoming?) {
        val now = SystemClock.elapsedRealtime()
        if (upcoming != null && !(upcomingTapIndex == canonicalIndex && now - upcomingTapAt < 4_000L)) {
            upcomingTapIndex = canonicalIndex
            upcomingTapAt = now
            Toast.makeText(
                this,
                getString(
                    R.string.upcoming_not_yet,
                    android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(upcoming.start)),
                ),
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        if (secondaryBrowserMode) {
            chooseSecondaryChannel(canonicalIndex)
        } else {
            selectChannel(canonicalIndex)
        }
    }

    private fun chooseSecondaryChannel(canonicalIndex: Int) {
        val index = SecondStreamTargets.chosen(canonicalIndex, channels.size)
        secondaryBrowserMode = false
        showScreen(Screen.PLAYER)
        if (index == null) {
            // A stale manual secondary choice still invalidates any in-flight
            // swap; it must not be confirmed by the swap's later callback.
            streamSwap.cancel()
            pendingSecondary = null
            loadedSecondary = null
            secondStream.showUnavailable()
            return
        }
        startSecondaryStream(index)
    }

    private fun startSecondaryStream(canonicalIndex: Int) {
        // Choosing a secondary source manually invalidates any pending swap
        // transaction; the new inset load owns its own identity.
        streamSwap.cancel()
        // Canonical playlist URLs are used exactly as mpv resolved them. They
        // are internal metadata only: never rendered, logged or persisted.
        val url = playlistUrls.getOrNull(canonicalIndex).orEmpty()
        if (url.isBlank()) {
            pendingSecondary = null
            loadedSecondary = null
            secondStream.showUnavailable()
            return
        }
        val playlistId = try {
            controller?.readPlaylistEntryId(canonicalIndex)
        } catch (_: Throwable) {
            null
        }
        // Record the identity only when the secondary FILE_LOADED arrives; a
        // failed or ended load can therefore never become a swap target.
        pendingSecondary = StreamIdentity(
            canonicalIndex = canonicalIndex,
            playlistId = playlistId,
            url = url,
        )
        secondStream.show(url)
    }

    // --- Group metadata -----------------------------------------------------

    private fun loadGroupMetadata(url: String, keepShown: Boolean = false) {
        if (keepShown) {
            // Groups and guide stay on screen until the new ones arrive.
            groupGeneration++
            groupLoader?.cancel()
        } else {
            cancelGroupLoad()
            groupMetadata = null
            groupAssignments = emptyList()
        }
        groupLoadUrl = url
        val generation = groupGeneration

        if (!isHttpUrl(url) && !url.startsWith(uploadDirectory.path)) {
            onGroupsUpdated()
            return
        }

        val loader = groupLoader ?: PlaylistGroupLoader().also { groupLoader = it }
        loader.load(url) { metadata ->
            uiHandler.post {
                if (destroyed ||
                    generation != groupGeneration ||
                    groupLoadUrl != url
                ) {
                    return@post
                }
                groupMetadata = metadata
                recomputeGroups()
                onGroupsUpdated()
                loadEpg()
            }
        }
    }

    private fun cancelGroupLoad() {
        groupGeneration++
        groupLoadUrl = null
        groupMetadata = null
        groupLoader?.cancel()
        channelEntries = emptyList()
        epgGuides.fill(null)
        epgLoadedAt = 0L
        epgLoaders.forEach { it?.cancel() }
    }

    // --- Programme guide ----------------------------------------------------

    /** The source's own guide URL wins over the one named in its playlist. */
    private fun loadEpg() {
        val metadata = groupMetadata ?: return
        if (metadata.entries.isEmpty()) return
        val all = activeSource == SavedUrlStore.ALL
        val merged = groupLoadUrl
        for (source in if (all) 0 until SavedUrlStore.SOURCES else activeSource..activeSource) {
            val saved = savedUrls.loadEpg(source)
            val url = when {
                saved.isNotBlank() -> resolveSource(saved)
                viaFile(activeSource) && merged != null -> runCatching {
                    File(merged).useLines { PlaylistMerger.epgUrl(it, source) }
                }.getOrNull().orEmpty()
                else -> metadata.epgUrl.orEmpty()
            }
            if (url.isBlank()) continue
            epgLoadedAt = SystemClock.elapsedRealtime()
            val loader = epgLoaders[source]
                ?: EpgLoader(File(cacheDir, "epg")).also { epgLoaders[source] = it }
            loader.load(url, metadata.entries) { guide ->
                if (destroyed) return@load
                epgGuides[source] = guide
                if (screen == Screen.LIST) channelAdapter.notifyDataSetChanged()
                updateTransport()
            }
        }
    }

    private fun refreshEpgIfStale() {
        if (epgLoadedAt > 0L && SystemClock.elapsedRealtime() - epgLoadedAt > EPG_REFRESH_MS) {
            loadEpg()
        }
    }

    private fun savedListFile(source: Int) = File(cacheDir, "lastgood_$source.m3u")

    /** Keeps a copy of a playlist that loaded, to show if the provider cannot be reached later. */
    private fun saveListCopy() {
        val source = activeSource
        if (savedListSaved || source == SavedUrlStore.ALL || viaFile(source) || playlistUrls.size <= 1) return
        savedListSaved = true
        val merger = sourceMerger ?: SourceMerger().also { sourceMerger = it }
        merger.merge(listOf(sourceAddress(source)), savedListFile(source), keepExisting = true) {}
    }

    /** When a source cannot be loaded, shows the copy saved earlier. True if it started. */
    private fun useSavedList(): Boolean {
        val source = activeSource
        val saved = savedListFile(source)
        if (channels.isNotEmpty() || source == SavedUrlStore.ALL || viaFile(source)) return false
        if (!saved.isFile || currentUrl == saved.path) return false
        toast(R.string.using_saved_list)
        startPlayback(saved.path)
        return true
    }

    private fun channelProgramme(index: Int): ProgrammeLine? {
        val label = channels.getOrNull(index) ?: return null
        return ProgrammeLine.describe(label, nowNext(index), System.currentTimeMillis())
    }

    /** The second line of a channel: what is on, how long a game has run, or when it starts. */
    private fun programmeText(index: Int): String? = when (val line = channelProgramme(index)) {
        is ProgrammeLine.Title -> line.text
        is ProgrammeLine.Started -> getString(R.string.programme_started, duration(line.minutes))
        is ProgrammeLine.Upcoming -> getString(
            R.string.programme_starts,
            android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(line.start)),
            duration(line.minutesUntil),
        )
        null -> null
    }

    /** The list's second line; the start time itself is in the badge beside it. */
    private fun rowDetail(index: Int): String? = when (val line = channelProgramme(index)) {
        is ProgrammeLine.Upcoming -> getString(R.string.programme_in, duration(line.minutesUntil))
        is ProgrammeLine.Started -> getString(R.string.programme_elapsed, duration(line.minutes))
        else -> programmeText(index)
    }

    private fun rowStatus(index: Int): ChannelBrowserAdapter.Status? = when (val line = channelProgramme(index)) {
        is ProgrammeLine.Started -> ChannelBrowserAdapter.Status(getString(R.string.badge_live), true)
        is ProgrammeLine.Upcoming -> ChannelBrowserAdapter.Status(
            android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(line.start)),
            false,
        )
        else -> null
    }

    private fun duration(minutes: Int): String = when {
        minutes < 60 -> getString(R.string.duration_minutes, minutes)
        minutes < 24 * 60 -> getString(R.string.duration_hours, minutes / 60, minutes % 60)
        else -> getString(R.string.duration_days, minutes / (24 * 60))
    }

    private fun nowNext(index: Int): NowNext? {
        val entry = channelEntries.getOrNull(index) ?: return null
        val time = System.currentTimeMillis()
        return epgGuides.firstNotNullOfOrNull { it?.nowNext(entry, time) }
    }

    private fun programmeLine(index: Int): String? {
        val guide = nowNext(index) ?: return null
        val clock = DateFormat.getTimeFormat(this)
        return listOfNotNull(
            guide.now?.let { getString(R.string.epg_now, it.title, clock.format(Date(it.stop))) },
            guide.next?.let { getString(R.string.epg_next, clock.format(Date(it.start)), it.title) },
        ).joinToString("   ·   ")
    }

    private fun onGroupsUpdated() {
        if (settingsOverlay.visibility == View.VISIBLE) {
            rebuildSettingsPreservingFocus()
        }
        if (screen == Screen.LIST) {
            applyChannelsToAdapter()
            restoreListSelection()
        }
    }

    private fun observedGroupNames(): List<String> {
        val ordered = LinkedHashSet<String>()
        groupAssignments.forEach { group ->
            group?.takeIf { it.isNotBlank() }?.let(ordered::add)
        }
        groupSettings.hiddenGroups()
            .filter { it.isNotBlank() && it !in ordered }
            .sorted()
            .forEach(ordered::add)
        return ordered.toList()
    }

    private fun isHttpUrl(raw: String): Boolean {
        val value = raw.trim().lowercase()
        return value.startsWith("http://") || value.startsWith("https://")
    }

    private fun showPlayerLoading(messageRes: Int) {
        clearPendingPlaybackState()
        hidePlayerControls()
        showSplash(true)
        playerProgress.visibility = View.VISIBLE
        playerMessage.setText(messageRes)
        retryButton.visibility = View.GONE
        editButton.visibility = View.GONE
        playerOverlay.visibility = View.VISIBLE
        requestTopmostFocus()
    }

    /** While a playlist loads, the logo replaces the panel over the video. */
    private fun showSplash(visible: Boolean) {
        findViewById<View>(R.id.splashBrand).visibility = if (visible) View.VISIBLE else View.GONE
        findViewById<View>(R.id.playerPanel).setBackgroundResource(
            if (visible) 0 else R.drawable.panel_background,
        )
        findViewById<View>(R.id.playerOverlay).setBackgroundResource(
            if (visible) R.color.bg else R.color.scrim,
        )
    }

    /** A channel change keeps the picture: a spinner and the channel name. */
    private fun showChannelSwitching() {
        cancelReconnect()
        clearPendingPlaybackState()
        hidePlayerControls()
        playerOverlay.visibility = View.GONE
        channelSpinner.visibility = View.VISIBLE
        showChannelBanner()
        requestTopmostFocus()
    }

    private fun showChannelBanner() {
        val name = channels.getOrNull(currentIndex) ?: return
        val now = nowNext(currentIndex)?.now?.title
        channelBanner.text = if (now == null) name else "$name\n$now"
        uiHandler.removeCallbacks(bannerHider)
        if (display.bannerSeconds == 0) {
            channelBanner.visibility = View.GONE
            return
        }
        channelBanner.visibility = View.VISIBLE
        uiHandler.postDelayed(bannerHider, display.bannerSeconds * 1_000L)
    }

    private fun stepChannel(delta: Int) {
        if (destroyed || screen != Screen.PLAYER || streamSwap.isSwapping) return
        val rows = visibleChannelRows(searching = false)
        val order = rows.rows.indices.mapNotNull(rows::canonicalAt)
        val target = ChannelStep.target(order, currentIndex, delta) ?: return
        selectChannel(target)
    }

    private fun showPlayerFailure(messageRes: Int) {
        showSplash(false)
        clearPendingPlaybackState()
        hidePlayerControls()
        channelSpinner.visibility = View.GONE
        playerProgress.visibility = View.GONE
        playerMessage.setText(messageRes)
        explainFailure { reason ->
            if (screen == Screen.PLAYER && retryButton.visibility == View.VISIBLE) {
                playerMessage.text = "${getString(messageRes)}\n$reason"
            }
        }
        retryButton.setText(R.string.retry)
        retryButton.visibility = View.VISIBLE
        editButton.visibility = View.VISIBLE
        playerOverlay.visibility = View.VISIBLE
        requestTopmostFocus()
    }

    private fun bridgeChannel(): BridgeChannel? = BridgeChannel.parse(playlistUrls.getOrNull(currentIndex))

    private fun bridgeClient(): BridgeClient = bridge ?: BridgeClient().also { bridge = it }

    /**
     * For a stream-bridge channel, asks the bridge why it is not playing and passes the
     * answer on; says nothing for other sources or when nothing is wrong.
     */
    private fun explainFailure(show: (String) -> Unit) {
        val channel = bridgeChannel() ?: return
        val token = ++failureReasonToken
        val index = currentIndex
        bridgeClient().reason(channel) { reason, provider ->
            if (destroyed || token != failureReasonToken || index != currentIndex) return@reason
            val text = when (reason) {
                BridgeReason.NOT_STARTED -> getString(R.string.reason_not_started)
                BridgeReason.ENDED -> getString(R.string.reason_ended)
                BridgeReason.STRUGGLING -> getString(R.string.reason_struggling)
                BridgeReason.BRIDGE_DOWN -> getString(R.string.reason_bridge_down)
                BridgeReason.UNKNOWN_CHANNEL -> getString(R.string.reason_unknown)
                BridgeReason.NONE -> null
            }
            if (text != null) show(if (provider != null) "$text ($provider)" else text)
        }
    }

    private fun recordThisGame() {
        val channel = bridgeChannel() ?: return
        recordGame(channel, channels.getOrNull(currentIndex).orEmpty())
    }

    private fun recordGame(channel: BridgeChannel, title: String) {
        bridgeClient().record(channel, title) { result ->
            if (destroyed) return@record
            toast(
                when (result) {
                    BridgeClient.Recording.STARTED -> R.string.record_started
                    BridgeClient.Recording.SCHEDULED -> R.string.record_scheduled
                    BridgeClient.Recording.ALREADY -> R.string.record_already
                    BridgeClient.Recording.UNAVAILABLE -> R.string.record_unavailable
                    BridgeClient.Recording.FAILED -> R.string.record_failed
                },
            )
        }
    }

    private fun showPlayerEnded() {
        showSplash(false)
        clearPendingPlaybackState()
        hidePlayerControls()
        channelSpinner.visibility = View.GONE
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
        channelSpinner.visibility = View.GONE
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
        refreshEpgIfStale()
        transportOverlay.visibility = View.VISIBLE
        channelBanner.visibility = View.GONE
        startTransportTicker()
        scheduleTransportHide()
        playPauseButton.post {
            if (!destroyed && transportOverlay.visibility == View.VISIBLE) {
                playPauseButton.requestFocus()
            }
        }
    }

    private fun scheduleTransportHide() {
        uiHandler.removeCallbacks(transportHider)
        uiHandler.postDelayed(transportHider, display.controlsSeconds * 1_000L)
    }

    private fun hideTransport() {
        uiHandler.removeCallbacks(transportHider)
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
        updateCompactStats()
        recordButton.visibility = if (bridgeChannel() != null) View.VISIBLE else View.GONE
        // When the guide only repeats the game's name, say how far in it is instead.
        val programme = if (channelProgramme(currentIndex) is ProgrammeLine.Started) {
            programmeText(currentIndex)
        } else {
            programmeLine(currentIndex)
        }
        if (transportEpg.text.toString() != programme.orEmpty()) transportEpg.text = programme
        transportEpg.visibility = if (programme == null) View.GONE else View.VISIBLE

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

        // Without seeking (live streams) the seek buttons go away and the
        // timeline is only an indicator.
        val seekVisibility = if (lastSeekable) View.VISIBLE else View.GONE
        if (!lastSeekable &&
            (currentFocus === rewindButton || currentFocus === forwardButton ||
                currentFocus === transportProgress)
        ) {
            playPauseButton.requestFocus()
        }
        rewindButton.visibility = seekVisibility
        forwardButton.visibility = seekVisibility
        transportProgress.isFocusable = lastSeekable
        if (!lastSeekable) {
            transportPosition.text = ""
            transportDuration.setText(R.string.transport_live)
            transportDuration.setTextColor(getColor(R.color.error))
            transportProgress.progress = SEEK_MAX
        } else {
            transportDuration.setTextColor(getColor(R.color.text))
            val fraction = ((position ?: 0.0) / (duration ?: 1.0)).coerceIn(0.0, 1.0)
            transportProgress.progress = (fraction * SEEK_MAX).roundToInt()
        }
        transportProgress.contentDescription = getString(
            R.string.transport_seek_description,
            transportPosition.text,
            transportDuration.text,
        )
    }

    /** Only the picture height; bitrates live in the Statistics panel. */
    private fun updateCompactStats() {
        val resolution = try {
            controller?.readCompactPlaybackStats()?.resolution
        } catch (_: Throwable) {
            null
        }
        val height = resolution?.substringAfter('x', "")?.toIntOrNull()
        val text = if (height == null) "" else "${height}p"
        if (transportStats.text.toString() != text) transportStats.text = text
        val indicators = controller?.readIndicators().orEmpty()
        val line = findViewById<TextView>(R.id.transportIndicators)
        if (line.text.toString() != indicators) line.text = indicators
    }

    private fun updatePlayPause(paused: Boolean) {
        playPauseButton.setCompoundDrawablesWithIntrinsicBounds(
            0,
            if (paused) R.drawable.ic_play else R.drawable.ic_pause,
            0,
            0,
        )
        val description = getString(
            if (paused) R.string.transport_play_description
            else R.string.transport_pause_description,
        )
        playPauseButton.setText(if (paused) R.string.bar_play else R.string.bar_pause)
        playPauseButton.contentDescription = description
        playPauseButton.tooltipText = description
    }

    /** The fixed ±10 s timeline step; seeking stays no-op when unseekable. */
    private fun seekFromTimeline(deltaSeconds: Int) {
        if (!lastSeekable) return
        controller?.seekRelative(deltaSeconds)
        updateTransport()
    }

    private fun openChannelsFromPlayer() {
        if (destroyed || screen != Screen.PLAYER) return
        openBrowser()
    }

    private fun showTrackMenu() {
        if (destroyed || screen != Screen.PLAYER) return
        // Loading and error states always win; no shortcut may open behind them.
        if (playerOverlay.visibility == View.VISIBLE) return
        if (settingsOverlay.visibility == View.VISIBLE) return
        if (diagnosticsOverlay.visibility == View.VISIBLE) return
        refreshMenuTracks()
        menuOpenedFromBar = false
        menuLevel = MenuLevel.MAIN
        contextOverlay.visibility = View.VISIBLE
        showMenuMain()
    }

    /** Follow and More on the bar open the menu, and Back closes it to the video. */
    private fun openMenuFromBar(show: () -> Unit) {
        hideTransport()
        showTrackMenu()
        if (contextOverlay.visibility == View.VISIBLE) show()
    }

    /** The bar's audio and subtitle buttons open that list directly. */
    private fun showTrackCategory(kind: TrackKind) {
        hideTransport()
        showTrackMenu()
        if (contextOverlay.visibility != View.VISIBLE) return
        menuOpenedFromBar = true
        showMenuCategory(kind)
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

    private fun showMenuTeams(selection: Int = 0) {
        menuLevel = MenuLevel.TEAMS
        contextTitle.setText(R.string.teams_title)
        populateMenu(teamMenuRows(), selection)
    }

    /** The sides of the playing game, then every team already followed, each one a switch. */
    private fun teamMenuRows(): List<MenuRow> {
        val playing = channels.getOrNull(currentIndex)?.let(FollowedTeams::teamsIn).orEmpty()
        val all = (playing + followedTeams).distinctBy { it.lowercase() }
        if (all.isEmpty()) return listOf(MenuRow(getString(R.string.teams_none), null))
        return all.mapIndexed { index, team ->
            val on = followedTeams.any { it.equals(team, ignoreCase = true) }
            MenuRow(getString(if (on) R.string.team_following else R.string.team_not_following, team)) {
                followedTeams = if (on) {
                    followedTeams.filterNot { it.equals(team, ignoreCase = true) }.toSet()
                } else {
                    followedTeams + team
                }
                if (!followedStore.save(followedTeams)) toast(R.string.settings_save_failed)
                applyChannelsToAdapter()
                showMenuTeams(index)
            }
        }
    }

    private fun showMenuSecondStream() {
        menuLevel = MenuLevel.SECOND_STREAM
        contextTitle.setText(R.string.second_stream_title)
        populateMenu(secondStreamMenuRows(), 0)
    }

    private fun secondStreamMenuRows(): List<MenuRow> {
        val rows = ArrayList<MenuRow>(3)
        previousSecondaryTarget()?.let { target ->
            rows.add(
                MenuRow(getString(R.string.second_stream_previous)) {
                    startSecondaryFromPrevious(target)
                },
            )
        }
        rows.add(
            MenuRow(getString(R.string.second_stream_choose)) {
                openSecondaryBrowser()
            },
        )
        rows.add(
            MenuRow(getString(R.string.second_stream_close)) {
                closeSecondStream()
            },
        )
        return rows
    }

    private fun previousSecondaryTarget(): RecalledChannel? {
        val target = SecondStreamTargets.previous(channelRecall, channels.size) ?: return null
        val currentId = try {
            controller?.readPlaylistEntryId(target.canonicalIndex)
        } catch (_: Throwable) {
            null
        }
        if (target.playlistId != null && currentId != target.playlistId) return null
        return target
    }

    private fun startSecondaryFromPrevious(target: RecalledChannel) {
        dismissTrackMenu()
        startSecondaryStream(target.canonicalIndex)
    }

    private fun closeSecondStream() {
        secondStream.close()
        dismissTrackMenu()
    }

    private fun mainMenuRows(): List<MenuRow> {
        val visible = menuSettings.visibleFeatures().toSet()

        val game = ArrayList<MenuRow>()
        if (bridgeChannel() != null) {
            game.add(
                MenuRow(getString(R.string.menu_record), {
                    hideContextMenu()
                    recordThisGame()
                }, R.drawable.ic_record),
            )
        }
        game.add(
            MenuRow(getString(R.string.menu_teams), { showMenuTeams() }, R.drawable.ic_follow, followedTeams.size.toString()),
        )

        val picture = ArrayList<MenuRow>()
        for (kind in menuKindOrder()) {
            if (kind.contextMenuFeature !in visible) continue
            picture.add(
                MenuRow(
                    getString(categoryTitleRes(kind)),
                    { showMenuCategory(kind) },
                    when (kind) {
                        TrackKind.AUDIO -> R.drawable.ic_audio
                        TrackKind.SUBTITLE -> R.drawable.ic_tracks
                        else -> R.drawable.ic_video
                    },
                    selectionLabel(kind),
                ),
            )
        }
        if (ContextMenuFeature.SECOND_STREAM in visible) {
            picture.add(MenuRow(getString(R.string.menu_second_stream), { showMenuSecondStream() }, R.drawable.ic_pip))
        }

        val app = ArrayList<MenuRow>()
        if (ContextMenuFeature.CHANNELS in visible) {
            val count = if (channels.isEmpty()) {
                getString(R.string.menu_channel_none)
            } else {
                getString(R.string.menu_channel_count, channels.size)
            }
            app.add(MenuRow(getString(R.string.menu_channels), { openChannelsFromPlayer() }, R.drawable.ic_channels, count))
        }
        if (hasTwoSources()) {
            val other = getString(R.string.source_switch, sourceName(nextSource()))
            app.add(MenuRow(other, { switchSource() }, R.drawable.ic_swap))
        }
        app.add(MenuRow(getString(R.string.menu_reload_playlist), { reloadPlaylist() }, R.drawable.ic_reload))
        if (ContextMenuFeature.STREAM_INFORMATION in visible) {
            app.add(
                MenuRow(getString(R.string.menu_stream_information), {
                    showDiagnostics(DiagnosticsMode.STREAM_INFORMATION)
                }, R.drawable.ic_info),
            )
        }
        if (ContextMenuFeature.STATISTICS in visible) {
            app.add(
                MenuRow(getString(R.string.menu_statistics), {
                    showDiagnostics(DiagnosticsMode.STATISTICS)
                }, R.drawable.ic_stats),
            )
        }
        // Settings is never filtered: it is the way back to hidden entries.
        app.add(MenuRow(getString(R.string.menu_settings), { openSettings(SettingsReturn.MENU) }, R.drawable.ic_settings))
        app.add(MenuRow(getString(R.string.menu_change_url), { changeUrl() }, R.drawable.ic_link))
        app.add(
            MenuRow(getString(R.string.menu_check_updates), {
                hideContextMenu()
                checkForUpdate(asked = true)
            }, R.drawable.ic_update),
        )

        val rows = ArrayList<MenuRow>()
        for ((title, section) in listOf(
            R.string.menu_section_game to game,
            R.string.menu_section_picture to picture,
            R.string.menu_section_app to app,
        )) {
            if (section.isEmpty()) continue
            rows.add(MenuRow(getString(title), null, header = true))
            rows.addAll(section)
        }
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
            // Direct output cannot draw subtitles: draw normally while they are on.
            if (kind == TrackKind.SUBTITLE && VideoOutputStore(this).isDirect()) {
                val off = choice.propertyValue == "no"
                controller?.setDirectVideo(off)
                if (!off) toast(R.string.subtitles_need_standard)
            }
        }
        if (menuOpenedFromBar) dismissTrackMenu() else showMenuMain()
    }

    private fun populateMenu(rows: List<MenuRow>, selection: Int) {
        var target = selection.coerceIn(0, maxOf(rows.lastIndex, 0))
        while (target < rows.lastIndex && rows[target].header) target++
        contextAdapter.setNotifyOnChange(false)
        contextAdapter.clear()
        contextAdapter.addAll(rows)
        contextAdapter.notifyDataSetChanged()
        contextAdapter.setNotifyOnChange(true)
        contextList.setSelection(target)
        contextList.post {
            if (destroyed || contextOverlay.visibility != View.VISIBLE) return@post
            contextList.requestFocus()
            // Keep the section heading in view above the first row.
            if (target == 1 && rows.first().header) {
                contextList.setSelectionFromTop(target, (32 * resources.displayMetrics.density).toInt())
            } else {
                contextList.setSelection(target)
            }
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
        uiHandler.removeCallbacks(transportHider)
        stopTransportTicker()
        hideContextMenu()
        dismissSettings(restoreFocus = false)
        dismissDiagnostics(restoreFocus = false)
        transportOverlay.visibility = View.GONE
        cancelCenterPress()
        downDoubleTap.cancel()
    }

    // --- Settings and diagnostics windows ----------------------------------

    private fun buildSettingsRows() {
        settingsList.removeAllViews()
        val page = settingsPage
        settingsTitle.text = page ?: getString(R.string.settings_title)
        when (page) {
            null -> buildSettingsRoot()
            getString(R.string.settings_section_display) -> buildDisplayPage()
            getString(R.string.settings_section_picture) -> buildPicturePage()
            getString(R.string.settings_section_behavior) -> buildBehaviorPage()
            getString(R.string.settings_section_menu) -> buildMenuItemsPage()
            getString(R.string.settings_section_groups) -> buildGroupsPage()
            getString(R.string.settings_section_advanced) -> buildAdvancedPage()
            else -> MpvOptionCatalog.categories.firstOrNull { it.title == page }
                ?.options?.forEach(::addOptionRow)
        }
    }

    /** Opens a page, or with null returns to the category list. */
    private fun showSettingsPage(page: String?) {
        if (settingsPage == null) settingsRootFocusIndex = lastSettingsFocusIndex
        settingsPage = page
        lastSettingsFocusIndex = if (page == null) settingsRootFocusIndex else 0
        buildSettingsRows()
        findViewById<ScrollView>(R.id.settingsScroll).scrollTo(0, 0)
        settingsList.post { if (!destroyed) focusSettingsRow() }
    }

    private fun buildSettingsRoot() {
        val pages = MpvOptionCatalog.categories.map { it.title }.toMutableList()
        pages.add(1, getString(R.string.settings_section_picture))
        pages.add(0, getString(R.string.settings_section_display))
        pages.add(getString(R.string.settings_section_behavior))
        pages.add(getString(R.string.settings_section_menu))
        pages.add(getString(R.string.settings_section_groups))
        pages.add(getString(R.string.settings_section_advanced))
        pages.forEach { page -> addSettingsButton("$page  ›") { showSettingsPage(page) } }
    }

    private fun buildDisplayPage() {
        addDisplayRow(
            R.string.display_text_size,
            DisplaySettings.TEXT_SIZES,
            display.channelTextSp,
            { getString(R.string.display_text_size_value, it) },
        ) { copy(channelTextSp = it) }
        addDisplayRow(R.string.display_spacing, ListSpacing.entries, display.spacing, { it.label }) {
            copy(spacing = it)
        }
        addDisplayRow(
            R.string.display_programme,
            ProgrammeDisplay.entries,
            display.programme,
            { it.label },
        ) { copy(programme = it) }
        addDisplayRow(
            R.string.display_numbers,
            listOf(false, true),
            display.channelNumbers,
            { getString(if (it) R.string.display_on else R.string.display_off) },
        ) { copy(channelNumbers = it) }
        addDisplayRow(
            R.string.display_panel_width,
            DisplaySettings.PANEL_WIDTHS,
            display.panelWidthPercent,
            { getString(R.string.display_percent, it) },
        ) { copy(panelWidthPercent = it) }
        addDisplayRow(R.string.display_panel_side, PanelSide.entries, display.panelSide, { it.label }) {
            copy(panelSide = it)
        }
        addDisplayRow(
            R.string.display_panel_opacity,
            DisplaySettings.PANEL_OPACITIES,
            display.panelOpacityPercent,
            { getString(R.string.display_percent, it) },
        ) { copy(panelOpacityPercent = it) }
        addDisplayRow(
            R.string.display_banner,
            DisplaySettings.BANNER_SECONDS,
            display.bannerSeconds,
            { if (it == 0) getString(R.string.display_off) else getString(R.string.display_seconds, it) },
        ) { copy(bannerSeconds = it) }
        addDisplayRow(
            R.string.display_controls,
            DisplaySettings.CONTROLS_SECONDS,
            display.controlsSeconds,
            { getString(R.string.display_seconds, it) },
        ) { copy(controlsSeconds = it) }
        addSettingsButton(getString(R.string.display_reset)) { saveDisplay(DisplaySettings()) }
    }

    private fun <T> addDisplayRow(
        titleRes: Int,
        choices: List<T>,
        current: T,
        label: (T) -> String,
        change: DisplaySettings.(T) -> DisplaySettings,
    ) {
        val title = getString(titleRes)
        addSettingsButton(getString(R.string.menu_row_format, title, label(current))) {
            PictureSettingsDialog.showChoice(
                activity = this,
                title = title,
                labels = choices.map(label),
                checkedIndex = choices.indexOf(current),
            ) { index -> saveDisplay(display.change(choices[index])) }
        }
    }

    private fun saveDisplay(settings: DisplaySettings) {
        if (!displayStore.save(settings)) {
            Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        display = settings
        applyDisplaySettings()
        rebuildSettingsPreservingFocus()
    }

    private fun applyDisplaySettings() {
        channelAdapter.style = display
        channelList.dividerHeight = dp(display.spacing.dividerDp)

        val panel = findViewById<LinearLayout>(R.id.browserPanel)
        val spacer = findViewById<View>(R.id.browserSpacer)
        val row = panel.parent as LinearLayout
        val left = display.panelSide == PanelSide.LEFT
        if ((row.indexOfChild(panel) == 0) != left) {
            row.removeView(panel)
            row.addView(panel, if (left) 0 else row.childCount)
        }
        val share = display.panelWidthPercent / 100f
        (spacer.layoutParams as LinearLayout.LayoutParams).weight = 1f - share

        val compact = display.spacing == ListSpacing.COMPACT
        val outer = dp(if (compact) 12 else 24)
        val inner = dp(if (compact) 12 else 20)
        panel.layoutParams = (panel.layoutParams as LinearLayout.LayoutParams).apply {
            weight = share
            topMargin = outer
            bottomMargin = outer
            marginStart = if (left) dp(16) else dp(8)
            marginEnd = if (left) dp(8) else dp(16)
        }
        panel.setPadding(inner, inner, inner, inner)
        (panel.background.mutate() as? GradientDrawable)?.setColor(
            (display.panelOpacityPercent * 255 / 100 shl 24) or PANEL_RGB,
        )
    }

    private fun buildPicturePage() {
        val store = VideoOutputStore(this)
        val output = getString(
            if (store.isDirect()) R.string.video_output_direct else R.string.video_output_standard,
        )
        addSettingsButton(getString(R.string.menu_row_format, getString(R.string.video_output), output)) {
            val direct = !store.isDirect()
            if (!store.setDirect(direct)) {
                Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
            } else {
                controller?.setDirectVideo(direct)
                rebuildSettingsPreservingFocus()
            }
        }
        addSettingsInfo(R.string.video_output_hint)
        addSettingsButton(getString(R.string.picture_aspect_button, currentPicture.aspect.label)) {
            showPictureAspectDialog()
        }
        addSettingsButton(getString(R.string.picture_scale_button, currentPicture.scale.label)) {
            showPictureScaleDialog()
        }
        addSettingsButton(getString(R.string.picture_zoom_button, currentPicture.zoom.label)) {
            showPictureZoomDialog()
        }
        addSettingsButton(getString(R.string.picture_reset)) {
            resetPictureSettings()
        }
    }

    private fun buildBehaviorPage() {
        addSettingsCheckBox(
            label = getString(R.string.settings_double_down_swap),
            checked = behaviorSettings.doubleDownSwapsStreams(),
            onSave = { checked -> behaviorSettings.setDoubleDownSwapsStreams(checked) },
        )
        addSettingsInfo(R.string.settings_double_down_swap_hint)
    }

    private fun buildMenuItemsPage() {
        ContextMenuFeature.entries.forEach { feature ->
            addSettingsCheckBox(
                label = getString(featureLabelRes(feature)),
                checked = menuSettings.isVisible(feature),
                onSave = { checked -> menuSettings.setVisible(feature, checked) },
            )
        }
    }

    private fun buildGroupsPage() {
        addSettingsCheckBox(
            label = getString(R.string.settings_group_ungrouped),
            checked = groupSettings.isUngroupedVisible(),
            onSave = { checked -> groupSettings.setUngroupedVisible(checked) },
            onSaved = { onGroupVisibilityChanged() },
        )

        val groups = observedGroupNames()
        if (groups.isEmpty()) {
            addSettingsInfo(R.string.settings_groups_none)
        } else {
            val hidden = groupSettings.hiddenGroups()
            groups.forEach { group ->
                addSettingsCheckBox(
                    label = group,
                    checked = group !in hidden,
                    onSave = { checked -> groupSettings.setVisible(group, checked) },
                    onSaved = { onGroupVisibilityChanged() },
                )
            }
        }
        addSettingsInfo(R.string.settings_groups_hint)
    }

    private fun buildAdvancedPage() {
        addSettingsInfo(R.string.settings_advanced_hint)
        addSettingsButton(getString(R.string.settings_advanced_edit)) { editAdvancedOptions() }
        mpvOptions.advancedText().lineSequence()
            .filter { it.isNotBlank() }
            .forEach { line -> addSettingsText(line) }
        addSettingsButton(getString(R.string.settings_reset_all)) { confirmResetOptions() }
    }

    private fun addOptionRow(option: MpvOption) {
        val value = mpvOptions.value(option.name)
        val shown = when {
            value == null -> getString(R.string.settings_default)
            else -> option.choices.firstOrNull { it.value == value }?.label ?: value
        }
        addSettingsButton(getString(R.string.menu_row_format, option.title, shown)) {
            if (option.choices.isEmpty()) {
                editOptionText(option)
            } else {
                showOptionChoices(option)
            }
        }
    }

    private fun showOptionChoices(option: MpvOption) {
        val labels = listOf(getString(R.string.settings_default)) + option.choices.map { it.label }
        val value = mpvOptions.value(option.name)
        val checked = option.choices.indexOfFirst { it.value == value } + 1
        PictureSettingsDialog.showChoice(
            activity = this,
            title = option.title,
            labels = labels,
            checkedIndex = checked,
        ) { index ->
            saveOption(option.name, option.choices.getOrNull(index - 1)?.value)
        }
    }

    /** An empty entry returns the option to its default. */
    private fun editOptionText(option: MpvOption) {
        showTextDialog(option.title, option.hint, mpvOptions.value(option.name).orEmpty(), false) {
            saveOption(option.name, it.trim().takeIf(String::isNotEmpty))
        }
    }

    private fun saveOption(name: String, value: String?) {
        if (!mpvOptions.setValue(name, value)) {
            Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        controller?.applyUserOption(name, value)
        rebuildSettingsPreservingFocus()
    }

    private fun editAdvancedOptions() {
        val before = MpvConf.parse(mpvOptions.advancedText()).options
        showTextDialog(
            getString(R.string.settings_section_advanced),
            "deband=yes",
            mpvOptions.advancedText(),
            true,
        ) { text ->
            if (!mpvOptions.setAdvancedText(text)) {
                Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
                return@showTextDialog
            }
            val parsed = MpvConf.parse(text)
            // Restore removed lines first, then apply what is there now.
            (before.keys - parsed.options.keys).forEach { name ->
                controller?.applyUserOption(name, mpvOptions.value(name))
            }
            parsed.options.forEach { (name, value) -> controller?.applyUserOption(name, value) }
            val ignored = parsed.rejected +
                parsed.options.keys.filter { controller?.hasOption(it) == false }
            if (ignored.isNotEmpty()) {
                Toast.makeText(
                    this,
                    getString(R.string.settings_advanced_ignored, ignored.joinToString(", ")),
                    Toast.LENGTH_LONG,
                ).show()
            }
            rebuildSettingsPreservingFocus()
        }
    }

    private fun showTextDialog(
        title: String,
        hint: String,
        value: String,
        multiline: Boolean,
        onSave: (String) -> Unit,
    ) {
        val input = EditText(this).apply {
            setText(value)
            this.hint = hint
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
            if (multiline) minLines = 6
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton(R.string.settings_save) { _, _ -> onSave(input.text.toString()) }
            .setNegativeButton(R.string.exit_cancel, null)
            .show()
    }

    private fun confirmResetOptions() {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_reset_all)
            .setMessage(R.string.settings_reset_all_message)
            .setPositiveButton(R.string.settings_reset_confirm) { _, _ ->
                val names = mpvOptions.options().keys.toList()
                if (mpvOptions.reset()) {
                    names.forEach { controller?.applyUserOption(it, null) }
                    rebuildSettingsPreservingFocus()
                } else {
                    Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.exit_cancel, null)
            .show()
    }

    private fun addSettingsText(text: String) {
        val view = TextView(this).apply {
            this.text = text
            setTextColor(getColor(R.color.text_dim))
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(dp(12), dp(2), dp(12), dp(2))
        }
        settingsList.addView(view)
    }

    private fun addSettingsInfo(textRes: Int) {
        val info = TextView(this).apply {
            setText(textRes)
            setTextColor(getColor(R.color.text_dim))
            textSize = 14f
            isFocusable = false
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        settingsList.addView(info)
    }

    private fun addSettingsCheckBox(
        label: String,
        checked: Boolean,
        onSave: (Boolean) -> Boolean,
        onSaved: () -> Unit = {},
    ) {
        val checkBox = CheckBox(this).apply {
            text = label
            isChecked = checked
            background = getDrawable(R.drawable.settings_row_background)
            buttonTintList = ColorStateList.valueOf(getColor(R.color.accent))
            setTextColor(getColor(R.color.text))
            textSize = 16f
            gravity = android.view.Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            minHeight = dp(44)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            stateListAnimator = null
            setOnFocusChangeListener { view, hasFocus ->
                if (hasFocus) lastSettingsFocusIndex = settingsList.indexOfChild(view)
            }
        }
        var listener: CompoundButton.OnCheckedChangeListener? = null
        listener = CompoundButton.OnCheckedChangeListener { button, value ->
            if (!onSave(value)) {
                // Keep the row honest if the preference write failed and tell
                // the user instead of silently undoing the toggle.
                button.setOnCheckedChangeListener(null)
                button.isChecked = !value
                button.setOnCheckedChangeListener(listener)
                Toast.makeText(
                    this@MainActivity,
                    R.string.settings_save_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                onSaved()
            }
        }
        checkBox.setOnCheckedChangeListener(listener)
        settingsList.addView(checkBox, settingsRowParams())
    }

    private fun addSettingsButton(label: String, action: () -> Unit) {
        val button = Button(this).apply {
            text = label
            background = getDrawable(R.drawable.settings_row_background)
            setTextColor(getColor(R.color.text))
            isAllCaps = false
            textSize = 16f
            gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
            isFocusable = true
            isFocusableInTouchMode = true
            minHeight = dp(44)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            stateListAnimator = null
            setOnFocusChangeListener { view, hasFocus ->
                if (hasFocus) lastSettingsFocusIndex = settingsList.indexOfChild(view)
            }
            setOnClickListener { action() }
        }
        settingsList.addView(button, settingsRowParams())
    }

    private fun settingsRowParams(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = dp(6)
        }

    private fun onGroupVisibilityChanged() {
        if (screen != Screen.LIST) return
        applyChannelsToAdapter()
        restoreListSelection()
    }

    private fun rebuildSettingsPreservingFocus() {
        val index = lastSettingsFocusIndex
        buildSettingsRows()
        lastSettingsFocusIndex = index
        settingsList.post { focusSettingsRow() }
    }

    private fun showPictureAspectDialog() {
        val options = PictureAspect.entries
        PictureSettingsDialog.showChoice(
            activity = this,
            title = getString(R.string.picture_aspect_title),
            labels = options.map { it.label },
            checkedIndex = options.indexOf(currentPicture.aspect),
        ) { index ->
            updatePictureSettings(currentPicture.copy(aspect = options[index]))
        }
    }

    private fun showPictureScaleDialog() {
        val options = PictureScale.entries
        PictureSettingsDialog.showChoice(
            activity = this,
            title = getString(R.string.picture_scale_title),
            labels = options.map { it.label },
            checkedIndex = options.indexOf(currentPicture.scale),
        ) { index ->
            updatePictureSettings(currentPicture.copy(scale = options[index]))
        }
    }

    private fun showPictureZoomDialog() {
        val options = PictureZoom.entries
        PictureSettingsDialog.showChoice(
            activity = this,
            title = getString(R.string.picture_zoom_title),
            labels = options.map { it.label },
            checkedIndex = options.indexOf(currentPicture.zoom),
        ) { index ->
            updatePictureSettings(currentPicture.copy(zoom = options[index]))
        }
    }

    private fun updatePictureSettings(updated: PictureSettings) {
        if (!pictureStore.save(updated)) {
            Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        currentPicture = updated
        applyPictureSettings(currentPicture)
        rebuildSettingsPreservingFocus()
    }

    private fun resetPictureSettings() {
        if (!pictureStore.reset()) {
            Toast.makeText(this, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        currentPicture = PictureSettings.DEFAULT
        applyPictureSettings(currentPicture)
        rebuildSettingsPreservingFocus()
    }

    private fun applyPictureSettings(settings: PictureSettings) {
        try {
            controller?.applyPictureSettings(settings)
        } catch (_: Throwable) {
            // Saving still succeeded; the next successful player start will
            // apply it again. Never surface a raw controller error.
        }
    }

    private fun featureLabelRes(feature: ContextMenuFeature): Int = when (feature) {
        ContextMenuFeature.AUDIO -> R.string.menu_audio
        ContextMenuFeature.SUBTITLES -> R.string.menu_subtitles
        ContextMenuFeature.VIDEO -> R.string.menu_video
        ContextMenuFeature.CHANNELS -> R.string.menu_channels
        ContextMenuFeature.SECOND_STREAM -> R.string.menu_second_stream
        ContextMenuFeature.STREAM_INFORMATION -> R.string.menu_stream_information
        ContextMenuFeature.STATISTICS -> R.string.menu_statistics
    }

    private fun openSettings(returnTo: SettingsReturn) {
        if (destroyed || settingsOverlay.visibility == View.VISIBLE) return
        if (diagnosticsOverlay.visibility == View.VISIBLE) return
        settingsReturn = returnTo
        cancelCenterPress()
        hideKeyboard()
        settingsPage = null
        lastSettingsFocusIndex = 0
        buildSettingsRows()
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
            settingsReturn == SettingsReturn.BROWSER && screen == Screen.LIST ->
                restoreListSelection()
            screen == Screen.URL -> urlSettingsButton.requestFocus()
            else -> requestTopmostFocus()
        }
    }

    private fun showDiagnostics(mode: DiagnosticsMode) {
        if (destroyed || screen != Screen.PLAYER) return
        if (playerOverlay.visibility == View.VISIBLE) return
        if (settingsOverlay.visibility == View.VISIBLE) return

        // A side panel is the only player layer that may remain over the video.
        // Drop the menu's full-screen scrim and the OSC first, so they neither
        // darken the panel nor obscure the picture behind it.
        if (contextOverlay.visibility == View.VISIBLE) hideContextMenu()
        if (transportOverlay.visibility == View.VISIBLE) {
            stopTransportTicker()
            transportOverlay.visibility = View.GONE
        }
        cancelCenterPress()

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

    private fun populateVersions() {
        versionsList.removeAllViews()

        val appVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: Throwable) {
            null
        } ?: ComponentVersions.UNAVAILABLE
        val appRow = ComponentVersion(ComponentVersions.APP_NAME, appVersion)

        val controllerComponents = try {
            controller?.readComponentVersions()
                ?.filter { it.name != ComponentVersions.APP_NAME }
                .orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val components = controllerComponents.ifEmpty {
            try {
                ComponentVersions.bundled()
            } catch (_: Throwable) {
                emptyList()
            }
        }

        versionsSummary.text = getString(
            R.string.versions_summary,
            appVersion,
            components.size,
        )
        addVersionRow(appRow, emphasized = true)
        components.forEach { addVersionRow(it, emphasized = false) }

        val rows = components.size + 1
        versionsScroll.layoutParams = versionsScroll.layoutParams.apply {
            height = if (rows <= MAX_VISIBLE_VERSION_ROWS) {
                ViewGroup.LayoutParams.WRAP_CONTENT
            } else {
                dp(VERSIONS_MAX_HEIGHT_DP)
            }
        }
    }

    private fun addVersionRow(component: ComponentVersion, emphasized: Boolean) {
        val row = TextView(this).apply {
            text = getString(R.string.versions_row_format, component.name, component.version)
            setTextColor(getColor(if (emphasized) R.color.text else R.color.text_dim))
            textSize = 14f
            minHeight = dp(30)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        versionsList.addView(row)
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

    /** Direct output fills its surface, so the surface takes the video's shape. */
    override fun onDirectVideoShape(aspect: Float?) {
        if (destroyed) return
        val surface = findViewById<SurfaceView>(R.id.surfaceView)
        val parent = surface.parent as View
        var width = FrameLayout.LayoutParams.MATCH_PARENT
        var height = FrameLayout.LayoutParams.MATCH_PARENT
        if (aspect != null && parent.width > 0 && parent.height > 0) {
            val wide = parent.width.toFloat() / parent.height
            if (aspect > wide * 1.01f) height = (parent.width / aspect).toInt()
            if (aspect < wide / 1.01f) width = (parent.height * aspect).toInt()
        }
        val params = surface.layoutParams as FrameLayout.LayoutParams
        if (params.width == width && params.height == height) return
        params.width = width
        params.height = height
        params.gravity = android.view.Gravity.CENTER
        surface.layoutParams = params
    }

    override fun onFileLoaded() {
        if (destroyed) return
        streamLoaded = false
        refreshChannels()

        // playlist-count == 0 means mpv did not produce anything playable.
        // Keep the overlay up so the user sees the empty/error state.
        if (channels.isEmpty()) {
            handlePlayerFailure(R.string.channels_empty)
            return
        }
        // Return to the channel used last time before recording anything, so
        // the first playlist entry never enters the recall history.
        if (resumeRememberedChannel()) return
        streamLoaded = true
        saveListCopy()
        savedUrls.saveChannel(activeSource, currentIndex)
        lastLoadedIndex = currentIndex
        reconnectPolicy.onLoaded(SystemClock.elapsedRealtime())
        channelBanner.visibility = View.GONE
        // Only a real file-loaded success is recorded. An attempted channel
        // selection or a failed load never displaces the last good pair.
        recordSuccessfulChannel()
        // mpv applies the fixed picture properties per loaded file; reapply
        // the saved choice here as the controller contract expects.
        applyPictureSettings(currentPicture)
        clearPendingPlaybackState()
        hidePlayerOverlay()
        // A swap's main step is confirmed only by this FILE_LOADED. The inset
        // is loaded afterwards, never before.
        continuePendingSwap()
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
        if (message == R.string.source_failed && useSavedList()) return
        // A broken first entry must not keep a reload from the wanted channel.
        if (resumeUrl != null || resumeChannel != null) {
            refreshChannels()
            if (resumeRememberedChannel()) return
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
        streamLoaded = false
        // A failed main load cannot complete a swap. The old inset request, if
        // one was already in flight, is left to report its own result; only
        // the transaction is abandoned.
        streamSwap.cancel()
        if (scheduleReconnect()) return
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
        // An ended main stream invalidates any pending swap as well.
        streamSwap.cancel()
        // A live stream that "ends" has dropped; a seekable one really finished.
        if (controller?.readPlaybackStatus()?.seekable != true && scheduleReconnect()) {
            streamLoaded = false
            return
        }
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
        const val LIST_LEAD_DP = 150
        const val SEEK_STEP_SECONDS = 10
        const val PLAYLIST_STALE_MS = 60_000L
        const val UPDATE_DELAY_MS = 15_000L
        const val UPDATE_INTERVAL_MS = 6 * 60 * 60_000L
        const val UPLOAD_PORT = 8080
        const val EPG_REFRESH_MS = 6 * 60 * 60 * 1000L
        const val SEEK_MAX = 1000
        const val TRANSPORT_TICK_MS = 500L
        const val PANEL_RGB = 0x1B1B22
        const val DIAGNOSTICS_TICK_MS = 1000L
        const val MAX_VISIBLE_VERSION_ROWS = 4
        const val VERSIONS_MAX_HEIGHT_DP = 132
    }
}
