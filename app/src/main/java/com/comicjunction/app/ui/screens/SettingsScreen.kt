package com.comicjunction.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.comicjunction.app.server.LocalServerStatus
import com.comicjunction.app.ui.components.LocalServerSettingsCard
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comicjunction.app.BuildConfig
import com.comicjunction.app.backup.BackupManifest
import com.comicjunction.app.backup.ImportResultSummary
import com.comicjunction.app.backup.WrongPasswordException
import com.comicjunction.app.data.AutoScrollPreset
import com.comicjunction.app.data.ExportQuality
import com.comicjunction.app.data.SettingsState
import com.comicjunction.app.download.CompressionPreset
import com.comicjunction.app.download.ExportHistoryEntry
import com.comicjunction.app.download.PublicOfflineStats
import com.comicjunction.app.network.DnsProvider
import com.comicjunction.app.storage.CoverStorageStats
import com.comicjunction.app.ui.components.AutoScrollLivePreviewBox
import com.comicjunction.app.ui.components.ExportBackupDialog
import com.comicjunction.app.ui.components.ExportHistorySheet
import com.comicjunction.app.ui.components.formatBytes
import com.comicjunction.app.ui.components.ImportBackupDialog
import com.comicjunction.app.ui.components.NightModeLivePreviewOverlay
import com.comicjunction.app.ui.theme.ComicColors
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: SettingsState,
    adBlockDomainCount: Int,
    blockedRuleCount: Int = 0,
    onOpenBlockedItems: () -> Unit = {},
    onBack: () -> Unit,
    onAdBlockDefaultChange: (Boolean) -> Unit,
    onDesktopModeChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onAutoSaveUrlChange: (Boolean) -> Unit,
    onAutoPinNotificationChange: (Boolean) -> Unit,
    onAutoHideToolbarChange: (Boolean) -> Unit,
    onPanelModeDefaultChange: (Boolean) -> Unit = {},
    onDnsProviderChange: (DnsProvider) -> Unit = {},
    onDownloadCompressionChange: (CompressionPreset) -> Unit = {},
    onNightModeChange: (Boolean) -> Unit = {},
    onNightDimChange: (Float) -> Unit = {},
    onNightWarmthChange: (Float) -> Unit = {},
    onAmoledBlackChange: (Boolean) -> Unit = {},
    onNoVolumeModeChange: (Boolean) -> Unit = {},
    onVolumeKeyNavChange: (Boolean) -> Unit = {},
    onResumeScrollChange: (Boolean) -> Unit = {},
    onAutoScrollPresetChange: (AutoScrollPreset) -> Unit = {},
    onAutoScrollSpeedChange: (Float) -> Unit = {},
    onAutoScrollChunkPauseChange: (Int) -> Unit = {},
    onTapZonesChange: (Boolean) -> Unit = {},
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    onReadTimerChange: (Int) -> Unit = {},
    onInactivityTimeoutChange: (Int) -> Unit = {},
    onExportQualityChange: (ExportQuality) -> Unit = {},
    onFastDownloadChange: (Boolean) -> Unit = {},
    onFastDownloadConcurrencyChange: (Int) -> Unit = {},
    localServerStatus: LocalServerStatus = LocalServerStatus(),
    onStartLocalServer: () -> Unit = {},
    onStopLocalServer: () -> Unit = {},
    onLocalServerPortChange: (Int) -> Unit = {},
    onLocalServerSyncLibraryChange: (Boolean) -> Unit = {},
    onLocalServerProgressSyncChange: (Boolean) -> Unit = {},
    onLocalServerOfflineChange: (Boolean) -> Unit = {},
    onLocalServerDiscoverChange: (Boolean) -> Unit = {},
    onLocalServerProxyChange: (Boolean) -> Unit = {},
    onLocalServerPasswordSave: (String) -> Unit = {},
    downloadQueueSummary: String = "Active, failed & saved chapters",
    onOpenDownloadManager: () -> Unit = {},
    onLoadStorageStats: suspend () -> CoverStorageStats,
    onLoadSafeCacheBytes: suspend () -> Long,
    onClearSafeCache: suspend () -> Long,
    onLoadReaderSiteDataBytes: suspend () -> Long,
    onClearReaderSiteData: suspend () -> Long,
    onLoadOfflineStats: suspend () -> PublicOfflineStats = { PublicOfflineStats(0, 0, 0L) },
    onClearAllDownloads: suspend () -> Long = { 0L },
    isExporting: Boolean = false,
    onStartExport: (Boolean, String?) -> Unit = { _, _ -> },
    onInspectBackup: suspend (Uri) -> Result<BackupManifest> = {
        Result.failure(IllegalStateException("Backup not available"))
    },
    onImportBackup: suspend (Uri, Boolean, Boolean, String?) -> Result<ImportResultSummary> = { _, _, _, _ ->
        Result.failure(IllegalStateException("Backup not available"))
    },
    exportHistoryEntries: List<ExportHistoryEntry> = emptyList(),
    onDeleteExportHistory: (String) -> Unit = {},
    onClearExportHistory: () -> Unit = {},
    appUpdateState: com.comicjunction.app.appupdate.AppUpdateState = com.comicjunction.app.appupdate.AppUpdateState.Idle,
    availableAppUpdate: com.comicjunction.app.appupdate.AppUpdateInfo? = null,
    onCheckForAppUpdates: () -> Unit = {},
    onAutoCheckAppUpdatesChange: (Boolean) -> Unit = {},
    onIncludeBetaAppUpdatesChange: (Boolean) -> Unit = {},
    onShowWhatsNew: () -> Unit = {},
    onShowTutorial: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var storageStats by remember { mutableStateOf<CoverStorageStats?>(null) }
    var safeCacheBytes by remember { mutableStateOf<Long?>(null) }
    var readerSiteDataBytes by remember { mutableStateOf<Long?>(null) }
    var offlineStats by remember { mutableStateOf<PublicOfflineStats?>(null) }
    var isClearingCache by remember { mutableStateOf(false) }
    var isClearingSiteData by remember { mutableStateOf(false) }
    var isClearingDownloads by remember { mutableStateOf(false) }
    var showClearSiteDataDialog by remember { mutableStateOf(false) }
    var showClearDownloadsDialog by remember { mutableStateOf(false) }
    var showExportHistorySheet by remember { mutableStateOf(false) }
    var activeNightPreview by remember { mutableStateOf<String?>(null) }

    var showExportDialog by remember { mutableStateOf(false) }

    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingImportManifest by remember { mutableStateOf<BackupManifest?>(null) }
    var isImporting by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = onInspectBackup(uri)
                res.onSuccess { manifest ->
                    importError = null
                    pendingImportUri = uri
                    pendingImportManifest = manifest
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "Could not open backup file")
                }
            }
        }
    }

    var selectedCategory by remember { mutableStateOf<SettingsCategory?>(null) }

    LaunchedEffect(Unit) {
        storageStats = onLoadStorageStats()
        safeCacheBytes = onLoadSafeCacheBytes()
        readerSiteDataBytes = onLoadReaderSiteDataBytes()
        offlineStats = onLoadOfflineStats()
    }

    val handleBack: () -> Unit = {
        if (selectedCategory != null) {
            selectedCategory = null
        } else {
            onBack()
        }
    }
    BackHandler(onBack = handleBack)

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = ComicColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ComicColors.Background,
                    titleContentColor = ComicColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = ComicColors.TextPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = selectedCategory?.title ?: "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        color = ComicColors.TextPrimary
                    )
                }
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = selectedCategory,
            transitionSpec = {
                val forward = targetState != null && initialState == null
                if (forward) {
                    (slideInHorizontally(tween(220)) { it / 4 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(140)))
                } else {
                    (slideInHorizontally(tween(220)) { -it / 6 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(140)))
                }
            },
            label = "SettingsCategoryTransition"
        ) { category ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (category == null) {
                item {
                    val readerSummary = buildList {
                        if (settings.panelModeDefaultEnabled) add("Panel Mode")
                        if (settings.adBlockDefaultEnabled) add("AdBlock")
                        if (settings.desktopModeEnabled) add("Desktop")
                        if (settings.hapticsEnabled) add("Haptics")
                    }.ifEmpty { listOf("Tap to configure reader defaults") }.joinToString(" • ")

                    val displaySummary = buildList {
                        add(if (settings.nightModeEnabled) "Night Mode ${(settings.nightDimLevel * 100f).roundToInt()}%" else "Night Mode off")
                        if (settings.amoledBlackEnabled) add("AMOLED Black")
                    }.joinToString(" • ")

                    val activePreset = AutoScrollPreset.fromKey(settings.autoScrollPresetKey)
                    val controlsSummary = buildList {
                        add(if (activePreset == AutoScrollPreset.CHUNK) "Chunk scroll" else "Continuous scroll")
                        add("${settings.autoScrollSpeed.roundToInt()} px/s")
                        if (settings.tapZonesEnabled) add("Tap zones")
                    }.joinToString(" • ")

                    SettingsSection(title = "Reading") {
                        SettingsCategoryRow(
                            icon = Icons.Rounded.AutoAwesome,
                            iconTint = ComicColors.Primary,
                            title = SettingsCategory.READER.title,
                            subtitle = readerSummary,
                            onClick = { selectedCategory = SettingsCategory.READER }
                        )
                        SettingsDivider()
                        SettingsCategoryRow(
                            icon = Icons.Rounded.NightlightRound,
                            iconTint = ComicColors.Amber,
                            title = SettingsCategory.DISPLAY.title,
                            subtitle = displaySummary,
                            badgeText = if (settings.nightModeEnabled) "ON" else null,
                            badgeColor = ComicColors.Amber,
                            onClick = { selectedCategory = SettingsCategory.DISPLAY }
                        )
                        SettingsDivider()
                        SettingsCategoryRow(
                            icon = Icons.Rounded.TouchApp,
                            iconTint = ComicColors.Sky,
                            title = SettingsCategory.CONTROLS.title,
                            subtitle = controlsSummary,
                            onClick = { selectedCategory = SettingsCategory.CONTROLS }
                        )
                    }
                }

                item {
                    val dlStats = offlineStats
                    val downloadsSummary = buildList {
                        if (settings.fastDownloadEnabled) add("Fast DL (${settings.fastDownloadConcurrency})") else add("Single-page DL")
                        when {
                            dlStats == null -> add("Calculating saved…")
                            dlStats.chapterCount == 0 -> add("No saved chapters")
                            else -> add("${dlStats.chapterCount} saved • ${formatBytes(dlStats.totalBytes)}")
                        }
                    }.joinToString(" • ")

                    val activeDns = DnsProvider.fromKey(settings.dnsProviderKey)
                    val networkSummary = buildList {
                        add("DoH: ${activeDns.label}")
                        add(if (localServerStatus.isRunning) "Server port ${localServerStatus.port}" else "Server off")
                    }.joinToString(" • ")

                    val siteBytes = readerSiteDataBytes
                    val isSiteDataHeavy = siteBytes != null && siteBytes >= 150L * 1024L * 1024L
                    val storageSummary = buildList {
                        val cacheLabel = safeCacheBytes?.let { formatBytes(it) } ?: "Calculating…"
                        add("Cache $cacheLabel")
                        add("Export & restore")
                    }.joinToString(" • ")

                    SettingsSection(title = "Library & Connectivity") {
                        SettingsCategoryRow(
                            icon = Icons.Rounded.DownloadDone,
                            iconTint = ComicColors.Emerald,
                            title = SettingsCategory.DOWNLOADS.title,
                            subtitle = downloadsSummary,
                            onClick = { selectedCategory = SettingsCategory.DOWNLOADS }
                        )
                        SettingsDivider()
                        SettingsCategoryRow(
                            icon = Icons.Rounded.Dns,
                            iconTint = ComicColors.Sky,
                            title = SettingsCategory.NETWORK.title,
                            subtitle = networkSummary,
                            badgeText = if (localServerStatus.isRunning) "LIVE" else null,
                            badgeColor = ComicColors.Emerald,
                            onClick = { selectedCategory = SettingsCategory.NETWORK }
                        )
                        SettingsDivider()
                        SettingsCategoryRow(
                            icon = Icons.Rounded.Storage,
                            iconTint = if (isSiteDataHeavy) ComicColors.Amber else ComicColors.Primary,
                            title = SettingsCategory.STORAGE.title,
                            subtitle = storageSummary,
                            badgeText = if (isSiteDataHeavy) "HEAVY" else null,
                            badgeColor = ComicColors.Amber,
                            onClick = { selectedCategory = SettingsCategory.STORAGE }
                        )
                    }
                }

                item {
                    val aboutSummary = when {
                        appUpdateState is com.comicjunction.app.appupdate.AppUpdateState.Checking ->
                            "Checking for updates…"
                        availableAppUpdate != null ->
                            "v${BuildConfig.VERSION_NAME} • Update v${availableAppUpdate.versionName} available"
                        else ->
                            "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) • Updates & guide"
                    }
                    SettingsSection(title = "App") {
                        SettingsCategoryRow(
                            icon = Icons.Rounded.SystemUpdate,
                            iconTint = if (availableAppUpdate != null) ComicColors.Emerald else ComicColors.Sky,
                            title = SettingsCategory.ABOUT.title,
                            subtitle = aboutSummary,
                            badgeText = if (availableAppUpdate != null) "NEW" else null,
                            badgeColor = ComicColors.Emerald,
                            onClick = { selectedCategory = SettingsCategory.ABOUT }
                        )
                    }
                }
            }

            if (category == SettingsCategory.READER) item {
                SettingsSection(title = "Reader") {
                    SettingsToggleRow(
                        icon = Icons.Rounded.AutoAwesome,
                        iconTint = ComicColors.Primary,
                        title = "Panel Mode by default",
                        subtitle = "Always open chapters in Panel Mode (when off, remembers each series)",
                        checked = settings.panelModeDefaultEnabled,
                        onCheckedChange = onPanelModeDefaultChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Shield,
                        iconTint = ComicColors.Emerald,
                        title = "AdBlock by default",
                        subtitle = "Block ads and pop-ups automatically",
                        checked = settings.adBlockDefaultEnabled,
                        onCheckedChange = onAdBlockDefaultChange
                    )
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenBlockedItems)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ComicColors.Amber.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                tint = ComicColors.Amber,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Blocked Items",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = if (blockedRuleCount == 0) {
                                    "Manage custom ad rules • $adBlockDomainCount built-in domains"
                                } else {
                                    "$blockedRuleCount custom rule(s) • $adBlockDomainCount built-in domains"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open Blocked Items",
                            tint = ComicColors.TextMuted
                        )
                    }
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.DesktopWindows,
                        iconTint = ComicColors.Primary,
                        title = "Desktop mode",
                        subtitle = "Request desktop pages in the reader",
                        checked = settings.desktopModeEnabled,
                        onCheckedChange = onDesktopModeChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Save,
                        iconTint = ComicColors.Primary,
                        title = "Auto-save chapter link",
                        subtitle = "Resume from the last chapter page you opened",
                        checked = settings.autoSaveUrlEnabled,
                        onCheckedChange = onAutoSaveUrlChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.NotificationsActive,
                        iconTint = ComicColors.Emerald,
                        title = "Pin notification on Start",
                        subtitle = "Show tracker notification when auto-tracking starts",
                        checked = settings.autoPinNotificationOnStart,
                        onCheckedChange = onAutoPinNotificationChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.TouchApp,
                        iconTint = ComicColors.Sky,
                        title = "Haptic feedback",
                        subtitle = "Vibrate lightly on reader buttons",
                        checked = settings.hapticsEnabled,
                        onCheckedChange = onHapticsChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.VisibilityOff,
                        iconTint = ComicColors.Amber,
                        title = "Start with toolbar hidden",
                        subtitle = "Collapse reader controls on open",
                        checked = settings.autoHideToolbarOnLaunch,
                        onCheckedChange = onAutoHideToolbarChange
                    )
                }
            }

            if (category == SettingsCategory.DISPLAY) item {
                SettingsSection(title = "Night Mode & Display") {
                    SettingsToggleRow(
                        icon = Icons.Rounded.NightlightRound,
                        iconTint = ComicColors.Amber,
                        title = "Night Mode",
                        subtitle = "Screen dimmer & warm filter over reader pages",
                        checked = settings.nightModeEnabled,
                        onCheckedChange = onNightModeChange
                    )
                    if (settings.nightModeEnabled) {
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Dimmer strength",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ComicColors.TextPrimary
                                )
                                Text(
                                    text = "${(settings.nightDimLevel * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ComicColors.Primary
                                )
                            }
                            Slider(
                                value = settings.nightDimLevel,
                                onValueChange = {
                                    activeNightPreview = "dim"
                                    onNightDimChange(it)
                                },
                                onValueChangeFinished = { activeNightPreview = null },
                                valueRange = 0f..0.80f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ComicColors.Primary,
                                    activeTrackColor = ComicColors.Primary,
                                    inactiveTrackColor = ComicColors.SurfaceHigh
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Warm tint (blue-light filter)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ComicColors.TextPrimary
                                )
                                Text(
                                    text = "${(settings.nightWarmthLevel * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ComicColors.Amber
                                )
                            }
                            Slider(
                                value = settings.nightWarmthLevel,
                                onValueChange = {
                                    activeNightPreview = "warmth"
                                    onNightWarmthChange(it)
                                },
                                onValueChangeFinished = { activeNightPreview = null },
                                valueRange = 0f..0.65f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ComicColors.Amber,
                                    activeTrackColor = ComicColors.Amber,
                                    inactiveTrackColor = ComicColors.SurfaceHigh
                                )
                            )
                        }
                    }
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Contrast,
                        iconTint = ComicColors.TextPrimary,
                        title = "True AMOLED Black",
                        subtitle = "Use pure #000000 backgrounds across the app",
                        checked = settings.amoledBlackEnabled,
                        onCheckedChange = onAmoledBlackChange
                    )
                }
            }

            if (category == SettingsCategory.CONTROLS) item {
                SettingsSection(title = "Controls & Timers") {
                    SettingsToggleRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeOff,
                        iconTint = ComicColors.Danger,
                        title = "No Volume Mode (Force Mute)",
                        subtitle = "Keep app & browser sound at 0 to block surprise video/ad audio",
                        checked = settings.noVolumeModeEnabled,
                        onCheckedChange = onNoVolumeModeChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        iconTint = ComicColors.Sky,
                        title = "Volume key navigation",
                        subtitle = "Single press: scroll up/down • Double press: next/prev chapter",
                        checked = settings.volumeKeyNavEnabled,
                        onCheckedChange = onVolumeKeyNavChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Restore,
                        iconTint = ComicColors.Emerald,
                        title = "Resume scroll position",
                        subtitle = "Remember exact page offset per series & chapter (RAM-only in Private Hub)",
                        checked = settings.resumeScrollEnabled,
                        onCheckedChange = onResumeScrollChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.TouchApp,
                        iconTint = ComicColors.Primary,
                        title = "Tap zones",
                        subtitle = "Left: scroll up • Center: menu • Right: scroll down",
                        checked = settings.tapZonesEnabled,
                        onCheckedChange = onTapZonesChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.ScreenLockPortrait,
                        iconTint = ComicColors.Emerald,
                        title = "Keep screen awake",
                        subtitle = "Prevent screen sleep while reading",
                        checked = settings.keepScreenOnEnabled,
                        onCheckedChange = onKeepScreenOnChange
                    )
                    SettingsDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = ComicColors.Sky, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Read timer (stops auto-scroll & dims)",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                                val selected = settings.readTimerMinutes == mins
                                FilterChip(
                                    selected = selected,
                                    onClick = { onReadTimerChange(mins) },
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ComicColors.SurfaceHigh,
                                        selectedContainerColor = ComicColors.SkyContainer,
                                        selectedLabelColor = ComicColors.Sky
                                    )
                                )
                            }
                        }
                    }
                    SettingsDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = ComicColors.Danger, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Inactivity auto-kill (auto leave app)",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                0 to "Off",
                                30 to "30s",
                                60 to "1m",
                                120 to "2m",
                                300 to "5m",
                                600 to "10m"
                            ).forEach { (secs, label) ->
                                val selected = settings.inactivityTimeoutSec == secs
                                FilterChip(
                                    selected = selected,
                                    onClick = { onInactivityTimeoutChange(secs) },
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ComicColors.SurfaceHigh,
                                        selectedContainerColor = ComicColors.DangerContainer,
                                        selectedLabelColor = ComicColors.Danger
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (category == SettingsCategory.CONTROLS) item {
                val activePreset = AutoScrollPreset.fromKey(settings.autoScrollPresetKey)
                SettingsSection(title = "Auto-Scroll") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AutoScrollPreset.entries.forEach { preset ->
                                val selected = preset == activePreset
                                FilterChip(
                                    selected = selected,
                                    onClick = { onAutoScrollPresetChange(preset) },
                                    label = {
                                        Text(
                                            text = if (preset == AutoScrollPreset.CHUNK) "Chunk (scroll → pause)" else "Continuous",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ComicColors.SurfaceHigh,
                                        selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                                        selectedLabelColor = ComicColors.Primary
                                    )
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Speed, contentDescription = null, tint = ComicColors.Primary, modifier = Modifier.size(16.dp))
                                Text("Speed", style = MaterialTheme.typography.titleSmall, color = ComicColors.TextPrimary)
                            }
                            Text(
                                text = "${settings.autoScrollSpeed.roundToInt()} px/s",
                                style = MaterialTheme.typography.labelLarge,
                                color = ComicColors.Primary
                            )
                        }
                        Slider(
                            value = settings.autoScrollSpeed,
                            onValueChange = onAutoScrollSpeedChange,
                            valueRange = 15f..220f,
                            colors = SliderDefaults.colors(
                                thumbColor = ComicColors.Primary,
                                activeTrackColor = ComicColors.Primary,
                                inactiveTrackColor = ComicColors.SurfaceHigh
                            )
                        )
                        if (activePreset == AutoScrollPreset.CHUNK) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Chunk pause", style = MaterialTheme.typography.titleSmall, color = ComicColors.TextPrimary)
                                Text(
                                    text = String.format(Locale.US, "%.1fs", settings.autoScrollChunkPauseMs / 1000f),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ComicColors.Sky
                                )
                            }
                            Slider(
                                value = settings.autoScrollChunkPauseMs.toFloat(),
                                onValueChange = { onAutoScrollChunkPauseChange(it.roundToInt()) },
                                valueRange = 500f..5000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ComicColors.Sky,
                                    activeTrackColor = ComicColors.Sky,
                                    inactiveTrackColor = ComicColors.SurfaceHigh
                                )
                            )
                        }
                        AutoScrollLivePreviewBox(
                            preset = activePreset,
                            speedPxPerSec = settings.autoScrollSpeed,
                            chunkPauseMs = settings.autoScrollChunkPauseMs
                        )
                    }
                }
            }

            if (category == SettingsCategory.DOWNLOADS) item {
                val activeQuality = ExportQuality.fromKey(settings.exportQualityKey)
                SettingsSection(title = "Downloads & Export") {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Speed,
                        iconTint = ComicColors.Emerald,
                        title = "Fast Download (batch pages)",
                        subtitle = if (settings.fastDownloadEnabled) {
                            "Downloads ${settings.fastDownloadConcurrency} pages at once"
                        } else {
                            "Download 1 page at a time (safer on strict sites)"
                        },
                        checked = settings.fastDownloadEnabled,
                        onCheckedChange = onFastDownloadChange
                    )
                    if (settings.fastDownloadEnabled) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Pages downloaded at the same time",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(2, 3, 4, 5, 6, 8).forEach { count ->
                                    val selected = settings.fastDownloadConcurrency == count
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onFastDownloadConcurrencyChange(count) },
                                        label = { Text("$count", style = MaterialTheme.typography.labelMedium) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = ComicColors.SurfaceHigh,
                                            selectedContainerColor = ComicColors.EmeraldContainer,
                                            selectedLabelColor = ComicColors.Emerald
                                        )
                                    )
                                }
                            }
                        }
                    }
                    SettingsDivider()
                    SettingsInfoRow(
                        icon = Icons.Rounded.PictureAsPdf,
                        iconTint = ComicColors.Primary,
                        title = "PDF quality & compression",
                        subtitle = activeQuality.detail
                    )
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExportQuality.entries.forEach { q ->
                            val selected = q == activeQuality
                            FilterChip(
                                selected = selected,
                                onClick = { onExportQualityChange(q) },
                                label = { Text(q.label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ComicColors.SurfaceHigh,
                                    selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                                    selectedLabelColor = ComicColors.Primary
                                )
                            )
                        }
                    }
                }
            }

            if (category == SettingsCategory.NETWORK) item {
                val activeDns = DnsProvider.fromKey(settings.dnsProviderKey)
                SettingsSection(title = "Network & DNS") {
                    SettingsInfoRow(
                        icon = Icons.Rounded.Dns,
                        iconTint = ComicColors.Sky,
                        title = "DNS-over-HTTPS (DoH)",
                        subtitle = activeDns.description
                    )
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DnsProvider.entries.forEach { provider ->
                            val selected = provider == activeDns
                            FilterChip(
                                selected = selected,
                                onClick = { onDnsProviderChange(provider) },
                                label = {
                                    Text(
                                        text = provider.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ComicColors.SurfaceHigh,
                                    labelColor = ComicColors.TextSecondary,
                                    selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                                    selectedLabelColor = ComicColors.Primary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = ComicColors.Border,
                                    selectedBorderColor = ComicColors.Primary.copy(alpha = 0.7f)
                                )
                            )
                        }
                    }
                    Text(
                        text = "Applies to Panel Mode, Discover, covers & downloads. WebView follows Android Private DNS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            if (category == SettingsCategory.STORAGE) item {
                SettingsSection(title = "Storage") {
                    val statsText = storageStats?.let {
                        "${it.coverCount} cover${if (it.coverCount == 1) "" else "s"} • ${formatBytes(it.totalBytes)}"
                    } ?: "Calculating..."
                    val cacheText = safeCacheBytes?.let {
                        "${formatBytes(it)} • Keeps library, covers & progress"
                    } ?: "Calculating..."
                    val siteBytes = readerSiteDataBytes
                    val isSiteDataHeavy = siteBytes != null && siteBytes >= 150L * 1024L * 1024L
                    val siteDataText = when {
                        siteBytes == null -> "Calculating..."
                        isSiteDataHeavy -> "${formatBytes(siteBytes)} • Getting large — safe to clear"
                        else -> "${formatBytes(siteBytes)} • Site data & offline web scripts"
                    }

                    SettingsInfoRow(
                        icon = Icons.Rounded.HideImage,
                        iconTint = ComicColors.Primary,
                        title = "Saved Covers",
                        subtitle = statsText
                    )
                    SettingsDivider()
                    SettingsInfoRow(
                        icon = Icons.Rounded.Shield,
                        iconTint = ComicColors.Emerald,
                        title = "AdBlock Filter",
                        subtitle = "$adBlockDomainCount domains blocked"
                    )
                    SettingsDivider()
                    SettingsInfoRow(
                        icon = Icons.Rounded.CleaningServices,
                        iconTint = ComicColors.Sky,
                        title = "Safe Cache",
                        subtitle = cacheText
                    )
                    SettingsDivider()
                    SettingsInfoRow(
                        icon = Icons.Rounded.Storage,
                        iconTint = if (isSiteDataHeavy) ComicColors.Amber else ComicColors.TextSecondary,
                        title = "Reader Site Data",
                        subtitle = siteDataText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = {
                            if (isClearingCache || isClearingSiteData) return@OutlinedButton
                            isClearingCache = true
                            scope.launch {
                                val freed = onClearSafeCache()
                                safeCacheBytes = onLoadSafeCacheBytes()
                                readerSiteDataBytes = onLoadReaderSiteDataBytes()
                                isClearingCache = false
                                val msg = if (freed > 0L) {
                                    "Cleared ${formatBytes(freed)} of safe cache"
                                } else {
                                    "Safe cache is already clean"
                                }
                                snackbarHostState.showSnackbar(msg)
                            }
                        },
                        enabled = !isClearingCache && !isClearingSiteData,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ComicColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.TextPrimary)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = ComicColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isClearingCache) "Clearing..." else "Clear Safe Cache")
                    }
                    OutlinedButton(
                        onClick = {
                            if (!isClearingCache && !isClearingSiteData) {
                                showClearSiteDataDialog = true
                            }
                        },
                        enabled = !isClearingCache && !isClearingSiteData,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .padding(bottom = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSiteDataHeavy) ComicColors.Amber.copy(alpha = 0.6f) else ComicColors.Border
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isSiteDataHeavy) ComicColors.Amber else ComicColors.TextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (isSiteDataHeavy) ComicColors.Amber else ComicColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isClearingSiteData) "Clearing..." else "Clear Reader Site Data")
                    }
                }
            }

            if (category == SettingsCategory.DOWNLOADS) item {
                val activePreset = CompressionPreset.fromKey(settings.downloadCompressionKey)
                val dlStats = offlineStats
                val dlSummary = dlStats?.let {
                    if (it.chapterCount == 0) {
                        "No saved chapters yet"
                    } else {
                        "${it.chapterCount} chapter${if (it.chapterCount == 1) "" else "s"} • ${formatBytes(it.totalBytes)}"
                    }
                } ?: "Calculating..."

                SettingsSection(title = "Offline Downloads") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Save Quality",
                            style = MaterialTheme.typography.titleSmall,
                            color = ComicColors.TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompressionPreset.entries.forEach { preset ->
                                val selected = preset == activePreset
                                FilterChip(
                                    selected = selected,
                                    onClick = { onDownloadCompressionChange(preset) },
                                    label = {
                                        Text(
                                            text = preset.label,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ComicColors.SurfaceElevated,
                                        labelColor = ComicColors.TextSecondary,
                                        selectedContainerColor = ComicColors.Primary.copy(alpha = 0.2f),
                                        selectedLabelColor = ComicColors.Primary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = ComicColors.Border,
                                        selectedBorderColor = ComicColors.Primary.copy(alpha = 0.6f)
                                    )
                                )
                            }
                        }
                        Text(
                            text = activePreset.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.TextMuted
                        )
                    }
                    SettingsDivider()
                    SettingsInfoRow(
                        icon = Icons.Rounded.DownloadDone,
                        iconTint = ComicColors.Emerald,
                        title = "Saved Chapters",
                        subtitle = dlSummary
                    )
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenDownloadManager)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ComicColors.Sky.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = null,
                                tint = ComicColors.Sky,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Download Manager",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = downloadQueueSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showExportHistorySheet = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ComicColors.Primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = ComicColors.Primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Export History",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = if (exportHistoryEntries.isEmpty()) {
                                    "View exported PDFs & recover passwords"
                                } else {
                                    "${exportHistoryEntries.size} exported PDF${if (exportHistoryEntries.size == 1) "" else "s"} • Tap to view passwords"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (!isClearingDownloads && (dlStats?.chapterCount ?: 0) > 0) {
                                showClearDownloadsDialog = true
                            }
                        },
                        enabled = !isClearingDownloads && (dlStats?.chapterCount ?: 0) > 0,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ComicColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.Danger)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if ((dlStats?.chapterCount ?: 0) > 0) ComicColors.Danger else ComicColors.TextMuted
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isClearingDownloads) "Deleting..." else "Delete All Downloads")
                    }
                }
            }

            if (category == SettingsCategory.NETWORK) item {
                SettingsSection(title = "Local Web Server") {
                    LocalServerSettingsCard(
                        settings = settings,
                        serverStatus = localServerStatus,
                        onStartServer = onStartLocalServer,
                        onStopServer = onStopLocalServer,
                        onPortChange = onLocalServerPortChange,
                        onSyncLibraryChange = onLocalServerSyncLibraryChange,
                        onAllowProgressSyncChange = onLocalServerProgressSyncChange,
                        onAllowOfflineChange = onLocalServerOfflineChange,
                        onAllowDiscoverChange = onLocalServerDiscoverChange,
                        onAllowProxyChange = onLocalServerProxyChange,
                        onSavePassword = onLocalServerPasswordSave,
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )
                }
            }

            if (category == SettingsCategory.STORAGE) item {
                SettingsSection(title = "Backup & Restore") {
                    Text(
                        text = "Move your library, covers, and settings to another device. You can optionally include the private library behind a password.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showExportDialog = true },
                            enabled = !isExporting && !isImporting,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.Primary)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = ComicColors.Primary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isExporting) "Saving..." else "Export Data")
                        }
                        OutlinedButton(
                            onClick = {
                                importDocumentLauncher.launch(
                                    arrayOf("application/octet-stream", "application/zip", "*/*")
                                )
                            },
                            enabled = !isExporting && !isImporting,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ComicColors.Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.TextPrimary)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileDownload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = ComicColors.TextSecondary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isImporting) "Loading..." else "Import Data")
                        }
                    }
                }
            }

            if (category == SettingsCategory.ABOUT) item {
                val isChecking = appUpdateState is com.comicjunction.app.appupdate.AppUpdateState.Checking
                val checkSubtitle = when (val st = appUpdateState) {
                    is com.comicjunction.app.appupdate.AppUpdateState.Checking -> "Checking GitHub for a newer release…"
                    is com.comicjunction.app.appupdate.AppUpdateState.Error -> st.message
                    else -> if (availableAppUpdate != null) {
                        "Update v${availableAppUpdate.versionName} available • Tap to check again"
                    } else {
                        "Current version: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"
                    }
                }
                SettingsSection(title = "Updates") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isChecking, onClick = onCheckForAppUpdates)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    (if (availableAppUpdate != null) ComicColors.Emerald else ComicColors.Sky)
                                        .copy(alpha = 0.14f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Update,
                                contentDescription = null,
                                tint = if (availableAppUpdate != null) ComicColors.Emerald else ComicColors.Sky,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isChecking) "Checking…" else "Check for Updates",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = checkSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Check for Updates",
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.SystemUpdate,
                        iconTint = ComicColors.Primary,
                        title = "Auto-check on launch",
                        subtitle = "Quietly check once every 24 hours for new releases",
                        checked = settings.autoCheckAppUpdates,
                        onCheckedChange = onAutoCheckAppUpdatesChange
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.AutoAwesome,
                        iconTint = ComicColors.Amber,
                        title = "Include beta updates",
                        subtitle = "Receive pre-release / beta builds when checking",
                        checked = settings.includeBetaAppUpdates,
                        onCheckedChange = onIncludeBetaAppUpdatesChange
                    )
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onShowWhatsNew)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ComicColors.Emerald.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = ComicColors.Emerald,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "What's New",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = "View highlights for v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open What's New",
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = ComicColors.Surface,
                    border = BorderStroke(1.dp, ComicColors.Border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onShowTutorial,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ComicColors.Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.TextPrimary)
                        ) {
                            Text("View App Guide")
                        }
                        Text(
                            text = "ComicJunction v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleSmall,
                            color = ComicColors.TextPrimary
                        )
                        Text(
                            text = "GPL-3.0 • github.com/zerovyken/ComicJunction",
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.TextMuted
                        )
                    }
                }
            }

            if (category == null) item {
                Text(
                    text = "ComicJunction v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 12.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
        }
    }

    if (showClearSiteDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearSiteDataDialog = false },
            containerColor = ComicColors.SurfaceElevated,
            title = {
                Text(
                    text = "Clear Reader Site Data?",
                    color = ComicColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = "This frees up space stored by websites (cookies, cached scripts, and offline site data) and resets site logins or Cloudflare checks once.\n\nYour library, chapters, saved covers, Private Hub, and settings will stay safe.",
                    color = ComicColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearSiteDataDialog = false
                        isClearingSiteData = true
                        scope.launch {
                            val freed = onClearReaderSiteData()
                            safeCacheBytes = onLoadSafeCacheBytes()
                            readerSiteDataBytes = onLoadReaderSiteDataBytes()
                            isClearingSiteData = false
                            val msg = if (freed > 0L) {
                                "Cleared ${formatBytes(freed)} of reader site data"
                            } else {
                                "Reader site data is already clean"
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                ) {
                    Text("Clear", color = ComicColors.Amber)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSiteDataDialog = false }) {
                    Text("Cancel", color = ComicColors.TextSecondary)
                }
            }
        )
    }

    if (showClearDownloadsDialog) {
        AlertDialog(
            onDismissRequest = { showClearDownloadsDialog = false },
            containerColor = ComicColors.SurfaceElevated,
            title = {
                Text(
                    text = "Delete All Downloads?",
                    color = ComicColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = "This deletes all saved offline chapters from your main library. Your reading progress and saved covers stay safe.",
                    color = ComicColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDownloadsDialog = false
                        isClearingDownloads = true
                        scope.launch {
                            val freed = onClearAllDownloads()
                            offlineStats = onLoadOfflineStats()
                            isClearingDownloads = false
                            snackbarHostState.showSnackbar("Deleted ${formatBytes(freed)} of downloads")
                        }
                    }
                ) {
                    Text("Delete", color = ComicColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDownloadsDialog = false }) {
                    Text("Cancel", color = ComicColors.TextSecondary)
                }
            }
        )
    }

    if (showExportHistorySheet) {
        ExportHistorySheet(
            entries = exportHistoryEntries,
            onCopyPassword = { pwd ->
                scope.launch {
                    snackbarHostState.showSnackbar("Copied password: $pwd")
                }
            },
            onDeleteEntry = onDeleteExportHistory,
            onClearAll = onClearExportHistory,
            onDismiss = { showExportHistorySheet = false }
        )
    }

    if (showExportDialog) {
        ExportBackupDialog(
            onDismiss = { showExportDialog = false },
            onConfirm = { includePrivate, password ->
                showExportDialog = false
                onStartExport(includePrivate, password)
            }
        )
    }

    val importManifest = pendingImportManifest
    val importUri = pendingImportUri
    if (importManifest != null && importUri != null) {
        ImportBackupDialog(
            manifest = importManifest,
            isImporting = isImporting,
            errorMessage = importError,
            onDismiss = {
                if (!isImporting) {
                    pendingImportUri = null
                    pendingImportManifest = null
                    importError = null
                }
            },
            onClearError = { importError = null },
            onConfirm = { replaceExisting, includePrivate, password ->
                if (isImporting) return@ImportBackupDialog
                isImporting = true
                importError = null
                scope.launch {
                    val res = onImportBackup(importUri, replaceExisting, includePrivate, password)
                    isImporting = false
                    res.onSuccess { summary ->
                        pendingImportUri = null
                        pendingImportManifest = null
                        importError = null
                        storageStats = onLoadStorageStats()
                        val msg = if (summary.includedPrivate) {
                            "Imported ${summary.mainCount} main & ${summary.privateCount} private series"
                        } else {
                            "Imported ${summary.mainCount} main library series"
                        }
                        snackbarHostState.showSnackbar(msg)
                    }.onFailure { err ->
                        importError = if (err is WrongPasswordException) {
                            "Wrong password. Try again or uncheck private library."
                        } else {
                            err.message ?: "Import failed"
                        }
                    }
                }
            }
        )
    }

    val previewKind = activeNightPreview
    if (previewKind != null) {
        val label = if (previewKind == "warmth") {
            "Warm tint: ${(settings.nightWarmthLevel * 100f).roundToInt()}%"
        } else {
            "Dimmer: ${(settings.nightDimLevel * 100f).roundToInt()}%"
        }
        NightModeLivePreviewOverlay(
            dimLevel = settings.nightDimLevel,
            warmthLevel = settings.nightWarmthLevel,
            label = label
        )
    }
    }
}

