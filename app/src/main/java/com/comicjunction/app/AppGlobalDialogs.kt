package com.comicjunction.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.ui.AppScreen
import com.comicjunction.app.ui.MainViewModel
import com.comicjunction.app.ui.components.AddManhwaDialog
import com.comicjunction.app.ui.components.EditManhwaDialog
import com.comicjunction.app.ui.components.NativeWebSearchState
import com.comicjunction.app.ui.components.WebSearchResultsSheet
import com.comicjunction.app.ui.screens.SequenceSetupDialog
import com.comicjunction.app.vault.PrivateManhwaItem
import com.comicjunction.app.vault.VaultSnapshot

@Composable
internal fun AppGlobalDialogs(
    viewModel: MainViewModel,
    currentScreen: AppScreen,
    showAddDialog: Boolean,
    onDismissAddDialog: () -> Unit,
    editingManhwa: ManhwaEntity?,
    onDismissEditingManhwa: () -> Unit,
    vaultSnapshot: VaultSnapshot?,
    showSequenceChangeDialog: Boolean,
    onDismissSequenceChangeDialog: () -> Unit,
    showPrivateAddDialog: Boolean,
    onDismissPrivateAddDialog: () -> Unit,
    editingPrivateItem: PrivateManhwaItem?,
    onDismissEditingPrivateItem: () -> Unit,
    nativeWebSearch: NativeWebSearchState?,
    appUpdateState: com.comicjunction.app.appupdate.AppUpdateState = com.comicjunction.app.appupdate.AppUpdateState.Idle,
    onRequestInstallPermission: () -> Unit = {},
    onOpenReleasePage: (String) -> Unit = {}
) {
    // Local state for Find Cover Online sheet (public & encrypted private)
    var findCoverTarget by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<Triple<Long, String, Boolean>?>(null)
    }

    // Public dialogs
    if (showAddDialog) {
        AddManhwaDialog(
            onDismiss = onDismissAddDialog,
            onAdd = { title, url, chapter ->
                viewModel.addManhwa(title, url, chapter)
                onDismissAddDialog()
            },
            onSearchWeb = { title, chapter, useDdg ->
                onDismissAddDialog()
                viewModel.startDraftWebSearch(
                    title = title,
                    startingChapter = chapter,
                    useDuckDuckGo = useDdg,
                    isPrivate = false
                )
            }
        )
    }

    if (editingManhwa != null) {
        EditManhwaDialog(
            manhwa = editingManhwa,
            onDismiss = onDismissEditingManhwa,
            onSave = { title, url, chapter, status ->
                viewModel.updateManhwa(editingManhwa, title, url, chapter, status)
                onDismissEditingManhwa()
            },
            onDelete = {
                viewModel.deleteManhwa(editingManhwa)
                onDismissEditingManhwa()
            },
            onSearchWeb = { title, chapter, status, useDdg ->
                onDismissEditingManhwa()
                viewModel.startEditTargetUrlSearch(
                    manhwaId = editingManhwa.id,
                    title = title,
                    currentChapter = chapter,
                    status = status,
                    useDuckDuckGo = useDdg,
                    isPrivate = false
                )
            },
            onFindCover = { title ->
                val targetId = editingManhwa.id
                onDismissEditingManhwa()
                findCoverTarget = Triple(targetId, title, false)
            }
        )
    }

    // Private Hub dialogs
    if (vaultSnapshot != null && (currentScreen == AppScreen.PRIVATE_HUB || currentScreen == AppScreen.PRIVATE_SETTINGS)) {
        if (vaultSnapshot.config.needsCustomSetup) {
            SequenceSetupDialog(
                initialTimeLimitSeconds = vaultSnapshot.config.timeLimitSeconds,
                isRequiredFirstSetup = true,
                onSave = { steps, limit ->
                    viewModel.saveCustomVaultSequence(steps, limit)
                },
                onCancel = {
                    viewModel.lockVault(force = true)
                }
            )
        } else if (showSequenceChangeDialog) {
            SequenceSetupDialog(
                initialTimeLimitSeconds = vaultSnapshot.config.timeLimitSeconds,
                isRequiredFirstSetup = false,
                onSave = { steps, limit ->
                    viewModel.saveCustomVaultSequence(steps, limit)
                    onDismissSequenceChangeDialog()
                },
                onCancel = onDismissSequenceChangeDialog
            )
        }

        if (showPrivateAddDialog) {
            AddManhwaDialog(
                onDismiss = onDismissPrivateAddDialog,
                onAdd = { title, url, chapter ->
                    viewModel.addPrivateManhwa(title, url, chapter)
                    onDismissPrivateAddDialog()
                },
                onSearchWeb = { title, chapter, useDdg ->
                    onDismissPrivateAddDialog()
                    viewModel.startDraftWebSearch(
                        title = title,
                        startingChapter = chapter,
                        useDuckDuckGo = useDdg,
                        isPrivate = true
                    )
                }
            )
        }

        if (editingPrivateItem != null) {
            EditManhwaDialog(
                manhwa = editingPrivateItem.toUiEntity(),
                onDismiss = onDismissEditingPrivateItem,
                onSave = { title, url, chapter, status ->
                    viewModel.updatePrivateManhwa(editingPrivateItem, title, url, chapter, status)
                    onDismissEditingPrivateItem()
                },
                onDelete = {
                    viewModel.deletePrivateManhwa(editingPrivateItem)
                    onDismissEditingPrivateItem()
                },
                onSearchWeb = { title, chapter, status, useDdg ->
                    onDismissEditingPrivateItem()
                    viewModel.startEditTargetUrlSearch(
                        manhwaId = editingPrivateItem.id,
                        title = title,
                        currentChapter = chapter,
                        status = status,
                        useDuckDuckGo = useDdg,
                        isPrivate = true
                    )
                },
                onFindCover = { title ->
                    val targetId = editingPrivateItem.id
                    onDismissEditingPrivateItem()
                    findCoverTarget = Triple(targetId, title, true)
                }
            )
        }
    }

    // Native Lite DDG Search & On-Tap Chapter Picker sheet
    if (nativeWebSearch != null) {
        WebSearchResultsSheet(
            state = nativeWebSearch,
            onDismiss = viewModel::dismissNativeWebSearch,
            onRetry = viewModel::retryNativeWebSearch,
            onOpenGoogleWebView = { viewModel.openGoogleWebViewFallback() },
            onTapResult = viewModel::onTapNativeSearchResult,
            onSaveUrlAsIs = { url, ch ->
                viewModel.commitNativeSearchLink(url, ch)
            },
            onOpenUrlInWebView = { url ->
                viewModel.openUrlInDraftWebView(url)
            },
            onBackFromChapters = viewModel::backFromChapterPicker,
            onSelectChapter = viewModel::onSelectNativeChapter
        )
    }

    // Find Cover Online sheet (public & encrypted private)
    val coverTarget = findCoverTarget
    if (coverTarget != null) {
        val (targetId, targetTitle, targetIsPrivate) = coverTarget
        if (!targetIsPrivate || vaultSnapshot != null) {
            com.comicjunction.app.ui.components.FindCoverSheet(
                seriesTitle = targetTitle,
                isPrivate = targetIsPrivate,
                onSearch = { query -> viewModel.searchCoversOnline(query, targetIsPrivate) },
                onSelectCover = { item -> viewModel.saveCoverFromCatalog(targetId, targetIsPrivate, item) },
                onDismiss = { findCoverTarget = null }
            )
        } else {
            findCoverTarget = null
        }
    }

    val isPrivateScreen = currentScreen == AppScreen.PRIVATE_HUB ||
        currentScreen == AppScreen.PRIVATE_SETTINGS ||
        currentScreen == AppScreen.PRIVATE_DISCOVER ||
        currentScreen == AppScreen.PRIVATE_BLOCKED_ITEMS
    val isMandatoryAvailable = appUpdateState is com.comicjunction.app.appupdate.AppUpdateState.Available &&
        appUpdateState.isMandatory
    if (!isPrivateScreen || isMandatoryAvailable) {
        com.comicjunction.app.ui.components.AppUpdateDialog(
            state = appUpdateState,
            onStartDownload = viewModel::startAppUpdateDownload,
            onCancelDownload = viewModel::cancelAppUpdateDownload,
            onDismiss = viewModel::dismissAppUpdateDialog,
            onSkipVersion = viewModel::skipAppUpdateVersion,
            onOpenPermissionSettings = onRequestInstallPermission,
            onInstallNow = viewModel::triggerAppUpdateInstall,
            onOpenReleasePage = onOpenReleasePage
        )
    }
}
