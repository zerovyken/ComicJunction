package com.comicjunction.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.backup.BackupManager
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.download.ChapterExporter
import com.comicjunction.app.download.CompressionPreset
import com.comicjunction.app.download.ExtractedChapterPayload
import com.comicjunction.app.download.OfflineChapterInfo
import com.comicjunction.app.mangadex.MangaDexUrlParser
import com.comicjunction.app.overlay.OverlayPermissionDialog
import com.comicjunction.app.overlay.OverlayPermissionHelper
import com.comicjunction.app.overlay.OverlayReaderService
import com.comicjunction.app.overlay.OverlaySession
import com.comicjunction.app.overlay.OverlaySourceMode
import com.comicjunction.app.service.TrackerForegroundService
import com.comicjunction.app.ui.AppScreen
import com.comicjunction.app.ui.LibraryFilter
import com.comicjunction.app.ui.MainViewModel
import com.comicjunction.app.ui.PendingExportRequest
import com.comicjunction.app.ui.components.AddManhwaDialog
import com.comicjunction.app.ui.components.BookPortalSplash
import com.comicjunction.app.ui.components.DownloadOptionsSheet
import com.comicjunction.app.ui.components.EditManhwaDialog
import com.comicjunction.app.ui.components.OfflineChaptersSheet
import com.comicjunction.app.ui.components.OnboardingTutorial
import com.comicjunction.app.ui.components.WebSearchResultsSheet
import com.comicjunction.app.ui.screens.BlockedItemsScreen
import com.comicjunction.app.ui.screens.DiscoverScreen
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.ui.screens.LibraryScreen
import com.comicjunction.app.ui.screens.UpdateCheckSummaryDialog
import com.comicjunction.app.ui.screens.OfflineReaderScreen
import com.comicjunction.app.ui.screens.PrivateHubScreen
import com.comicjunction.app.ui.screens.PrivateSettingsScreen
import com.comicjunction.app.ui.screens.ReaderScreen
import com.comicjunction.app.ui.screens.SequenceSetupDialog
import com.comicjunction.app.ui.screens.SettingsScreen
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.ui.theme.ComicJunctionTheme
import com.comicjunction.app.data.AutoScrollPreset
import com.comicjunction.app.data.ExportQuality
import com.comicjunction.app.data.LibrarySort
import com.comicjunction.app.data.ReaderEventBus
import com.comicjunction.app.data.VolumeKeyCommand
import com.comicjunction.app.ui.components.AssignCListDialog
import com.comicjunction.app.ui.components.CListsSheet
import com.comicjunction.app.vault.PrivateManhwaItem
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    @Volatile
    private var lastUserInteractionMs: Long = 0L

    @Volatile
    private var didMuteMusicStream: Boolean = false

    @Volatile
    private var isResumedState: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingVolUpRunnable: Runnable? = null
    private var pendingVolDownRunnable: Runnable? = null
    private var lastVolUpTapMs: Long = 0L
    private var lastVolDownTapMs: Long = 0L

    private fun syncMusicMute(shouldMute: Boolean) {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (shouldMute && !didMuteMusicStream) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                didMuteMusicStream = true
            } else if (!shouldMute && didMuteMusicStream) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                didMuteMusicStream = false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isResumedState = true
        lastUserInteractionMs = SystemClock.elapsedRealtime()
        syncMusicMute(viewModel.settings.value.noVolumeModeEnabled)
    }

    override fun onPause() {
        isResumedState = false
        syncMusicMute(false)
        super.onPause()
    }

    override fun onDestroy() {
        syncMusicMute(false)
        pendingVolUpRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingVolDownRunnable?.let { mainHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        lastUserInteractionMs = SystemClock.elapsedRealtime()
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        lastUserInteractionMs = SystemClock.elapsedRealtime()
        val settings = viewModel.settings.value
        val screen = viewModel.currentScreen.value
        val inReader = screen == AppScreen.READER || screen == AppScreen.OFFLINE_READER

        if (settings.volumeKeyNavEnabled && inReader &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val now = SystemClock.uptimeMillis()
                if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                    val pending = pendingVolUpRunnable
                    if (pending != null && (now - lastVolUpTapMs) <= 280L) {
                        mainHandler.removeCallbacks(pending)
                        pendingVolUpRunnable = null
                        lastVolUpTapMs = 0L
                        ReaderEventBus.emitVolumeCommand(VolumeKeyCommand.NEXT_CHAPTER)
                    } else {
                        lastVolUpTapMs = now
                        val r = Runnable {
                            pendingVolUpRunnable = null
                            ReaderEventBus.emitVolumeCommand(VolumeKeyCommand.SCROLL_UP)
                        }
                        pendingVolUpRunnable = r
                        mainHandler.postDelayed(r, 280L)
                    }
                } else {
                    val pending = pendingVolDownRunnable
                    if (pending != null && (now - lastVolDownTapMs) <= 280L) {
                        mainHandler.removeCallbacks(pending)
                        pendingVolDownRunnable = null
                        lastVolDownTapMs = 0L
                        ReaderEventBus.emitVolumeCommand(VolumeKeyCommand.PREV_CHAPTER)
                    } else {
                        lastVolDownTapMs = now
                        val r = Runnable {
                            pendingVolDownRunnable = null
                            ReaderEventBus.emitVolumeCommand(VolumeKeyCommand.SCROLL_DOWN)
                        }
                        pendingVolDownRunnable = r
                        mainHandler.postDelayed(r, 280L)
                    }
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastUserInteractionMs = SystemClock.elapsedRealtime()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0C0C12"))
        )

        val openedFromNotification = handleNavigationIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            ComicJunctionTheme(amoledBlack = settings.amoledBlackEnabled) {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                val scope = rememberCoroutineScope()
                val snackbarHostState = remember { SnackbarHostState() }

                val publicUserAdBlockRules by viewModel.publicUserAdBlockRules.collectAsStateWithLifecycle()
                val filteredItems by viewModel.filteredManhwa.collectAsStateWithLifecycle()
                val allItems by viewModel.allManhwa.collectAsStateWithLifecycle()
                val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()
                val privateCatalogState by viewModel.privateCatalogState.collectAsStateWithLifecycle()
                val libraryTitlesLower = remember(allItems) {
                    allItems.map { it.title.trim().lowercase() }.toSet()
                }
                val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
                val isSearchVisible by viewModel.isSearchVisible.collectAsStateWithLifecycle()
                val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
                val activeTrackedId by viewModel.activeTrackedId.collectAsStateWithLifecycle()
                val activeTrackedIsPrivate by viewModel.activeTrackedIsPrivate.collectAsStateWithLifecycle()
                val activeReaderMeta by viewModel.activeReaderMeta.collectAsStateWithLifecycle()
                val initialReaderUrl by viewModel.openInitialUrl.collectAsStateWithLifecycle()
                val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
                val autoTrackSessionKey by viewModel.autoTrackSessionKey.collectAsStateWithLifecycle()
                val sessionChapterDelta by viewModel.sessionChapterDelta.collectAsStateWithLifecycle()
                val vaultSnapshot by viewModel.vaultSnapshot.collectAsStateWithLifecycle()
                val downloadStatus by viewModel.downloadStatus.collectAsStateWithLifecycle()
                val publicDownloadTasks by viewModel.publicDownloadTasks.collectAsStateWithLifecycle()
                val privateDownloadTasks by viewModel.privateDownloadTasks.collectAsStateWithLifecycle()
                var showDownloadManager by remember { mutableStateOf(false) }
                var downloadManagerIsPrivate by remember { mutableStateOf(false) }
                val skipExistingOnDownload = settings.skipExistingOnDownload
                val publicOfflineCounts by viewModel.publicOfflineCounts.collectAsStateWithLifecycle()
                val privateOfflineCounts by viewModel.privateOfflineCounts.collectAsStateWithLifecycle()
                val exportHistoryEntries by viewModel.exportHistoryEntries.collectAsStateWithLifecycle()
                val updateRecords by viewModel.updateRecords.collectAsStateWithLifecycle()
                val updateCheckState by viewModel.updateCheckState.collectAsStateWithLifecycle()
                val cLists by viewModel.cLists.collectAsStateWithLifecycle()
                val activeCListId by viewModel.activeCListId.collectAsStateWithLifecycle()
                var showCListsSheet by remember { mutableStateOf(false) }
                var assignCListTarget by remember { mutableStateOf<ManhwaEntity?>(null) }
                val updatesCount = remember(allItems, updateRecords) {
                    allItems.count { item ->
                        item.status == ManhwaStatus.READING &&
                            updateRecords[item.id]?.hasNewChapter(item.currentChapter) == true
                    }
                }
                val offlineSession by viewModel.offlineSession.collectAsStateWithLifecycle()
                val localServerStatus by com.comicjunction.app.server.LocalServerState.status.collectAsStateWithLifecycle()
                val nativeWebSearch by viewModel.nativeWebSearch.collectAsStateWithLifecycle()
                val searchFallbackNotice by viewModel.searchFallbackNotice.collectAsStateWithLifecycle()
                val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
                val availableAppUpdate by viewModel.availableAppUpdate.collectAsStateWithLifecycle()
                val unknownSourcesLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
                ) {
                    viewModel.onInstallPermissionReturned()
                }
                LaunchedEffect(appUpdateState) {
                    val state = appUpdateState
                    if (state is com.comicjunction.app.appupdate.AppUpdateState.UpToDate && state.isManual) {
                        viewModel.consumeAppUpToDateNotice()
                        snackbarHostState.showSnackbar("You're up to date (v${state.currentVersionName})")
                    }
                }
                LaunchedEffect(searchFallbackNotice) {
                    val notice = searchFallbackNotice
                    if (!notice.isNullOrBlank()) {
                        viewModel.consumeSearchFallbackNotice()
                        snackbarHostState.showSnackbar(notice)
                    }
                }

                LaunchedEffect(settings.noVolumeModeEnabled) {
                    if (isResumedState) syncMusicMute(settings.noVolumeModeEnabled)
                }

                val isInReader = currentScreen == AppScreen.READER || currentScreen == AppScreen.OFFLINE_READER
                DisposableEffect(settings.keepScreenOnEnabled, isInReader) {
                    if (settings.keepScreenOnEnabled && isInReader) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                LaunchedEffect(settings.inactivityTimeoutSec) {
                    val timeoutSec = settings.inactivityTimeoutSec
                    if (timeoutSec <= 0) return@LaunchedEffect
                    val timeoutMs = timeoutSec * 1000L
                    lastUserInteractionMs = SystemClock.elapsedRealtime()
                    while (isActive) {
                        delay(2000L)
                        if (isResumedState && (SystemClock.elapsedRealtime() - lastUserInteractionMs) >= timeoutMs) {
                            syncMusicMute(false)
                            finishAndRemoveTask()
                            break
                        }
                    }
                }

                LaunchedEffect(settings.readTimerMinutes, isInReader) {
                    if (!isInReader || settings.readTimerMinutes <= 0) {
                        ReaderEventBus.setReadTimerRemainingSec(null)
                        return@LaunchedEffect
                    }
                    var remaining = settings.readTimerMinutes * 60
                    ReaderEventBus.setReadTimerRemainingSec(remaining)
                    while (isActive && remaining > 0) {
                        delay(1000L)
                        remaining--
                        ReaderEventBus.setReadTimerRemainingSec(remaining)
                    }
                    if (remaining <= 0) {
                        ReaderEventBus.setAutoScrollActive(false)
                        ReaderEventBus.setReadTimerRemainingSec(null)
                        Toast.makeText(context, "Read timer ended — auto-scroll paused", Toast.LENGTH_LONG).show()
                    }
                }
                val privateTitlesLower = remember(vaultSnapshot) {
                    vaultSnapshot?.items?.map { it.title.trim().lowercase() }?.toSet().orEmpty()
                }
                val isAwaitingPrivateExportUnlock by viewModel.isAwaitingPrivateExportUnlock.collectAsStateWithLifecycle()
                val readyExportRequest by viewModel.readyExportRequest.collectAsStateWithLifecycle()
                val isExportingBackup by viewModel.isExportingBackup.collectAsStateWithLifecycle()

                var activeSafExport by remember { mutableStateOf<PendingExportRequest?>(null) }
                val exportDocumentLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/octet-stream")
                ) { uri ->
                    val req = activeSafExport
                    activeSafExport = null
                    if (uri != null && req != null) {
                        scope.launch {
                            val res = viewModel.exportBackup(uri, req.includePrivate, req.password)
                            res.onSuccess { summary ->
                                val msg = if (summary.includedPrivate) {
                                    "Exported ${summary.mainCount} series + protected private library"
                                } else {
                                    "Exported ${summary.mainCount} series"
                                }
                                snackbarHostState.showSnackbar(msg)
                            }.onFailure { err ->
                                snackbarHostState.showSnackbar(err.message ?: "Export failed")
                            }
                        }
                    }
                }

                LaunchedEffect(readyExportRequest) {
                    if (readyExportRequest != null) {
                        val req = viewModel.consumeReadyExportRequest() ?: return@LaunchedEffect
                        activeSafExport = req
                        exportDocumentLauncher.launch(BackupManager.defaultBackupFileName())
                    }
                }

                var showAddDialog by remember { mutableStateOf(false) }
                var editingManhwa by remember { mutableStateOf<ManhwaEntity?>(null) }
                var libraryDownloadTarget by remember { mutableStateOf<ManhwaEntity?>(null) }

                var showPrivateAddDialog by remember { mutableStateOf(false) }
                var editingPrivateItem by remember { mutableStateOf<PrivateManhwaItem?>(null) }
                var showSequenceChangeDialog by remember { mutableStateOf(false) }

                // Offline chapters sheet target: Triple(manhwaId, isPrivate, title)
                var offlineSheetTarget by remember { mutableStateOf<Triple<Long, Boolean, String>?>(null) }
                var offlineSheetChapters by remember { mutableStateOf<List<OfflineChapterInfo>>(emptyList()) }

                data class PendingChapterExport(
                    val manhwaId: Long,
                    val title: String,
                    val chapters: List<Int>
                )
                data class CompletedPdfExport(
                    val title: String,
                    val chaptersLabel: String,
                    val pageCount: Int,
                    val password: String
                )
                var pendingChapterExport by remember { mutableStateOf<PendingChapterExport?>(null) }
                var isExportingChapters by remember { mutableStateOf(false) }
                var chapterExportProgress by remember { mutableStateOf<String?>(null) }
                var completedPdfExport by remember { mutableStateOf<CompletedPdfExport?>(null) }

                val exportPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument(ChapterExporter.PDF_MIME_TYPE)
                ) { uri ->
                    val req = pendingChapterExport
                    pendingChapterExport = null
                    if (uri == null || req == null) return@rememberLauncherForActivityResult
                    isExportingChapters = true
                    chapterExportProgress = "Preparing protected PDF..."
                    scope.launch {
                        val res = viewModel.exportPublicOfflineChapters(
                            manhwaId = req.manhwaId,
                            title = req.title,
                            chapters = req.chapters,
                            targetUri = uri,
                            onProgress = { msg -> chapterExportProgress = msg }
                        )
                        isExportingChapters = false
                        chapterExportProgress = null
                        res.onSuccess { summary ->
                            completedPdfExport = CompletedPdfExport(
                                title = req.title,
                                chaptersLabel = summary.chaptersLabel,
                                pageCount = summary.pageCount,
                                password = summary.password
                            )
                        }.onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "PDF export failed")
                        }
                    }
                }

                LaunchedEffect(offlineSheetTarget, publicOfflineCounts, privateOfflineCounts) {
                    val target = offlineSheetTarget
                    offlineSheetChapters = if (target != null) {
                        viewModel.listOfflineChapters(target.first, target.second)
                    } else {
                        emptyList()
                    }
                }

                var pendingNotifyPublic by remember { mutableStateOf<ManhwaEntity?>(null) }
                var pendingNotifyPrivate by remember { mutableStateOf<PrivateManhwaItem?>(null) }

                // Boot animation always enabled (skip only when deep-linking from a notification)
                val shouldPlayBootSplash = rememberSaveable { !openedFromNotification }
                var showBootSplash by rememberSaveable { mutableStateOf(shouldPlayBootSplash) }
                var mountAppContent by rememberSaveable { mutableStateOf(!shouldPlayBootSplash) }
                var showTutorial by rememberSaveable {
                    mutableStateOf(!settings.hasSeenTutorial && !openedFromNotification)
                }
                LaunchedEffect(showBootSplash, showTutorial) {
                    if (!showBootSplash && !showTutorial) {
                        viewModel.onAppLaunchedForUpdates()
                    }
                }

                // Determine whether the user is currently viewing Private Hub / Private Discover / private reader content
                val isInsidePrivateArea = vaultSnapshot != null && (
                    currentScreen == AppScreen.PRIVATE_HUB ||
                        currentScreen == AppScreen.PRIVATE_DISCOVER ||
                        currentScreen == AppScreen.PRIVATE_SETTINGS ||
                        currentScreen == AppScreen.PRIVATE_BLOCKED_ITEMS ||
                        (currentScreen == AppScreen.READER && activeReaderMeta?.isPrivate == true) ||
                        (currentScreen == AppScreen.OFFLINE_READER && offlineSession?.isPrivate == true)
                    )

                // Dynamically apply FLAG_SECURE strictly inside Private Hub / Private Reader
                val shouldBlockScreenshots = isInsidePrivateArea &&
                    (vaultSnapshot?.config?.secureScreenEnabled == true)
                LaunchedEffect(shouldBlockScreenshots) {
                    if (shouldBlockScreenshots) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                // Face-down panic lock: active ONLY while inside Private Hub with setting ON
                val shouldWatchFlip = isInsidePrivateArea &&
                    (vaultSnapshot?.config?.panicFlipLock == true)
                DisposableEffect(shouldWatchFlip, lifecycleOwner) {
                    if (!shouldWatchFlip) {
                        return@DisposableEffect onDispose { }
                    }

                    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                    val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                    var faceDownSinceMs = 0L
                    var registered = false

                    val sensorListener = object : SensorEventListener {
                        override fun onSensorChanged(event: SensorEvent) {
                            val z = event.values.getOrNull(2) ?: return
                            if (z < -7.5f) {
                                val now = System.currentTimeMillis()
                                if (faceDownSinceMs == 0L) {
                                    faceDownSinceMs = now
                                } else if (now - faceDownSinceMs >= 320L) {
                                    faceDownSinceMs = 0L
                                    showPrivateAddDialog = false
                                    editingPrivateItem = null
                                    showSequenceChangeDialog = false
                                    if (offlineSheetTarget?.second == true) offlineSheetTarget = null
                                    viewModel.lockVault(force = true)
                                }
                            } else {
                                faceDownSinceMs = 0L
                            }
                        }

                        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                    }

                    fun registerSensor() {
                        if (!registered && sensorManager != null && accelerometer != null) {
                            registered = sensorManager.registerListener(
                                sensorListener,
                                accelerometer,
                                SensorManager.SENSOR_DELAY_NORMAL
                            )
                        }
                    }

                    fun unregisterSensor() {
                        if (registered && sensorManager != null) {
                            sensorManager.unregisterListener(sensorListener)
                            registered = false
                        }
                        faceDownSinceMs = 0L
                    }

                    val lifecycleObserver = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> registerSensor()
                            Lifecycle.Event.ON_PAUSE -> unregisterSensor()
                            else -> Unit
                        }
                    }

                    lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        registerSensor()
                    }

                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                        unregisterSensor()
                    }
                }

                // Auto-lock the encrypted Private Hub whenever the app leaves the foreground
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP) {
                            showPrivateAddDialog = false
                            editingPrivateItem = null
                            showSequenceChangeDialog = false
                            if (offlineSheetTarget?.second == true) offlineSheetTarget = null
                            viewModel.cancelPendingPrivateExport()
                            viewModel.lockVault(force = false)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                fun openAppNotificationSettings() {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        val fallback = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        runCatching { context.startActivity(fallback) }
                    }
                }

                fun showEnableNotificationsSnackbar() {
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = "Notifications are disabled",
                            actionLabel = "Enable"
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            openAppNotificationSettings()
                        }
                    }
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    val pub = pendingNotifyPublic
                    val priv = pendingNotifyPrivate
                    pendingNotifyPublic = null
                    pendingNotifyPrivate = null

                    if (granted && TrackerForegroundService.canPostNotifications(context)) {
                        when {
                            pub != null -> {
                                viewModel.startTrackingNotification(pub)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Tracking \"${pub.title}\"")
                                }
                            }
                            priv != null -> {
                                viewModel.startPrivateTrackingNotification(priv)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Tracker notification active")
                                }
                            }
                        }
                    } else {
                        showEnableNotificationsSnackbar()
                    }
                }

                fun hasNotificationPermission(): Boolean {
                    return TrackerForegroundService.canPostNotifications(context)
                }

                fun requestAndStartPublicTracker(manhwa: ManhwaEntity) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingNotifyPublic = manhwa
                        pendingNotifyPrivate = null
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        return
                    }
                    if (!viewModel.startTrackingNotification(manhwa)) {
                        showEnableNotificationsSnackbar()
                        return
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar("Tracking \"${manhwa.title}\"")
                    }
                }

                fun requestAndStartPrivateTracker(item: PrivateManhwaItem) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingNotifyPrivate = item
                        pendingNotifyPublic = null
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        return
                    }
                    if (!viewModel.startPrivateTrackingNotification(item)) {
                        showEnableNotificationsSnackbar()
                        return
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar("Tracker notification active")
                    }
                }

                val appSettleScale by animateFloatAsState(
                    targetValue = if (showBootSplash) 0.94f else 1f,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                    label = "app_settle_scale"
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ComicColors.Background)
                ) {
                    if (mountAppContent) {
                        AnimatedContent(
                            targetState = currentScreen,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = appSettleScale
                                    scaleY = appSettleScale
                                },
                            transitionSpec = {
                                when {
                                    targetState == AppScreen.READER -> {
                                        (fadeIn(tween(240)) + scaleIn(
                                            initialScale = 0.96f,
                                            animationSpec = tween(260, easing = FastOutSlowInEasing)
                                        )) togetherWith (fadeOut(tween(180)) + scaleOut(
                                            targetScale = 1.03f,
                                            animationSpec = tween(200)
                                        ))
                                    }
                                    initialState == AppScreen.READER -> {
                                        (fadeIn(tween(220)) + scaleIn(
                                            initialScale = 1.03f,
                                            animationSpec = tween(240, easing = FastOutSlowInEasing)
                                        )) togetherWith (fadeOut(tween(180)) + scaleOut(
                                            targetScale = 0.96f,
                                            animationSpec = tween(180)
                                        ))
                                    }
                                    targetState == AppScreen.SETTINGS || targetState == AppScreen.PRIVATE_SETTINGS -> {
                                        (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 } +
                                            fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(160)))
                                    }
                                    else -> {
                                        (fadeIn(tween(220)) + scaleIn(
                                            initialScale = 0.97f,
                                            animationSpec = tween(240, easing = FastOutSlowInEasing)
                                        )) togetherWith fadeOut(tween(160))
                                    }
                                }
                            },
                            label = "screen_transition"
                        ) { screen ->
                            when (screen) {
                                AppScreen.OFFLINE_READER -> {
                                    val session = offlineSession
                                    if (session != null) {
                                        var showOfflineOverlayPerm by remember { mutableStateOf(false) }
                                        OfflineReaderScreen(
                                            title = session.title,
                                            isPrivate = session.isPrivate,
                                            chapter = session.chapter,
                                            availableChapters = session.availableChapters,
                                            getPublicPages = { ch ->
                                                viewModel.getPublicOfflinePages(session.manhwaId, ch)
                                            },
                                            getPrivatePageNames = { ch ->
                                                viewModel.getPrivateOfflinePageNames(session.manhwaId, ch)
                                            },
                                            loadPrivatePageBytes = { ch, name ->
                                                viewModel.loadPrivateOfflinePageBytes(session.manhwaId, ch, name)
                                            },
                                            onSelectChapter = viewModel::selectOfflineChapter,
                                            onDeleteChapter = { ch ->
                                                scope.launch {
                                                    viewModel.deleteOfflineChapter(session.manhwaId, session.isPrivate, ch)
                                                }
                                            },
                                            onOpenOverlay = {
                                                if (!OverlayPermissionHelper.canDrawOverlays(context)) {
                                                    showOfflineOverlayPerm = true
                                                    return@OfflineReaderScreen
                                                }
                                                val avail = session.availableChapters.map { it.chapter }.sorted()
                                                val overlaySession = if (session.isPrivate) {
                                                    OverlaySession(
                                                        mode = OverlaySourceMode.OFFLINE_PRIVATE,
                                                        manhwaId = session.manhwaId,
                                                        isPrivate = true,
                                                        title = session.title,
                                                        chapter = session.chapter,
                                                        availableOfflineChapters = avail,
                                                        offlinePrivateNames = viewModel.getPrivateOfflinePageNames(
                                                            session.manhwaId,
                                                            session.chapter
                                                        )
                                                    )
                                                } else {
                                                    OverlaySession(
                                                        mode = OverlaySourceMode.OFFLINE_PUBLIC,
                                                        manhwaId = session.manhwaId,
                                                        isPrivate = false,
                                                        title = session.title,
                                                        chapter = session.chapter,
                                                        availableOfflineChapters = avail,
                                                        offlinePublicFiles = viewModel.getPublicOfflinePages(
                                                            session.manhwaId,
                                                            session.chapter
                                                        )
                                                    )
                                                }
                                                OverlayReaderService.start(context, overlaySession)
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Floating reader started — switch to any app",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            settings = settings,
                                            onToggleNightMode = {
                                                viewModel.settingsStore.setNightModeEnabled(!settings.nightModeEnabled)
                                            },
                                            onLoadScrollPosition = { ch ->
                                                viewModel.getScrollPosition(session.manhwaId, session.isPrivate, ch)
                                            },
                                            onSaveScrollPosition = { ch, idx, off ->
                                                viewModel.saveScrollPosition(session.manhwaId, session.isPrivate, ch, idx, off)
                                            },
                                            onBack = viewModel::closeOfflineReader
                                        )
                                        if (showOfflineOverlayPerm) {
                                            OverlayPermissionDialog(
                                                onOpenSettings = {
                                                    showOfflineOverlayPerm = false
                                                    OverlayPermissionHelper.openOverlayPermissionSettings(context)
                                                },
                                                onDismiss = { showOfflineOverlayPerm = false }
                                            )
                                        }
                                    }
                                }

                                AppScreen.READER -> {
                                    val meta = activeReaderMeta
                                    val startUrl = initialReaderUrl
                                    if (meta != null && startUrl != null) {
                                        val sessionActive = autoTrackSessionKey == (meta.id to meta.isPrivate)
                                        var hasCurrentOffline by remember(meta.id, meta.isPrivate, meta.currentChapter) {
                                            mutableStateOf(false)
                                        }
                                        LaunchedEffect(
                                            meta.id,
                                            meta.isPrivate,
                                            meta.currentChapter,
                                            publicOfflineCounts,
                                            privateOfflineCounts
                                        ) {
                                            hasCurrentOffline = if (meta.isPickSourceMode) {
                                                false
                                            } else {
                                                viewModel.listOfflineChapters(meta.id, meta.isPrivate)
                                                    .any { it.chapter == meta.currentChapter }
                                            }
                                        }
                                        ReaderScreen(
                                            meta = meta,
                                            initialUrlRaw = startUrl,
                                            settings = settings,
                                            adBlocker = viewModel.adBlocker,
                                            isAutoTracking = sessionActive,
                                            sessionDelta = if (sessionActive) sessionChapterDelta else 0,
                                            onStartAutoTrack = {
                                                viewModel.startAutoTrackSession(
                                                    manhwaId = meta.id,
                                                    isPrivate = meta.isPrivate,
                                                    canStartNotification = hasNotificationPermission()
                                                )
                                            },
                                            onStopAutoTrack = viewModel::stopAutoTrackSession,
                                            onAutoIncrementChapter = {
                                                viewModel.incrementChapter(
                                                    manhwaId = meta.id,
                                                    isPrivate = meta.isPrivate,
                                                    fromAutoSession = true
                                                )
                                            },
                                            onAutoDecrementChapter = {
                                                viewModel.decrementChapter(
                                                    manhwaId = meta.id,
                                                    isPrivate = meta.isPrivate,
                                                    fromAutoSession = true
                                                )
                                            },
                                            onAutoSetChapter = { chapter ->
                                                viewModel.setChapterFromAutoSession(
                                                    manhwaId = meta.id,
                                                    isPrivate = meta.isPrivate,
                                                    targetChapter = chapter
                                                )
                                            },
                                            onAutoSaveUrl = { url ->
                                                viewModel.updateTargetUrl(meta.id, meta.isPrivate, url)
                                            },
                                            onGetLearnedSelector = { rootDomain, isNext ->
                                                viewModel.getLearnedSelector(meta.isPrivate, rootDomain, isNext)
                                            },
                                            onSaveLearnedSelector = { rootDomain, isNext, selector ->
                                                viewModel.saveLearnedSelector(meta.isPrivate, rootDomain, isNext, selector)
                                            },
                                            onIsPromptMuted = {
                                                viewModel.isNavPromptMuted(meta.id, meta.isPrivate)
                                            },
                                            onSetPromptMuted = { muted ->
                                                viewModel.setNavPromptMuted(meta.id, meta.isPrivate, muted)
                                            },
                                            onPickSourceUrl = { pickedUrl ->
                                                viewModel.commitDraftLink(pickedUrl)
                                            },
                                            onSaveCover = { imageSource, userAgent, cookies, refererUrl ->
                                                viewModel.saveCoverFromWebView(
                                                    manhwaId = meta.id,
                                                    isPrivate = meta.isPrivate,
                                                    imageSource = imageSource,
                                                    userAgent = userAgent,
                                                    cookies = cookies,
                                                    refererUrl = refererUrl
                                                ).map { "" }
                                            },
                                            onExitToLibrary = viewModel::closeReader,
                                            downloadStatus = downloadStatus,
                                            hasCurrentOffline = hasCurrentOffline,
                                            onCompressionChange = { preset ->
                                                viewModel.settingsStore.setDownloadCompressionKey(preset.key)
                                            },
                                            onStartDownload = { chapter, curUrl, payload, count, ua, cookies, endChapter, isComplete ->
                                                viewModel.startChapterDownload(
                                                    manhwaId = meta.id,
                                                    isPrivate = meta.isPrivate,
                                                    title = meta.title,
                                                    chapter = chapter,
                                                    currentUrl = curUrl,
                                                    initialPayload = payload,
                                                    chapterCount = count,
                                                    userAgent = ua,
                                                    cookies = cookies,
                                                    endChapter = endChapter,
                                                    isInitialPayloadComplete = isComplete,
                                                    skipExisting = skipExistingOnDownload
                                                )
                                            },
                                            onCancelDownload = viewModel::cancelDownloads,
                                            onDismissDownloadStatus = viewModel::dismissDownloadStatus,
                                            onOpenOfflineCurrent = {
                                                viewModel.openOfflineReader(
                                                    manhwaId = meta.id,
                                                    isPrivate = meta.isPrivate,
                                                    title = meta.title,
                                                    chapter = meta.currentChapter
                                                )
                                            },
                                            initialSeriesPanelMode = viewModel.isSeriesPanelModeEnabled(meta.id, meta.isPrivate),
                                            onSetSeriesPanelMode = { enabled ->
                                                viewModel.setSeriesPanelModeEnabled(meta.id, meta.isPrivate, enabled)
                                            },
                                            customAdBlockRules = if (meta.isPrivate) {
                                                vaultSnapshot?.config?.customAdBlockRules.orEmpty()
                                            } else {
                                                publicUserAdBlockRules
                                            },
                                            onAddAdBlockRule = { domain, type, value ->
                                                viewModel.addUserAdBlockRule(meta.isPrivate, domain, type, value)
                                            },
                                            onRemoveAdBlockRule = { ruleId ->
                                                viewModel.removeUserAdBlockRule(meta.isPrivate, ruleId)
                                            },
                                            onSearchNewSource = { useDdg ->
                                                val currentStatus = if (meta.isPrivate) {
                                                    vaultSnapshot?.items?.firstOrNull { it.id == meta.id }?.status ?: "Reading"
                                                } else {
                                                    allItems.firstOrNull { it.id == meta.id }?.status ?: "Reading"
                                                }
                                                viewModel.startEditTargetUrlSearch(
                                                    manhwaId = meta.id,
                                                    title = meta.title,
                                                    currentChapter = meta.currentChapter,
                                                    status = currentStatus,
                                                    useDuckDuckGo = useDdg,
                                                    isPrivate = meta.isPrivate
                                                )
                                            },
                                            onToggleNightMode = {
                                                viewModel.settingsStore.setNightModeEnabled(!settings.nightModeEnabled)
                                            },
                                            onLoadScrollPosition = { ch ->
                                                viewModel.getScrollPosition(meta.id, meta.isPrivate, ch)
                                            },
                                            onSaveScrollPosition = { ch, idx, off ->
                                                viewModel.saveScrollPosition(meta.id, meta.isPrivate, ch, idx, off)
                                            }
                                        )
                                    }
                                }

                                AppScreen.SETTINGS -> {
                                    SettingsScreen(
                                        settings = settings,
                                        downloadQueueSummary = run {
                                            val active = publicDownloadTasks.count { it.state.isPending || it.state == com.comicjunction.app.download.DownloadTaskState.PAUSED }
                                            val failed = publicDownloadTasks.count { it.state.isRetryable }
                                            when {
                                                active > 0 || failed > 0 -> "$active active • $failed failed"
                                                publicDownloadTasks.isNotEmpty() -> "${publicDownloadTasks.size} recent task(s)"
                                                else -> "Active, failed & saved chapters"
                                            }
                                        },
                                        onOpenDownloadManager = {
                                            downloadManagerIsPrivate = false
                                            showDownloadManager = true
                                        },
                                        adBlockDomainCount = viewModel.adBlocker.domainCount,
                                        blockedRuleCount = publicUserAdBlockRules.size,
                                        onOpenBlockedItems = viewModel::openBlockedItems,
                                        onBack = viewModel::closeSettings,
                                        onAdBlockDefaultChange = viewModel.settingsStore::setAdBlockDefaultEnabled,
                                        onDesktopModeChange = viewModel.settingsStore::setDesktopModeEnabled,
                                        onHapticsChange = viewModel.settingsStore::setHapticsEnabled,
                                        onAutoSaveUrlChange = viewModel.settingsStore::setAutoSaveUrlEnabled,
                                        onAutoPinNotificationChange = viewModel.settingsStore::setAutoPinNotificationOnStart,
                                        onAutoHideToolbarChange = viewModel.settingsStore::setAutoHideToolbarOnLaunch,
                                        onPanelModeDefaultChange = viewModel.settingsStore::setPanelModeDefaultEnabled,
                                        onDnsProviderChange = { provider ->
                                            viewModel.settingsStore.setDnsProviderKey(provider.key)
                                        },
                                        onDownloadCompressionChange = { preset ->
                                            viewModel.settingsStore.setDownloadCompressionKey(preset.key)
                                        },
                                        onNightModeChange = viewModel.settingsStore::setNightModeEnabled,
                                        onNightDimChange = viewModel.settingsStore::setNightDimLevel,
                                        onNightWarmthChange = viewModel.settingsStore::setNightWarmthLevel,
                                        onAmoledBlackChange = viewModel.settingsStore::setAmoledBlackEnabled,
                                        onNoVolumeModeChange = viewModel.settingsStore::setNoVolumeModeEnabled,
                                        onVolumeKeyNavChange = viewModel.settingsStore::setVolumeKeyNavEnabled,
                                        onResumeScrollChange = viewModel.settingsStore::setResumeScrollEnabled,
                                        onAutoScrollPresetChange = { preset ->
                                            viewModel.settingsStore.setAutoScrollPresetKey(preset.key)
                                        },
                                        onAutoScrollSpeedChange = viewModel.settingsStore::setAutoScrollSpeed,
                                        onAutoScrollChunkPauseChange = viewModel.settingsStore::setAutoScrollChunkPauseMs,
                                        onTapZonesChange = viewModel.settingsStore::setTapZonesEnabled,
                                        onKeepScreenOnChange = viewModel.settingsStore::setKeepScreenOnEnabled,
                                        onReadTimerChange = viewModel.settingsStore::setReadTimerMinutes,
                                        onInactivityTimeoutChange = viewModel.settingsStore::setInactivityTimeoutSec,
                                        onExportQualityChange = { quality ->
                                            viewModel.settingsStore.setExportQualityKey(quality.key)
                                        },
                                        onFastDownloadChange = viewModel.settingsStore::setFastDownloadEnabled,
                                        onFastDownloadConcurrencyChange = viewModel.settingsStore::setFastDownloadConcurrency,
                                        localServerStatus = localServerStatus,
                                        onStartLocalServer = {
                                            com.comicjunction.app.server.LocalServerService.start(this@MainActivity)
                                        },
                                        onStopLocalServer = {
                                            com.comicjunction.app.server.LocalServerService.stop(this@MainActivity)
                                        },
                                        onLocalServerPortChange = viewModel.settingsStore::setLocalServerPort,
                                        onLocalServerSyncLibraryChange = viewModel.settingsStore::setLocalServerSyncLibrary,
                                        onLocalServerProgressSyncChange = viewModel.settingsStore::setLocalServerAllowProgressSync,
                                        onLocalServerOfflineChange = viewModel.settingsStore::setLocalServerAllowOffline,
                                        onLocalServerDiscoverChange = viewModel.settingsStore::setLocalServerAllowDiscover,
                                        onLocalServerProxyChange = viewModel.settingsStore::setLocalServerAllowProxy,
                                        onLocalServerPasswordSave = viewModel.settingsStore::setLocalServerPassword,
                                        onLoadStorageStats = viewModel::loadCoverStorageStats,
                                        onLoadSafeCacheBytes = viewModel::loadSafeCacheSizeBytes,
                                        onClearSafeCache = viewModel::clearSafeCache,
                                        onLoadReaderSiteDataBytes = viewModel::loadReaderSiteDataBytes,
                                        onClearReaderSiteData = viewModel::clearReaderSiteData,
                                        onLoadOfflineStats = viewModel::loadPublicOfflineStats,
                                        onClearAllDownloads = viewModel::deleteAllPublicDownloads,
                                        isExporting = isExportingBackup,
                                        onStartExport = viewModel::startExportFlow,
                                        onInspectBackup = viewModel::inspectBackup,
                                        onImportBackup = viewModel::importBackup,
                                        exportHistoryEntries = exportHistoryEntries,
                                        onDeleteExportHistory = viewModel::deleteExportHistoryEntry,
                                        onClearExportHistory = viewModel::clearExportHistory,
                                        appUpdateState = appUpdateState,
                                        availableAppUpdate = availableAppUpdate,
                                        onCheckForAppUpdates = { viewModel.checkForAppUpdates(manual = true) },
                                        onAutoCheckAppUpdatesChange = viewModel.settingsStore::setAutoCheckAppUpdates,
                                        onIncludeBetaAppUpdatesChange = viewModel.settingsStore::setIncludeBetaAppUpdates,
                                        onShowWhatsNew = viewModel::showCurrentWhatsNew,
                                        onShowTutorial = { showTutorial = true }
                                    )
                                }

                                AppScreen.BLOCKED_ITEMS -> {
                                    BlockedItemsScreen(
                                        rules = publicUserAdBlockRules,
                                        isPrivate = false,
                                        onBack = viewModel::closeBlockedItems,
                                        onToggleRule = { id, enabled ->
                                            viewModel.toggleUserAdBlockRule(false, id, enabled)
                                        },
                                        onDeleteRule = { id ->
                                            viewModel.removeUserAdBlockRule(false, id)
                                        },
                                        onClearAll = {
                                            viewModel.clearUserAdBlockRules(false)
                                        }
                                    )
                                }

                                AppScreen.PRIVATE_HUB -> {
                                    val snap = vaultSnapshot
                                    if (snap != null) {
                                        PrivateHubScreen(
                                            items = snap.items,
                                            config = snap.config,
                                            activeTrackedId = activeTrackedId,
                                            activeTrackedIsPrivate = activeTrackedIsPrivate,
                                            snackbarHostState = snackbarHostState,
                                            onLoadCoverBytes = viewModel::loadPrivateCoverBytes,
                                            onAddClick = { showPrivateAddDialog = true },
                                            onReadClick = { viewModel.openPrivateReader(it) },
                                            onNotifyClick = { requestAndStartPrivateTracker(it) },
                                            onEditClick = { editingPrivateItem = it },
                                            onDiscoverClick = viewModel::openPrivateDiscover,
                                            onSettingsClick = viewModel::openPrivateSettings,
                                            onLockAndExit = { viewModel.lockVault(force = true) },
                                            offlineCounts = privateOfflineCounts,
                                            onOfflineClick = { item ->
                                                offlineSheetTarget = Triple(item.id, true, item.title)
                                            },
                                            downloadStatus = downloadStatus,
                                            onCancelDownload = viewModel::cancelDownloads,
                                            onDismissDownloadStatus = viewModel::dismissDownloadStatus,
                                            onTogglePauseDownload = viewModel::togglePauseDownloads,
                                            onOpenDownloadManager = {
                                                downloadManagerIsPrivate = true
                                                showDownloadManager = true
                                            }
                                        )
                                    }
                                }

                                AppScreen.PRIVATE_DISCOVER -> {
                                    if (vaultSnapshot != null) {
                                        DiscoverScreen(
                                            items = privateCatalogState.items,
                                            genres = privateCatalogState.genres,
                                            selectedSource = privateCatalogState.selectedSource,
                                            selectedCategory = privateCatalogState.selectedCategory,
                                            selectedGenreId = privateCatalogState.selectedGenreId,
                                            searchQuery = privateCatalogState.searchQuery,
                                            isLoading = privateCatalogState.isLoading,
                                            isLoadingMore = privateCatalogState.isLoadingMore,
                                            hasMore = privateCatalogState.hasMore,
                                            isFromCache = false,
                                            errorMessage = privateCatalogState.errorMessage,
                                            libraryTitlesLower = privateTitlesLower,
                                            snackbarHostState = snackbarHostState,
                                            onBack = viewModel::closePrivateDiscover,
                                            onSourceSelected = viewModel::selectPrivateCatalogSource,
                                            onCategorySelected = viewModel::selectPrivateCatalogCategory,
                                            onGenreSelected = viewModel::selectPrivateCatalogGenre,
                                            onSearchQueryChange = viewModel::setPrivateCatalogSearchQuery,
                                            onSubmitSearch = viewModel::submitPrivateCatalogSearch,
                                            onRefresh = viewModel::refreshPrivateCatalog,
                                            onLoadMore = viewModel::loadMorePrivateCatalog,
                                            onAddItem = { item ->
                                                viewModel.addPrivateFromCatalog(item, openImmediately = false)
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Added \"${item.title}\"")
                                                }
                                            },
                                            onFindAndRead = { item, useDdg ->
                                                viewModel.startDraftWebSearch(
                                                    title = item.title,
                                                    startingChapter = 0,
                                                    useDuckDuckGo = useDdg,
                                                    isPrivate = true,
                                                    suggestedCoverUrl = item.coverUrl
                                                )
                                            },
                                            onAddAndOpenDirect = { item ->
                                                viewModel.addPrivateFromCatalog(item, openImmediately = true)
                                            },
                                            selectedRating = privateCatalogState.selectedRating,
                                            onRatingSelected = viewModel::selectPrivateCatalogRating
                                        )
                                    }
                                }

                                AppScreen.PRIVATE_SETTINGS -> {
                                    val snap = vaultSnapshot
                                    if (snap != null) {
                                        PrivateSettingsScreen(
                                            config = snap.config,
                                            onBack = viewModel::closePrivateSettings,
                                            onChangeSequenceClick = { showSequenceChangeDialog = true },
                                            onAutoLockChange = { enabled ->
                                                viewModel.updateVaultConfig { it.copy(autoLockOnBackground = enabled) }
                                            },
                                            onPanicFlipChange = { enabled ->
                                                viewModel.updateVaultConfig { it.copy(panicFlipLock = enabled) }
                                            },
                                            onSecureScreenChange = { enabled ->
                                                viewModel.updateVaultConfig { it.copy(secureScreenEnabled = enabled) }
                                            },
                                            onDisguiseNotificationsChange = { enabled ->
                                                viewModel.updateVaultConfig { it.copy(disguiseNotifications = enabled) }
                                            },
                                            onDisableNotificationsChange = { enabled ->
                                                viewModel.updateVaultConfig { it.copy(disableNotifications = enabled) }
                                            },
                                            onOpenBlockedItems = viewModel::openPrivateBlockedItems,
                                            onLockNow = { viewModel.lockVault(force = true) },
                                            onWipeVault = viewModel::wipeVaultAndLock
                                        )
                                    }
                                }

                                AppScreen.PRIVATE_BLOCKED_ITEMS -> {
                                    val snap = vaultSnapshot
                                    if (snap != null) {
                                        BlockedItemsScreen(
                                            rules = snap.config.customAdBlockRules,
                                            isPrivate = true,
                                            onBack = viewModel::closePrivateBlockedItems,
                                            onToggleRule = { id, enabled ->
                                                viewModel.toggleUserAdBlockRule(true, id, enabled)
                                            },
                                            onDeleteRule = { id ->
                                                viewModel.removeUserAdBlockRule(true, id)
                                            },
                                            onClearAll = {
                                                viewModel.clearUserAdBlockRules(true)
                                            }
                                        )
                                    }
                                }

                                AppScreen.DISCOVER -> {
                                    DiscoverScreen(
                                        items = catalogState.items,
                                        genres = catalogState.genres,
                                        selectedSource = catalogState.selectedSource,
                                        selectedCategory = catalogState.selectedCategory,
                                        selectedGenreId = catalogState.selectedGenreId,
                                        searchQuery = catalogState.searchQuery,
                                        isLoading = catalogState.isLoading,
                                        isLoadingMore = catalogState.isLoadingMore,
                                        hasMore = catalogState.hasMore,
                                        isFromCache = catalogState.isFromCache,
                                        errorMessage = catalogState.errorMessage,
                                        libraryTitlesLower = libraryTitlesLower,
                                        snackbarHostState = snackbarHostState,
                                        onBack = viewModel::closeDiscover,
                                        onSourceSelected = viewModel::selectCatalogSource,
                                        onCategorySelected = viewModel::selectCatalogCategory,
                                        onGenreSelected = viewModel::selectCatalogGenre,
                                        onSearchQueryChange = viewModel::setCatalogSearchQuery,
                                        onSubmitSearch = viewModel::submitCatalogSearch,
                                        onRefresh = viewModel::refreshCatalog,
                                        onLoadMore = viewModel::loadMoreCatalog,
                                        onAddItem = { item ->
                                            viewModel.addFromCatalog(item, openImmediately = false)
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Added \"${item.title}\"")
                                            }
                                        },
                                        onFindAndRead = { item, useDdg ->
                                            viewModel.startDraftWebSearch(
                                                title = item.title,
                                                startingChapter = 0,
                                                useDuckDuckGo = useDdg,
                                                isPrivate = false,
                                                suggestedCoverUrl = item.coverUrl
                                            )
                                        },
                                        onAddAndOpenDirect = { item ->
                                            viewModel.addFromCatalog(item, openImmediately = true)
                                        }
                                    )
                                }

                                AppScreen.LIBRARY -> {
                                    LibraryScreen(
                                        items = filteredItems,
                                        totalCount = allItems.size,
                                        searchQuery = searchQuery,
                                        isSearchVisible = isSearchVisible,
                                        selectedFilter = selectedFilter,
                                        activeTrackedId = if (activeTrackedIsPrivate) null else activeTrackedId,
                                        snackbarHostState = snackbarHostState,
                                        onSearchQueryChange = viewModel::setSearchQuery,
                                        onToggleSearch = viewModel::toggleSearchVisible,
                                        onDiscoverClick = viewModel::openDiscover,
                                        onSettingsClick = viewModel::openSettings,
                                        onFilterSelected = viewModel::setFilter,
                                        onTriggerAction = viewModel::onLibraryTriggerAction,
                                        onAddClick = { showAddDialog = true },
                                        onReadClick = { manhwa ->
                                            viewModel.openReader(manhwa.id, manhwa.targetUrl)
                                        },
                                        onNotifyClick = { requestAndStartPublicTracker(it) },
                                        onEditClick = { editingManhwa = it },
                                        onDownloadClick = { libraryDownloadTarget = it },
                                        offlineCounts = publicOfflineCounts,
                                        onOfflineClick = { manhwa ->
                                            offlineSheetTarget = Triple(manhwa.id, false, manhwa.title)
                                        },
                                        downloadStatus = downloadStatus,
                                        onCancelDownload = viewModel::cancelDownloads,
                                        onDismissDownloadStatus = viewModel::dismissDownloadStatus,
                                        onTogglePauseDownload = viewModel::togglePauseDownloads,
                                        activeDownloadCount = publicDownloadTasks.count {
                                            it.state.isPending || it.state == com.comicjunction.app.download.DownloadTaskState.PAUSED
                                        },
                                        failedDownloadCount = publicDownloadTasks.count { it.state.isRetryable },
                                        onOpenDownloadManager = {
                                            downloadManagerIsPrivate = false
                                            showDownloadManager = true
                                        },
                                        updateRecords = updateRecords,
                                        updatesCount = updatesCount,
                                        updateCheckState = updateCheckState,
                                        onCheckUpdates = {
                                            viewModel.checkForChapterUpdates(
                                                onNoReading = {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("No series marked as \"Reading\" to check.")
                                                    }
                                                }
                                            )
                                        },
                                        onCancelUpdateCheck = viewModel::cancelChapterUpdateCheck,
                                        librarySort = LibrarySort.fromKey(settings.librarySortKey),
                                        onSortSelected = { sort ->
                                            viewModel.settingsStore.setLibrarySortKey(sort.key)
                                        },
                                        activeCListName = cLists.firstOrNull { it.id == activeCListId }?.name,
                                        onOpenCLists = { showCListsSheet = true },
                                        onAddToCList = { manhwa -> assignCListTarget = manhwa },
                                        isAwaitingPrivateExportUnlock = isAwaitingPrivateExportUnlock,
                                        onExportMainOnly = viewModel::switchPendingExportToMainOnly,
                                        onCancelPrivateExport = viewModel::cancelPendingPrivateExport
                                    )
                                    val summary = updateCheckState.lastSummary
                                    if (summary != null) {
                                        UpdateCheckSummaryDialog(
                                            summary = summary,
                                            onViewUpdates = {
                                                viewModel.dismissUpdateSummary()
                                                viewModel.setFilter(LibraryFilter.UPDATES)
                                            },
                                            onDismiss = viewModel::dismissUpdateSummary
                                        )
                                    }
                                    if (showCListsSheet) {
                                        CListsSheet(
                                            lists = cLists,
                                            activeListId = activeCListId,
                                            allItems = allItems,
                                            onSelectList = viewModel::selectCList,
                                            onCreateList = viewModel::createCList,
                                            onUpdateList = viewModel::updateCList,
                                            onDeleteList = viewModel::deleteCList,
                                            onDismiss = { showCListsSheet = false }
                                        )
                                    }
                                    val targetForCList = assignCListTarget
                                    if (targetForCList != null) {
                                        AssignCListDialog(
                                            manhwa = targetForCList,
                                            lists = cLists,
                                            onSave = { selectedIds ->
                                                viewModel.setCListsForSeries(targetForCList.id, selectedIds)
                                                assignCListTarget = null
                                            },
                                            onCreateAndAssign = { name, tags ->
                                                viewModel.createCListAndAssign(targetForCList.id, name, tags)
                                                assignCListTarget = null
                                            },
                                            onDismiss = { assignCListTarget = null }
                                        )
                                    }
                                }
                            }
                        }

                        val dlTarget = libraryDownloadTarget
                        if (dlTarget != null) {
                            val activePreset = CompressionPreset.fromKey(settings.downloadCompressionKey)
                            val hasOffline = (publicOfflineCounts[dlTarget.id] ?: 0) > 0

                            fun launchLibraryDownload(
                                count: Int,
                                rangeFrom: Int? = null,
                                rangeTo: Int? = null
                            ) {
                                val normalized = UrlUtils.normalizeUrl(dlTarget.targetUrl)
                                if (!UrlUtils.isHttpOrHttps(normalized)) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Add a valid chapter link to \"${dlTarget.title}\" first")
                                    }
                                    return
                                }
                                val startUrl = if (!MangaDexUrlParser.isMangaDexSeriesUrl(normalized) &&
                                    rangeFrom == null &&
                                    dlTarget.currentChapter > 0
                                ) {
                                    val urlCh = UrlUtils.extractChapterNumber(normalized)
                                    if (urlCh != null && urlCh != dlTarget.currentChapter) {
                                        UrlUtils.replaceChapterInUrl(normalized, dlTarget.currentChapter)
                                    } else {
                                        normalized
                                    }
                                } else {
                                    normalized
                                }
                                val startCh = rangeFrom ?: dlTarget.currentChapter.coerceAtLeast(1)
                                viewModel.startChapterDownload(
                                    manhwaId = dlTarget.id,
                                    isPrivate = false,
                                    title = dlTarget.title,
                                    chapter = startCh,
                                    currentUrl = startUrl,
                                    initialPayload = ExtractedChapterPayload(emptyList(), null, false),
                                    chapterCount = count,
                                    userAgent = null,
                                    cookies = null,
                                    endChapter = rangeTo,
                                    isInitialPayloadComplete = false,
                                    skipExisting = skipExistingOnDownload
                                )
                            }

                            DownloadOptionsSheet(
                                title = dlTarget.title,
                                currentChapter = dlTarget.currentChapter.coerceAtLeast(1),
                                selectedCompression = activePreset,
                                hasCurrentOffline = hasOffline,
                                isDownloading = downloadStatus.isRunning,
                                onCompressionChange = { preset ->
                                    viewModel.settingsStore.setDownloadCompressionKey(preset.key)
                                },
                                onDownloadCount = { count -> launchLibraryDownload(count = count) },
                                onDownloadRange = { from, to ->
                                    launchLibraryDownload(
                                        count = (to - from + 1).coerceAtLeast(1),
                                        rangeFrom = from,
                                        rangeTo = to
                                    )
                                },
                                onOpenOfflineCurrent = {
                                    offlineSheetTarget = Triple(dlTarget.id, false, dlTarget.title)
                                },
                                onDismiss = { libraryDownloadTarget = null },
                                skipExisting = skipExistingOnDownload,
                                onSkipExistingChange = viewModel.settingsStore::setSkipExistingOnDownload,
                                onOpenDownloadManager = {
                                    downloadManagerIsPrivate = false
                                    showDownloadManager = true
                                }
                            )
                        }

                        if (showDownloadManager) {
                            val isPrivateSheet = downloadManagerIsPrivate && vaultSnapshot != null
                            com.comicjunction.app.ui.components.DownloadManagerSheet(
                                isPrivate = isPrivateSheet,
                                tasks = if (isPrivateSheet) privateDownloadTasks else publicDownloadTasks,
                                status = downloadStatus,
                                onTogglePause = viewModel::togglePauseDownloads,
                                onCancelActive = viewModel::cancelDownloads,
                                onRetryTask = viewModel::retryDownloadTask,
                                onRemoveTask = viewModel::removeDownloadTask,
                                onClearCompleted = { viewModel.clearCompletedDownloads(isPrivateSheet) },
                                onOpenSeries = { seriesId ->
                                    if (isPrivateSheet) {
                                        vaultSnapshot?.items?.firstOrNull { it.id == seriesId }?.let { item ->
                                            viewModel.openPrivateReader(item)
                                        }
                                    } else {
                                        viewModel.openReader(seriesId)
                                    }
                                },
                                onDismiss = { showDownloadManager = false }
                            )
                        }

                        val sheetTarget = offlineSheetTarget
                        if (sheetTarget != null) {
                            OfflineChaptersSheet(
                                title = sheetTarget.third,
                                chapters = offlineSheetChapters,
                                isPrivate = sheetTarget.second,
                                isExporting = isExportingChapters,
                                exportProgressText = chapterExportProgress,
                                exportQuality = ExportQuality.fromKey(settings.exportQualityKey),
                                onExportQualityChange = { q ->
                                    viewModel.settingsStore.setExportQualityKey(q.key)
                                },
                                onExportPdf = if (!sheetTarget.second) {
                                    { chosenChapters ->
                                        pendingChapterExport = PendingChapterExport(
                                            manhwaId = sheetTarget.first,
                                            title = sheetTarget.third,
                                            chapters = chosenChapters
                                        )
                                        val fileName = ChapterExporter.defaultExportFileName(
                                            title = sheetTarget.third,
                                            chapters = chosenChapters
                                        )
                                        exportPdfLauncher.launch(fileName)
                                    }
                                } else {
                                    null
                                },
                                onReadChapter = { ch ->
                                    viewModel.openOfflineReader(
                                        manhwaId = sheetTarget.first,
                                        isPrivate = sheetTarget.second,
                                        title = sheetTarget.third,
                                        chapter = ch
                                    )
                                },
                                onDeleteChapter = { ch ->
                                    scope.launch {
                                        viewModel.deleteOfflineChapter(sheetTarget.first, sheetTarget.second, ch)
                                        val refreshed = viewModel.listOfflineChapters(sheetTarget.first, sheetTarget.second)
                                        offlineSheetChapters = refreshed
                                        if (refreshed.isEmpty()) offlineSheetTarget = null
                                    }
                                },
                                onDeleteAll = {
                                    scope.launch {
                                        viewModel.deleteSeriesOfflineDownloads(sheetTarget.first, sheetTarget.second)
                                        offlineSheetTarget = null
                                    }
                                },
                                onDismiss = { offlineSheetTarget = null }
                            )
                        }

                        val exportedInfo = completedPdfExport
                        if (exportedInfo != null) {
                            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { completedPdfExport = null },
                                containerColor = ComicColors.SurfaceElevated,
                                title = {
                                    androidx.compose.material3.Text(
                                        text = "Exported Series",
                                        color = ComicColors.TextPrimary
                                    )
                                },
                                text = {
                                    androidx.compose.foundation.layout.Column(
                                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                                    ) {
                                        androidx.compose.material3.Text(
                                            text = "${exportedInfo.title} • ${exportedInfo.chaptersLabel} (${exportedInfo.pageCount} pages)\n\nUse this password to open the PDF. It is also saved in Settings → Export History.",
                                            color = ComicColors.TextSecondary
                                        )
                                        androidx.compose.material3.Surface(
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                                            color = ComicColors.Surface,
                                            border = androidx.compose.foundation.BorderStroke(
                                                1.dp,
                                                ComicColors.Primary.copy(alpha = 0.55f)
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            androidx.compose.material3.Text(
                                                text = exportedInfo.password,
                                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium.copy(
                                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                                ),
                                                color = ComicColors.Primary,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                },
                                confirmButton = {
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(exportedInfo.password))
                                            completedPdfExport = null
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Copied password: ${exportedInfo.password}")
                                            }
                                        }
                                    ) {
                                        androidx.compose.material3.Text("Copy Password", color = ComicColors.Primary)
                                    }
                                },
                                dismissButton = {
                                    androidx.compose.material3.TextButton(onClick = { completedPdfExport = null }) {
                                        androidx.compose.material3.Text("Done", color = ComicColors.TextSecondary)
                                    }
                                }
                            )
                        }

                        AppGlobalDialogs(
                            viewModel = viewModel,
                            currentScreen = currentScreen,
                            showAddDialog = showAddDialog,
                            onDismissAddDialog = { showAddDialog = false },
                            editingManhwa = editingManhwa,
                            onDismissEditingManhwa = { editingManhwa = null },
                            vaultSnapshot = vaultSnapshot,
                            showSequenceChangeDialog = showSequenceChangeDialog,
                            onDismissSequenceChangeDialog = { showSequenceChangeDialog = false },
                            showPrivateAddDialog = showPrivateAddDialog,
                            onDismissPrivateAddDialog = { showPrivateAddDialog = false },
                            editingPrivateItem = editingPrivateItem,
                            onDismissEditingPrivateItem = { editingPrivateItem = null },
                            nativeWebSearch = nativeWebSearch,
                            appUpdateState = if (showTutorial || showBootSplash) {
                                com.comicjunction.app.appupdate.AppUpdateState.Idle
                            } else {
                                appUpdateState
                            },
                            onRequestInstallPermission = {
                                runCatching {
                                    unknownSourcesLauncher.launch(
                                        com.comicjunction.app.appupdate.AppUpdateInstaller.createUnknownSourcesIntent(this@MainActivity)
                                    )
                                }
                            },
                            onOpenReleasePage = { url ->
                                com.comicjunction.app.appupdate.AppUpdateInstaller.openReleasePage(this@MainActivity, url)
                            }
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showTutorial && !showBootSplash,
                        enter = fadeIn(tween(260)),
                        exit = fadeOut(tween(220))
                    ) {
                        OnboardingTutorial(
                            onFinished = {
                                viewModel.settingsStore.setHasSeenTutorial(true)
                                showTutorial = false
                            }
                        )
                    }

                    if (showBootSplash) {
                        BookPortalSplash(
                            onFirstFrameReady = { mountAppContent = true },
                            onFinished = {
                                mountAppContent = true
                                showBootSplash = false
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun handleNavigationIntent(intent: Intent?): Boolean {
        val manhwaId = intent?.getLongExtra(EXTRA_OPEN_MANHWA_ID, -1L) ?: -1L
        if (manhwaId > 0L) {
            viewModel.openReader(manhwaId)
            intent?.removeExtra(EXTRA_OPEN_MANHWA_ID)
            return true
        }
        return false
    }

    companion object {
        const val EXTRA_OPEN_MANHWA_ID = "extra_open_manhwa_id"
    }
}
