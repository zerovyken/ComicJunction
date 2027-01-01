package com.comicjunction.app.ui.viewmodel

import android.app.Application
import com.comicjunction.app.BuildConfig
import com.comicjunction.app.appupdate.AppUpdateClient
import com.comicjunction.app.appupdate.AppUpdateConstants
import com.comicjunction.app.appupdate.AppUpdateDownloader
import com.comicjunction.app.appupdate.AppUpdateInfo
import com.comicjunction.app.appupdate.AppUpdateInstaller
import com.comicjunction.app.appupdate.AppUpdateRules
import com.comicjunction.app.appupdate.AppUpdateState
import com.comicjunction.app.appupdate.UpdateDecision
import com.comicjunction.app.data.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class AppUpdateController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val settingsStore: AppSettings,
    private val isPrivateHubActive: () -> Boolean
) {
    private val client = AppUpdateClient()

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private var downloadJob: Job? = null
    private var launchCheckTriggered = false
    private var pendingApkFile: File? = null
    private var pendingApkInfo: AppUpdateInfo? = null

    fun onAppLaunched() {
        if (launchCheckTriggered) return
        launchCheckTriggered = true

        val current = settingsStore.state.value
        val lastSeen = current.lastSeenAppVersionCode
        if (!current.hasSeenTutorial) {
            if (lastSeen != BuildConfig.VERSION_CODE) {
                settingsStore.setLastSeenAppVersionCode(BuildConfig.VERSION_CODE)
            }
            return
        }
        if (lastSeen == 0) {
            settingsStore.setLastSeenAppVersionCode(BuildConfig.VERSION_CODE)
        } else if (lastSeen < BuildConfig.VERSION_CODE) {
            settingsStore.setLastSeenAppVersionCode(BuildConfig.VERSION_CODE)
            if (!isPrivateHubActive()) {
                _state.value = AppUpdateState.WhatsNewPostUpdate(
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE,
                    notes = AppUpdateConstants.CURRENT_RELEASE_NOTES
                )
            }
            return
        }

        if (!current.autoCheckAppUpdates) return
        if (!AppUpdateRules.isCooldownElapsed(current.lastAppUpdateCheckMs, System.currentTimeMillis())) return

        checkForUpdates(manual = false)
    }

    fun showCurrentWhatsNew() {
        _state.value = AppUpdateState.WhatsNewPostUpdate(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            notes = AppUpdateConstants.CURRENT_RELEASE_NOTES
        )
    }

    fun checkForUpdates(manual: Boolean) {
        if (_state.value is AppUpdateState.Checking ||
            _state.value is AppUpdateState.Downloading ||
            _state.value is AppUpdateState.Verifying
        ) {
            return
        }
        scope.launch {
            _state.value = AppUpdateState.Checking
            val result = client.fetchLatestManifest()
            settingsStore.setLastAppUpdateCheckMs(System.currentTimeMillis())

            result.onSuccess { remote ->
                val cfg = settingsStore.state.value
                val evaluation = AppUpdateRules.evaluate(
                    remote = remote,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    includeBeta = cfg.includeBetaAppUpdates,
                    skippedVersionCode = cfg.skippedAppVersionCode,
                    skippedVersionName = cfg.skippedAppVersionName,
                    manual = manual
                )
                when (evaluation.decision) {
                    UpdateDecision.SHOW_UPDATE -> {
                        _availableUpdate.value = remote
                        if (manual || !isPrivateHubActive() || evaluation.isMandatory) {
                            _state.value = AppUpdateState.Available(
                                info = remote,
                                isMandatory = evaluation.isMandatory,
                                fromManualCheck = manual
                            )
                        } else {
                            _state.value = AppUpdateState.Idle
                        }
                    }
                    UpdateDecision.SKIPPED_PRERELEASE -> {
                        _availableUpdate.value = null
                        _state.value = if (manual) {
                            AppUpdateState.UpToDate(BuildConfig.VERSION_NAME, isManual = true)
                        } else {
                            AppUpdateState.Idle
                        }
                    }
                    UpdateDecision.SKIPPED_BY_USER -> {
                        _availableUpdate.value = remote
                        _state.value = AppUpdateState.Idle
                    }
                    UpdateDecision.UP_TO_DATE -> {
                        _availableUpdate.value = null
                        _state.value = if (manual) {
                            AppUpdateState.UpToDate(BuildConfig.VERSION_NAME, isManual = true)
                        } else {
                            AppUpdateState.Idle
                        }
                    }
                }
            }.onFailure { err ->
                _state.value = if (manual) {
                    AppUpdateState.Error(
                        message = err.message ?: "Could not check for updates. Check your connection.",
                        info = null,
                        canRetryDownload = false,
                        isManual = true
                    )
                } else {
                    AppUpdateState.Idle
                }
            }
        }
    }

    fun startDownload(info: AppUpdateInfo) {
        downloadJob?.cancel()
        pendingApkFile = null
        pendingApkInfo = info
        _state.value = AppUpdateState.Downloading(info, bytesRead = 0L, totalBytes = info.sizeBytes)

        downloadJob = scope.launch {
            try {
                val result = AppUpdateDownloader.downloadAndVerify(
                    context = app,
                    info = info,
                    onProgress = { read, total ->
                        if (_state.value is AppUpdateState.Downloading) {
                            _state.value = AppUpdateState.Downloading(info, read, total)
                        }
                    },
                    onVerifying = {
                        _state.value = AppUpdateState.Verifying(info)
                    }
                )
                result.onSuccess { apkFile ->
                    pendingApkFile = apkFile
                    pendingApkInfo = info
                    if (AppUpdateInstaller.canRequestPackageInstalls(app)) {
                        _state.value = AppUpdateState.ReadyToInstall(apkFile, info)
                        triggerInstall()
                    } else {
                        _state.value = AppUpdateState.NeedsInstallPermission(apkFile, info)
                    }
                }.onFailure { err ->
                    _state.value = AppUpdateState.Error(
                        message = err.message ?: "Failed to download update.",
                        info = info,
                        canRetryDownload = true,
                        isManual = true
                    )
                }
            } catch (_: CancellationException) {
                _state.value = AppUpdateState.Available(
                    info = info,
                    isMandatory = info.isMandatory,
                    fromManualCheck = true
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun skipVersion(info: AppUpdateInfo) {
        settingsStore.setSkippedAppVersion(info.versionCode, info.versionName)
        _state.value = AppUpdateState.Idle
    }

    fun dismiss() {
        val current = _state.value
        if (current is AppUpdateState.Available && current.isMandatory) return
        _state.value = AppUpdateState.Idle
    }

    fun onInstallPermissionReturned() {
        val file = pendingApkFile ?: return
        val info = pendingApkInfo ?: return
        if (!file.exists()) {
            _state.value = AppUpdateState.Error(
                message = "Cached update file was removed. Please download again.",
                info = info,
                canRetryDownload = true
            )
            return
        }
        if (AppUpdateInstaller.canRequestPackageInstalls(app)) {
            _state.value = AppUpdateState.ReadyToInstall(file, info)
            triggerInstall()
        } else {
            _state.value = AppUpdateState.NeedsInstallPermission(file, info)
        }
    }

    fun triggerInstall() {
        val file = pendingApkFile ?: return
        val info = pendingApkInfo ?: return
        if (!AppUpdateInstaller.canRequestPackageInstalls(app)) {
            _state.value = AppUpdateState.NeedsInstallPermission(file, info)
            return
        }
        val res = AppUpdateInstaller.launchInstaller(app, file)
        res.onFailure { err ->
            _state.value = AppUpdateState.Error(
                message = err.message ?: "Could not open Android installer.",
                info = info,
                canRetryDownload = false
            )
        }
    }

    fun consumeUpToDateNotice() {
        if (_state.value is AppUpdateState.UpToDate) {
            _state.value = AppUpdateState.Idle
        }
    }
}
