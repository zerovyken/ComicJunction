package com.comicjunction.app.ui

import android.app.Application
import android.net.Uri
import android.webkit.WebView
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.adblock.AdBlockRuleType
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.adblock.UserAdBlockRule
import com.comicjunction.app.backup.BackupManifest
import com.comicjunction.app.backup.ExportResultSummary
import com.comicjunction.app.backup.ImportResultSummary
import com.comicjunction.app.catalog.CatalogCategory
import com.comicjunction.app.catalog.CatalogGenreTag
import com.comicjunction.app.catalog.CatalogItem
import com.comicjunction.app.catalog.CatalogRatingFilter
import com.comicjunction.app.catalog.CatalogRepository
import com.comicjunction.app.catalog.CatalogSource
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.data.SettingsState
import com.comicjunction.app.download.ChapterExporter
import com.comicjunction.app.download.CompressionPreset
import com.comicjunction.app.download.DownloadQueueStatus
import com.comicjunction.app.download.ExportHistoryEntry
import com.comicjunction.app.download.ExportResultSummary as ChapterExportResultSummary
import com.comicjunction.app.download.ExtractedChapterPayload
import com.comicjunction.app.download.OfflineChapterInfo
import com.comicjunction.app.download.PublicOfflineStats
import com.comicjunction.app.mangadex.MangaDexReaderClient
import com.comicjunction.app.search.HiddenSeriesChapterExtractor
import com.comicjunction.app.search.WebSearchClient
import com.comicjunction.app.search.LiteSearchOutcome
import com.comicjunction.app.search.SearchResultKind
import com.comicjunction.app.search.SeriesChapterLink
import com.comicjunction.app.search.SeriesChaptersOutcome
import com.comicjunction.app.search.WebSearchResult
import com.comicjunction.app.service.TrackerForegroundService
import com.comicjunction.app.service.TrackerState
import com.comicjunction.app.storage.CoverStorageStats
import com.comicjunction.app.ui.components.NativeWebSearchState
import com.comicjunction.app.updates.ChapterUpdateChecker
import com.comicjunction.app.updates.SeriesUpdateRecord
import com.comicjunction.app.updates.UpdateCheckState
import com.comicjunction.app.vault.PrivateManhwaItem
import com.comicjunction.app.vault.TriggerAction
import com.comicjunction.app.vault.VaultConfig
import com.comicjunction.app.vault.VaultSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class LibraryFilter(val label: String, val statusValue: String?) {
    ALL("All", null),
    READING("Reading", ManhwaStatus.READING),
    COMPLETED("Completed", ManhwaStatus.COMPLETED),
    ON_HOLD("On Hold", ManhwaStatus.ON_HOLD),
    OFFLINE("Offline", null),
    UPDATES("Updates", null)
}

enum class AppScreen {
    LIBRARY,
    DISCOVER,
    READER,
    OFFLINE_READER,
    SETTINGS,
    BLOCKED_ITEMS,
    PRIVATE_HUB,
    PRIVATE_DISCOVER,
    PRIVATE_SETTINGS,
    PRIVATE_BLOCKED_ITEMS
}

@Immutable
data class OfflineReaderSession(
    val manhwaId: Long,
    val isPrivate: Boolean,
    val title: String,
    val chapter: Int,
    val availableChapters: List<OfflineChapterInfo> = emptyList()
)

@Immutable
data class CatalogUiState(
    val items: List<CatalogItem> = emptyList(),
    val genres: List<CatalogGenreTag> = emptyList(),
    val selectedSource: CatalogSource = CatalogSource.MANGADEX,
    val selectedCategory: CatalogCategory = CatalogCategory.POPULAR,
    val selectedRating: CatalogRatingFilter = CatalogRatingFilter.ALL,
    val selectedGenreId: String? = null,
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val isFromCache: Boolean = false,
    val errorMessage: String? = null
)

@Immutable
data class ReaderSessionMeta(
    val id: Long,
    val title: String,
    val currentChapter: Int,
    val isPrivate: Boolean = false,
    val isPickSourceMode: Boolean = false
)

@Immutable
data class DraftSearchSession(
    val title: String,
    val startingChapter: Int,
    val searchUrl: String,
    val isPrivate: Boolean,
    val suggestedCoverUrl: String? = null,
    val existingManhwaId: Long? = null,
    val existingStatus: String? = null
)

private data class RecordedTrigger(
    val action: TriggerAction,
    val timestampMs: Long
)

@Immutable
data class PendingExportRequest(
    val includePrivate: Boolean,
    val password: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ComicJunctionApp
    private val repository = app.repository
    private val vaultRepo = app.vaultRepository
    private val catalogRepo = app.catalogRepository
    private val navLearning = app.navLearningStore
    val settingsStore = app.settings
    val adBlocker = app.adBlocker
    val userAdBlockRulesStore = app.userAdBlockRules
    val offlineStore = app.offlineStore
    val exportHistoryStore = app.exportHistoryStore
    val chapterUpdateStore = app.chapterUpdateStore
    val scrollPositionStore = app.scrollPositionStore
    val cListStore = app.cListStore
    val downloadManager = app.downloadManager

    val settings: StateFlow<SettingsState> = settingsStore.state
    val publicUserAdBlockRules: StateFlow<List<UserAdBlockRule>> = userAdBlockRulesStore.rules
    val downloadStatus: StateFlow<DownloadQueueStatus> = downloadManager.status
    val publicDownloadTasks = downloadManager.publicTasks
    val privateDownloadTasks = downloadManager.privateTasks
    val publicOfflineCounts: StateFlow<Map<Long, Int>> = offlineStore.publicChapterCounts
    val privateOfflineCounts: StateFlow<Map<Long, Int>> = offlineStore.privateChapterCounts
    val exportHistoryEntries: StateFlow<List<ExportHistoryEntry>> = exportHistoryStore.entries
    val updateRecords: StateFlow<Map<Long, SeriesUpdateRecord>> = chapterUpdateStore.records
    val cLists: StateFlow<List<com.comicjunction.app.data.CList>> = cListStore.lists

    private val _activeCListId = MutableStateFlow<String?>(null)
    val activeCListId: StateFlow<String?> = _activeCListId.asStateFlow()

    private val _updateCheckState = MutableStateFlow(UpdateCheckState())
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()
    private var updateCheckJob: Job? = null

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(LibraryFilter.ALL)
    val selectedFilter: StateFlow<LibraryFilter> = _selectedFilter.asStateFlow()

    private val _isSearchVisible = MutableStateFlow(false)
    val isSearchVisible: StateFlow<Boolean> = _isSearchVisible.asStateFlow()

    private val _openManhwaId = MutableStateFlow<Long?>(null)
    private val _openIsPrivate = MutableStateFlow(false)
    private val _openInitialUrl = MutableStateFlow<String?>(null)
    val openInitialUrl: StateFlow<String?> = _openInitialUrl.asStateFlow()

    private val _offlineSession = MutableStateFlow<OfflineReaderSession?>(null)
    val offlineSession: StateFlow<OfflineReaderSession?> = _offlineSession.asStateFlow()

    private val _draftSearch = MutableStateFlow<DraftSearchSession?>(null)

    private val _isSettingsOpen = MutableStateFlow(false)
    private val _isBlockedItemsOpen = MutableStateFlow(false)
    private val _isDiscoverOpen = MutableStateFlow(false)
    private val _isPrivateSettingsOpen = MutableStateFlow(false)
    private val _isPrivateBlockedItemsOpen = MutableStateFlow(false)
    private val _isPrivateDiscoverOpen = MutableStateFlow(false)

    // Private export unlock verification state (strictly in RAM)
    private val _pendingPrivateExportPassword = MutableStateFlow<String?>(null)
    val isAwaitingPrivateExportUnlock: StateFlow<Boolean> = _pendingPrivateExportPassword
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _readyExportRequest = MutableStateFlow<PendingExportRequest?>(null)
    val readyExportRequest: StateFlow<PendingExportRequest?> = _readyExportRequest.asStateFlow()

    private val _isExportingBackup = MutableStateFlow(false)
    val isExportingBackup: StateFlow<Boolean> = _isExportingBackup.asStateFlow()

    // Hidden Private Vault in-memory state — wiped completely when locked
    private val _isVaultUnlocked = MutableStateFlow(false)
    private val _vaultSnapshot = MutableStateFlow<VaultSnapshot?>(null)
    val vaultSnapshot: StateFlow<VaultSnapshot?> = _vaultSnapshot.asStateFlow()

    private val adBlockNav = com.comicjunction.app.ui.viewmodel.AdBlockNavController(
        userAdBlockRulesStore = userAdBlockRulesStore,
        navLearning = navLearning,
        isVaultUnlocked = _isVaultUnlocked,
        vaultSnapshot = _vaultSnapshot,
        isBlockedItemsOpen = _isBlockedItemsOpen,
        isPrivateBlockedItemsOpen = _isPrivateBlockedItemsOpen,
        updateVaultConfig = { transform -> updateVaultConfig(transform) }
    )

    private val catalogController = com.comicjunction.app.ui.viewmodel.CatalogDiscoverController(
        scope = viewModelScope,
        repository = repository,
        vaultRepo = vaultRepo,
        catalogRepo = catalogRepo,
        isSettingsOpen = _isSettingsOpen,
        isDiscoverOpen = _isDiscoverOpen,
        isPrivateSettingsOpen = _isPrivateSettingsOpen,
        isPrivateDiscoverOpen = _isPrivateDiscoverOpen,
        isVaultUnlocked = _isVaultUnlocked,
        vaultSnapshot = _vaultSnapshot,
        onOpenSeries = { id, isPrivate, initialUrl ->
            _openIsPrivate.value = isPrivate
            _openInitialUrl.value = initialUrl
            _openManhwaId.value = id
        }
    )

    private val searchController = com.comicjunction.app.ui.viewmodel.NativeSearchController(
        app = app,
        scope = viewModelScope,
        adBlocker = adBlocker,
        isSettingsOpen = _isSettingsOpen,
        isPrivateSettingsOpen = _isPrivateSettingsOpen,
        openInitialUrl = _openInitialUrl,
        draftSearch = _draftSearch,
        onCommitDraftLink = { pickedUrl -> commitDraftLink(pickedUrl) }
    )

    private val storageCache = com.comicjunction.app.ui.viewmodel.StorageCacheController(
        app = app,
        catalogRepo = catalogRepo
    )

    private val offlineController = com.comicjunction.app.ui.viewmodel.OfflineDownloadController(
        application = application,
        scope = viewModelScope,
        settings = settings,
        downloadManager = downloadManager,
        offlineStore = offlineStore,
        exportHistoryStore = exportHistoryStore,
        offlineSession = _offlineSession,
        getLearnedNextSelector = { isPrivate, rootDomain ->
            adBlockNav.getLearnedSelector(isPrivate, rootDomain, isNext = true)
        },
        onChapterOpened = { manhwaId, isPrivate, chapter, sourceUrl ->
            setChapterFromAutoSession(
                manhwaId = manhwaId,
                isPrivate = isPrivate,
                targetChapter = chapter,
                sourceUrl = sourceUrl,
                forwardOnly = true
            )
        }
    )

    private val appUpdateController = com.comicjunction.app.ui.viewmodel.AppUpdateController(
        app = app,
        scope = viewModelScope,
        settingsStore = settingsStore,
        isPrivateHubActive = { _isVaultUnlocked.value }
    )

    val nativeWebSearch: StateFlow<NativeWebSearchState?> = searchController.nativeWebSearch
    val searchFallbackNotice: StateFlow<String?> = searchController.searchFallbackNotice
    val catalogState: StateFlow<CatalogUiState> = catalogController.catalogState
    val privateCatalogState: StateFlow<CatalogUiState> = catalogController.privateCatalogState
    val appUpdateState: StateFlow<com.comicjunction.app.appupdate.AppUpdateState> = appUpdateController.state
    val availableAppUpdate: StateFlow<com.comicjunction.app.appupdate.AppUpdateInfo?> = appUpdateController.availableUpdate

    fun onAppLaunchedForUpdates() = appUpdateController.onAppLaunched()
    fun checkForAppUpdates(manual: Boolean) = appUpdateController.checkForUpdates(manual)
    fun showCurrentWhatsNew() = appUpdateController.showCurrentWhatsNew()
    fun startAppUpdateDownload(info: com.comicjunction.app.appupdate.AppUpdateInfo) = appUpdateController.startDownload(info)
    fun cancelAppUpdateDownload() = appUpdateController.cancelDownload()
    fun skipAppUpdateVersion(info: com.comicjunction.app.appupdate.AppUpdateInfo) = appUpdateController.skipVersion(info)
    fun dismissAppUpdateDialog() = appUpdateController.dismiss()
    fun onInstallPermissionReturned() = appUpdateController.onInstallPermissionReturned()
    fun triggerAppUpdateInstall() = appUpdateController.triggerInstall()
    fun consumeAppUpToDateNotice() = appUpdateController.consumeUpToDateNotice()

    // Silent trigger buffer for hidden unlock sequence
    private val triggerBuffer = ArrayDeque<RecordedTrigger>()
    @Volatile
    private var cachedTimeLimitMs: Long = TriggerAction.DEFAULT_TIME_LIMIT_SECONDS * 1000L
    @Volatile
    private var cachedSeqLength: Int = TriggerAction.DEFAULT_SEQUENCE.size

    // Auto-tracking session state (Start / Stop between Prev & Next)
    private val _autoTrackSessionKey = MutableStateFlow<Pair<Long, Boolean>?>(null)
    val autoTrackSessionKey: StateFlow<Pair<Long, Boolean>?> = _autoTrackSessionKey.asStateFlow()

    private val _sessionChapterDelta = MutableStateFlow(0)
    val sessionChapterDelta: StateFlow<Int> = _sessionChapterDelta.asStateFlow()

    val activeTrackedId: StateFlow<Long?> = TrackerState.activeManhwaId
    val activeTrackedIsPrivate: StateFlow<Boolean> = TrackerState.activeIsPrivate

    val allManhwa: StateFlow<List<ManhwaEntity>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _librarySortFlow = settings.map { com.comicjunction.app.data.LibrarySort.fromKey(it.librarySortKey) }
        .distinctUntilChanged()

    val filteredManhwa: StateFlow<List<ManhwaEntity>> = combine(
        combine(
            allManhwa,
            _searchQuery,
            _selectedFilter,
            publicOfflineCounts,
            updateRecords
        ) { items, query, filter, offlineCounts, updates ->
            val trimmed = query.trim()
            val filtered = items.filter { item ->
                val matchesStatus = when (filter) {
                    LibraryFilter.OFFLINE -> (offlineCounts[item.id] ?: 0) > 0
                    LibraryFilter.UPDATES -> item.status == ManhwaStatus.READING &&
                        updates[item.id]?.hasNewChapter(item.currentChapter) == true
                    else -> filter.statusValue == null || item.status == filter.statusValue
                }
                val matchesQuery = trimmed.isEmpty() || item.title.contains(trimmed, ignoreCase = true)
                matchesStatus && matchesQuery
            }
            filtered to updates
        },
        cLists,
        _activeCListId,
        _librarySortFlow
    ) { (baseItems, updates), lists, activeListId, sort ->
        val cListFiltered = if (activeListId == null) {
            baseItems
        } else {
            val memberIds = lists.firstOrNull { it.id == activeListId }?.manhwaIds?.toSet()
            if (memberIds == null) baseItems else baseItems.filter { it.id in memberIds }
        }
        when (sort) {
            com.comicjunction.app.data.LibrarySort.LAST_UPDATED ->
                cListFiltered.sortedByDescending { it.lastUpdated }
            com.comicjunction.app.data.LibrarySort.TITLE_AZ ->
                cListFiltered.sortedBy { it.title.lowercase() }
            com.comicjunction.app.data.LibrarySort.CHAPTER_DESC ->
                cListFiltered.sortedWith(compareByDescending<ManhwaEntity> { it.currentChapter }.thenBy { it.title.lowercase() })
            com.comicjunction.app.data.LibrarySort.UPDATES_FIRST ->
                cListFiltered.sortedWith(
                    compareByDescending<ManhwaEntity> {
                        it.status == ManhwaStatus.READING && updates[it.id]?.hasNewChapter(it.currentChapter) == true
                    }.thenByDescending { it.lastUpdated }
                )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeReaderMeta: StateFlow<ReaderSessionMeta?> = combine(
        _openManhwaId,
        _openIsPrivate,
        _draftSearch
    ) { id, isPrivate, draft -> Triple(id, isPrivate, draft) }
        .flatMapLatest { (id, isPrivate, draft) ->
            if (draft != null) {
                flowOf(
                    ReaderSessionMeta(
                        id = DRAFT_READER_ID,
                        title = draft.title,
                        currentChapter = draft.startingChapter,
                        isPrivate = draft.isPrivate,
                        isPickSourceMode = true
                    )
                )
            } else if (id == null) {
                flowOf(null)
            } else if (isPrivate) {
                _vaultSnapshot.map { snap ->
                    snap?.items?.firstOrNull { it.id == id }?.let { item ->
                        ReaderSessionMeta(
                            id = item.id,
                            title = item.title,
                            currentChapter = item.currentChapter,
                            isPrivate = true,
                            isPickSourceMode = false
                        )
                    }
                }.distinctUntilChanged()
            } else {
                repository.observeById(id)
                    .map { entity ->
                        entity?.let {
                            ReaderSessionMeta(
                                id = it.id,
                                title = it.title,
                                currentChapter = it.currentChapter,
                                isPrivate = false,
                                isPickSourceMode = false
                            )
                        }
                    }
                    .distinctUntilChanged()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val currentScreen: StateFlow<AppScreen> = combine(
        combine(_openManhwaId, _draftSearch, _offlineSession) { id, d, o -> Triple(id, d, o) },
        combine(_isSettingsOpen, _isBlockedItemsOpen, _isDiscoverOpen) { s, b, d -> Triple(s, b, d) },
        _isVaultUnlocked,
        combine(_isPrivateSettingsOpen, _isPrivateBlockedItemsOpen, _isPrivateDiscoverOpen) { ps, pb, pd -> Triple(ps, pb, pd) }
    ) { (readerId, draft, offline), (settingsOpen, blockedOpen, discoverOpen), vaultUnlocked, (privateSettingsOpen, privateBlockedOpen, privateDiscoverOpen) ->
        when {
            offline != null -> AppScreen.OFFLINE_READER
            draft != null || readerId != null -> AppScreen.READER
            vaultUnlocked && privateBlockedOpen -> AppScreen.PRIVATE_BLOCKED_ITEMS
            vaultUnlocked && privateSettingsOpen -> AppScreen.PRIVATE_SETTINGS
            vaultUnlocked && privateDiscoverOpen -> AppScreen.PRIVATE_DISCOVER
            vaultUnlocked -> AppScreen.PRIVATE_HUB
            blockedOpen -> AppScreen.BLOCKED_ITEMS
            settingsOpen -> AppScreen.SETTINGS
            discoverOpen -> AppScreen.DISCOVER
            else -> AppScreen.LIBRARY
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppScreen.LIBRARY)

    init {
        viewModelScope.launch {
            runCatching {
                cachedTimeLimitMs = vaultRepo.readUnlockWindowSeconds() * 1000L
                cachedSeqLength = vaultRepo.getMaxSequenceLength()
            }
        }
    }

    // --- Custom user ad-block rules (public in SharedPrefs, private encrypted inside VaultConfig) ---

    fun openBlockedItems() = adBlockNav.openBlockedItems()

    fun closeBlockedItems() = adBlockNav.closeBlockedItems()

    fun openPrivateBlockedItems() = adBlockNav.openPrivateBlockedItems()

    fun closePrivateBlockedItems() = adBlockNav.closePrivateBlockedItems()

    fun getCustomAdBlockRules(isPrivate: Boolean): List<UserAdBlockRule> =
        adBlockNav.getCustomAdBlockRules(isPrivate)

    fun addUserAdBlockRule(
        isPrivate: Boolean,
        domain: String,
        type: AdBlockRuleType,
        value: String
    ): UserAdBlockRule? = adBlockNav.addUserAdBlockRule(isPrivate, domain, type, value)

    fun toggleUserAdBlockRule(isPrivate: Boolean, ruleId: String, enabled: Boolean) =
        adBlockNav.toggleUserAdBlockRule(isPrivate, ruleId, enabled)

    fun removeUserAdBlockRule(isPrivate: Boolean, ruleId: String) =
        adBlockNav.removeUserAdBlockRule(isPrivate, ruleId)

    fun clearUserAdBlockRules(isPrivate: Boolean) =
        adBlockNav.clearUserAdBlockRules(isPrivate)

    // --- Learned Next/Prev selectors & per-series mute prompt ---

    fun getLearnedSelector(isPrivate: Boolean, rootDomain: String?, isNext: Boolean): String? =
        adBlockNav.getLearnedSelector(isPrivate, rootDomain, isNext)

    fun saveLearnedSelector(isPrivate: Boolean, rootDomain: String?, isNext: Boolean, selector: String?) =
        adBlockNav.saveLearnedSelector(isPrivate, rootDomain, isNext, selector)

    fun isNavPromptMuted(manhwaId: Long, isPrivate: Boolean): Boolean =
        adBlockNav.isNavPromptMuted(manhwaId, isPrivate)

    fun setNavPromptMuted(manhwaId: Long, isPrivate: Boolean, muted: Boolean) =
        adBlockNav.setNavPromptMuted(manhwaId, isPrivate, muted)

    fun isSeriesPanelModeEnabled(manhwaId: Long, isPrivate: Boolean): Boolean =
        adBlockNav.isSeriesPanelModeEnabled(manhwaId, isPrivate)

    fun setSeriesPanelModeEnabled(manhwaId: Long, isPrivate: Boolean, enabled: Boolean) =
        adBlockNav.setSeriesPanelModeEnabled(manhwaId, isPrivate, enabled)

    // --- Live Discover Catalog (delegated to CatalogDiscoverController) ---

    fun openDiscover() = catalogController.openDiscover()

    fun closeDiscover() = catalogController.closeDiscover()

    fun selectCatalogSource(source: CatalogSource) = catalogController.selectCatalogSource(source)

    fun selectCatalogCategory(category: CatalogCategory) = catalogController.selectCatalogCategory(category)

    fun selectCatalogGenre(genreTagId: String?) = catalogController.selectCatalogGenre(genreTagId)

    fun setCatalogSearchQuery(query: String) = catalogController.setCatalogSearchQuery(query)

    fun submitCatalogSearch() = catalogController.submitCatalogSearch()

    fun refreshCatalog() = catalogController.refreshCatalog()

    fun loadMoreCatalog() = catalogController.loadMoreCatalog()

    fun addFromCatalog(item: CatalogItem, openImmediately: Boolean = false) =
        catalogController.addFromCatalog(item, openImmediately)

    fun openPrivateDiscover() = catalogController.openPrivateDiscover()

    fun closePrivateDiscover() = catalogController.closePrivateDiscover()

    fun selectPrivateCatalogSource(source: CatalogSource) =
        catalogController.selectPrivateCatalogSource(source)

    fun selectPrivateCatalogCategory(category: CatalogCategory) =
        catalogController.selectPrivateCatalogCategory(category)

    fun selectPrivateCatalogRating(rating: CatalogRatingFilter) =
        catalogController.selectPrivateCatalogRating(rating)

    fun selectPrivateCatalogGenre(genreTagId: String?) =
        catalogController.selectPrivateCatalogGenre(genreTagId)

    fun setPrivateCatalogSearchQuery(query: String) =
        catalogController.setPrivateCatalogSearchQuery(query)

    fun submitPrivateCatalogSearch() = catalogController.submitPrivateCatalogSearch()

    fun refreshPrivateCatalog() = catalogController.refreshPrivateCatalog()

    fun loadMorePrivateCatalog() = catalogController.loadMorePrivateCatalog()

    fun addPrivateFromCatalog(item: CatalogItem, openImmediately: Boolean = false) =
        catalogController.addPrivateFromCatalog(item, openImmediately)

    // --- Visible Search Google / DuckDuckGo -> Save Link flow (delegated to NativeSearchController) ---

    fun consumeSearchFallbackNotice() = searchController.consumeSearchFallbackNotice()

    fun dismissNativeWebSearch() = searchController.dismissNativeWebSearch()

    fun retryNativeWebSearch() = searchController.retryNativeWebSearch()

    fun openGoogleWebViewFallback(reason: String? = null) =
        searchController.openGoogleWebViewFallback(reason)

    fun openUrlInDraftWebView(url: String, reason: String? = null) =
        searchController.openUrlInDraftWebView(url, reason)

    fun backFromChapterPicker() = searchController.backFromChapterPicker()

    fun onTapNativeSearchResult(result: WebSearchResult) =
        searchController.onTapNativeSearchResult(result)

    fun onSelectNativeChapter(chapter: SeriesChapterLink) =
        searchController.onSelectNativeChapter(chapter)

    fun commitNativeSearchLink(pickedUrl: String, resolvedChapter: Int? = null) =
        searchController.commitNativeSearchLink(pickedUrl, resolvedChapter)

    fun startDraftWebSearch(
        title: String,
        startingChapter: Int,
        useDuckDuckGo: Boolean,
        isPrivate: Boolean,
        suggestedCoverUrl: String? = null
    ) = searchController.startDraftWebSearch(
        title = title,
        startingChapter = startingChapter,
        useDuckDuckGo = useDuckDuckGo,
        isPrivate = isPrivate,
        suggestedCoverUrl = suggestedCoverUrl
    )

    fun startEditTargetUrlSearch(
        manhwaId: Long,
        title: String,
        currentChapter: Int,
        status: String,
        useDuckDuckGo: Boolean,
        isPrivate: Boolean
    ) = searchController.startEditTargetUrlSearch(
        manhwaId = manhwaId,
        title = title,
        currentChapter = currentChapter,
        status = status,
        useDuckDuckGo = useDuckDuckGo,
        isPrivate = isPrivate
    )

    fun commitDraftLink(pickedUrl: String) {
        val draft = _draftSearch.value ?: return
        val normalized = UrlUtils.normalizeUrl(pickedUrl)
        if (!UrlUtils.isHttpOrHttps(normalized)) return

        viewModelScope.launch {
            val editId = draft.existingManhwaId
            if (editId != null) {
                if (draft.isPrivate) {
                    val existing = vaultRepo.getItem(editId)
                    if (existing != null) {
                        val statusToKeep = draft.existingStatus ?: existing.status
                        val snap = vaultRepo.updateItem(
                            id = editId,
                            title = draft.title,
                            targetUrl = normalized,
                            chapter = draft.startingChapter,
                            status = statusToKeep
                        )
                        if (_isVaultUnlocked.value) {
                            _vaultSnapshot.value = snap
                        }
                        if (activeTrackedIsPrivate.value && activeTrackedId.value == editId && !snap.config.disableNotifications) {
                            snap.items.firstOrNull { it.id == editId }?.let { updatedItem ->
                                TrackerForegroundService.notifyPrivateInPlace(
                                    context = app,
                                    item = updatedItem,
                                    disguise = snap.config.disguiseNotifications
                                )
                            }
                        }
                    }
                    _draftSearch.value = null
                    if (_isVaultUnlocked.value) {
                        _openIsPrivate.value = true
                        _openInitialUrl.value = normalized
                        _openManhwaId.value = editId
                    }
                } else {
                    val existing = repository.getById(editId)
                    if (existing != null) {
                        val updated = existing.copy(
                            title = draft.title,
                            targetUrl = normalized,
                            currentChapter = draft.startingChapter,
                            status = draft.existingStatus ?: existing.status,
                            lastUpdated = System.currentTimeMillis()
                        )
                        repository.update(updated)
                        if (!activeTrackedIsPrivate.value && activeTrackedId.value == updated.id) {
                            TrackerForegroundService.notifyInPlace(app, updated)
                        }
                    }
                    _draftSearch.value = null
                    _openIsPrivate.value = false
                    _openInitialUrl.value = normalized
                    _openManhwaId.value = editId
                }
                return@launch
            }

            if (draft.isPrivate) {
                val snap = vaultRepo.addItem(draft.title, normalized, draft.startingChapter)
                val created = snap.items.firstOrNull {
                    it.title == draft.title && it.targetUrl == normalized
                } ?: snap.items.maxByOrNull { it.lastUpdated }
                if (_isVaultUnlocked.value) {
                    _vaultSnapshot.value = snap
                }
                val coverUrl = draft.suggestedCoverUrl
                if (created != null && !coverUrl.isNullOrBlank()) {
                    launch {
                        vaultRepo.saveEncryptedCover(
                            manhwaId = created.id,
                            imageSource = coverUrl,
                            userAgent = "ComicJunction/1.7.0 (Android)",
                            cookies = null,
                            refererUrl = "https://mangadex.org/"
                        ).onSuccess { updatedSnap ->
                            if (_isVaultUnlocked.value) {
                                _vaultSnapshot.value = updatedSnap
                            }
                        }
                    }
                }
                _isPrivateDiscoverOpen.value = false
                _draftSearch.value = null
                if (created != null && _isVaultUnlocked.value) {
                    _openIsPrivate.value = true
                    _openInitialUrl.value = created.targetUrl
                    _openManhwaId.value = created.id
                }
            } else {
                val newId = repository.insert(
                    ManhwaEntity(
                        title = draft.title,
                        coverImagePath = null,
                        targetUrl = normalized,
                        currentChapter = draft.startingChapter,
                        status = ManhwaStatus.READING,
                        lastUpdated = System.currentTimeMillis()
                    )
                )
                val coverUrl = draft.suggestedCoverUrl
                if (!coverUrl.isNullOrBlank()) {
                    launch {
                        repository.saveAndSetCover(
                            manhwaId = newId,
                            imageSource = coverUrl,
                            userAgent = "ComicJunction/1.7.0 (Android)",
                            cookies = null,
                            refererUrl = "https://mangadex.org/"
                        )
                    }
                }
                _isDiscoverOpen.value = false
                _draftSearch.value = null
                _openIsPrivate.value = false
                _openInitialUrl.value = normalized
                _openManhwaId.value = newId
            }
        }
    }

    // --- Hidden Private Vault ---

    fun onLibraryTriggerAction(action: TriggerAction) {
        if (_isVaultUnlocked.value) return
        val now = System.currentTimeMillis()
        val windowMs = cachedTimeLimitMs

        while (triggerBuffer.isNotEmpty() && now - triggerBuffer.first().timestampMs > windowMs) {
            triggerBuffer.removeFirst()
        }

        triggerBuffer.addLast(RecordedTrigger(action, now))
        val maxKeep = maxOf(cachedSeqLength, TriggerAction.MAX_STEPS)
        while (triggerBuffer.size > maxKeep) {
            triggerBuffer.removeFirst()
        }

        val neededLen = cachedSeqLength
        if (triggerBuffer.size < neededLen) return

        val candidate = triggerBuffer.takeLast(neededLen).map { it.action }
        val firstTs = triggerBuffer.takeLast(neededLen).first().timestampMs
        if (now - firstTs > windowMs) return

        viewModelScope.launch {
            val unlocked = vaultRepo.tryUnlock(candidate)
            if (unlocked != null) {
                triggerBuffer.clear()
                cachedTimeLimitMs = unlocked.config.timeLimitSeconds * 1000L
                cachedSeqLength = unlocked.config.sequenceLength

                val exportPassword = _pendingPrivateExportPassword.value
                if (exportPassword != null) {
                    _pendingPrivateExportPassword.value = null
                    _readyExportRequest.value = PendingExportRequest(
                        includePrivate = true,
                        password = exportPassword
                    )
                    return@launch
                }

                _isSettingsOpen.value = false
                _isPrivateSettingsOpen.value = false
                _vaultSnapshot.value = unlocked
                _isVaultUnlocked.value = true
                launch { offlineStore.refreshPrivateCounts() }
            }
        }
    }

    fun lockVault(force: Boolean = true) {
        val snap = _vaultSnapshot.value
        if (!force && snap?.config?.autoLockOnBackground != true) return

        val hadPrivateDiscover = catalogController.hasPrivateDataInMemory()
        val hadPrivateReader = _openIsPrivate.value
        catalogController.resetPrivate()

        downloadManager.cancelPrivateIfRunning()
        if (_offlineSession.value?.isPrivate == true) {
            _offlineSession.value = null
        }
        offlineStore.clearPrivateRamState()

        if (searchController.nativeWebSearch.value?.isPrivate == true) {
            dismissNativeWebSearch()
        }
        WebSearchClient.clearPrivateCache()
        if (_draftSearch.value?.isPrivate == true) {
            _draftSearch.value = null
        }
        if (_openIsPrivate.value) {
            closeReader()
        }
        if (_autoTrackSessionKey.value?.second == true) {
            stopAutoTrackSession()
        }
        if (force && com.comicjunction.app.overlay.OverlaySessionHolder.current?.isPrivate == true) {
            com.comicjunction.app.overlay.OverlayReaderService.stop(app)
        }
        _isPrivateSettingsOpen.value = false
        _isPrivateBlockedItemsOpen.value = false
        _isVaultUnlocked.value = false
        _vaultSnapshot.value = null
        vaultRepo.clearMemoryCache()
        if (hadPrivateDiscover || hadPrivateReader) {
            MangaDexReaderClient.clearMemoryCache()
            com.comicjunction.app.network.DohDnsResolver.clearCache()
            app.imageLoader.memoryCache?.clear()
        }
        triggerBuffer.clear()
    }

    fun openPrivateSettings() {
        if (_isVaultUnlocked.value) _isPrivateSettingsOpen.value = true
    }

    fun closePrivateSettings() {
        _isPrivateSettingsOpen.value = false
    }

    fun saveCustomVaultSequence(steps: List<TriggerAction>, timeLimitSeconds: Int) {
        viewModelScope.launch {
            val updated = vaultRepo.saveCustomSequence(steps, timeLimitSeconds)
            cachedTimeLimitMs = updated.config.timeLimitSeconds * 1000L
            cachedSeqLength = updated.config.sequenceLength
            _vaultSnapshot.value = updated
        }
    }

    fun updateVaultConfig(transform: (VaultConfig) -> VaultConfig) {
        viewModelScope.launch {
            val updated = vaultRepo.updateConfig(transform)
            if (_isVaultUnlocked.value) _vaultSnapshot.value = updated
            if (updated.config.disableNotifications && activeTrackedIsPrivate.value) {
                TrackerForegroundService.stop(app)
            } else if (activeTrackedIsPrivate.value) {
                val activeId = activeTrackedId.value
                val item = updated.items.firstOrNull { it.id == activeId }
                if (item != null) {
                    TrackerForegroundService.notifyPrivateInPlace(
                        context = app,
                        item = item,
                        disguise = updated.config.disguiseNotifications
                    )
                }
            }
        }
    }

    fun wipeVaultAndLock() {
        viewModelScope.launch {
            if (activeTrackedIsPrivate.value) TrackerForegroundService.stop(app)
            downloadManager.cancelPrivateIfRunning()
            offlineStore.deleteAllPrivateDownloads()
            val fresh = vaultRepo.wipeVault()
            cachedTimeLimitMs = fresh.config.timeLimitSeconds * 1000L
            cachedSeqLength = fresh.config.sequenceLength
            lockVault(force = true)
        }
    }

    suspend fun loadPrivateCoverBytes(coverFileName: String?): ByteArray? =
        vaultRepo.loadDecryptedCoverBytes(coverFileName)

    fun addPrivateManhwa(title: String, rawUrl: String, startingChapter: Int) {
        val cleanTitle = title.trim()
        val normalizedUrl = UrlUtils.normalizeUrl(rawUrl)
        if (cleanTitle.isEmpty() || normalizedUrl.isEmpty()) return

        viewModelScope.launch {
            val updated = vaultRepo.addItem(cleanTitle, normalizedUrl, startingChapter)
            _vaultSnapshot.value = updated
        }
    }

    fun updatePrivateManhwa(
        original: PrivateManhwaItem,
        title: String,
        rawUrl: String,
        chapter: Int,
        status: String
    ) {
        val cleanTitle = title.trim()
        val normalizedUrl = UrlUtils.normalizeUrl(rawUrl)
        if (cleanTitle.isEmpty() || normalizedUrl.isEmpty()) return

        viewModelScope.launch {
            val updated = vaultRepo.updateItem(
                id = original.id,
                title = cleanTitle,
                targetUrl = normalizedUrl,
                chapter = chapter,
                status = status
            )
            _vaultSnapshot.value = updated
            if (activeTrackedIsPrivate.value && activeTrackedId.value == original.id) {
                updated.items.firstOrNull { it.id == original.id }?.let { item ->
                    if (!updated.config.disableNotifications) {
                        TrackerForegroundService.notifyPrivateInPlace(
                            context = app,
                            item = item,
                            disguise = updated.config.disguiseNotifications
                        )
                    }
                }
            }
        }
    }

    fun deletePrivateManhwa(item: PrivateManhwaItem) {
        viewModelScope.launch {
            if (_openIsPrivate.value && _openManhwaId.value == item.id) closeReader()
            if (_offlineSession.value?.let { it.isPrivate && it.manhwaId == item.id } == true) {
                closeOfflineReader()
            }
            if (_autoTrackSessionKey.value == (item.id to true)) stopAutoTrackSession()
            if (activeTrackedIsPrivate.value && activeTrackedId.value == item.id) {
                TrackerForegroundService.stop(app)
            }
            offlineStore.deleteSeriesDownloads(item.id, isPrivate = true)
            _vaultSnapshot.value = vaultRepo.deleteItem(item.id)
        }
    }

    fun setSearchQuery(query: String) { _searchQuery.value = query }

    fun toggleSearchVisible() {
        val next = !_isSearchVisible.value
        _isSearchVisible.value = next
        if (!next) _searchQuery.value = ""
    }

    fun setFilter(filter: LibraryFilter) { _selectedFilter.value = filter }

    fun openSettings() { _isSettingsOpen.value = true }

    fun closeSettings() { _isSettingsOpen.value = false }

    private fun alignUrlForward(rawUrl: String, currentChapter: Int): String {
        if (currentChapter <= 0 || rawUrl.isBlank()) return rawUrl
        val urlCh = UrlUtils.extractChapterNumber(rawUrl)
        return if (urlCh != null && urlCh < currentChapter) {
            UrlUtils.replaceChapterInUrl(rawUrl, currentChapter)
        } else {
            rawUrl
        }
    }

    fun openReader(manhwaId: Long, knownUrl: String? = null) {
        _draftSearch.value = null
        _isSettingsOpen.value = false
        _openIsPrivate.value = false
        viewModelScope.launch {
            val entity = repository.getById(manhwaId)
            val baseUrl = knownUrl?.takeIf { it.isNotBlank() } ?: entity?.targetUrl
            if (baseUrl != null) {
                val alignedUrl = if (entity != null) {
                    val savedOfflineUrl = offlineStore.getChapterSourceUrl(manhwaId, isPrivate = false, chapter = entity.currentChapter)
                    val urlCh = UrlUtils.extractChapterNumber(baseUrl)
                    when {
                        urlCh != null && urlCh < entity.currentChapter && !savedOfflineUrl.isNullOrBlank() -> savedOfflineUrl
                        else -> alignUrlForward(baseUrl, entity.currentChapter)
                    }
                } else {
                    baseUrl
                }
                _openInitialUrl.value = alignedUrl
                _openManhwaId.value = entity?.id ?: manhwaId
            }
        }
    }

    fun openPrivateReader(item: PrivateManhwaItem) {
        _draftSearch.value = null
        _isPrivateSettingsOpen.value = false
        _openIsPrivate.value = true
        viewModelScope.launch {
            val urlCh = UrlUtils.extractChapterNumber(item.targetUrl)
            val savedOfflineUrl = offlineStore.getChapterSourceUrl(item.id, isPrivate = true, chapter = item.currentChapter)
            val alignedUrl = when {
                urlCh != null && urlCh < item.currentChapter && !savedOfflineUrl.isNullOrBlank() -> savedOfflineUrl
                else -> alignUrlForward(item.targetUrl, item.currentChapter)
            }
            _openInitialUrl.value = alignedUrl
            _openManhwaId.value = item.id
        }
    }

    fun closeReader() {
        _draftSearch.value = null
        _openManhwaId.value = null
        _openInitialUrl.value = null
        _openIsPrivate.value = false
    }

    fun startAutoTrackSession(manhwaId: Long, isPrivate: Boolean, canStartNotification: Boolean) {
        _autoTrackSessionKey.value = manhwaId to isPrivate
        _sessionChapterDelta.value = 0

        if (canStartNotification && settings.value.autoPinNotificationOnStart) {
            viewModelScope.launch {
                if (isPrivate) {
                    val snap = _vaultSnapshot.value ?: return@launch
                    if (snap.config.disableNotifications) return@launch
                    snap.items.firstOrNull { it.id == manhwaId }?.let { item ->
                        TrackerForegroundService.startPrivate(
                            context = app,
                            item = item,
                            disguise = snap.config.disguiseNotifications
                        )
                    }
                } else {
                    repository.getById(manhwaId)?.let { entity ->
                        TrackerForegroundService.start(app, entity)
                    }
                }
            }
        }
    }

    fun stopAutoTrackSession() {
        _autoTrackSessionKey.value = null
        _sessionChapterDelta.value = 0
    }

    fun addManhwa(title: String, rawUrl: String, startingChapter: Int) {
        val cleanTitle = title.trim()
        val normalizedUrl = UrlUtils.normalizeUrl(rawUrl)
        if (cleanTitle.isEmpty() || normalizedUrl.isEmpty()) return

        viewModelScope.launch {
            repository.insert(
                ManhwaEntity(
                    title = cleanTitle,
                    coverImagePath = null,
                    targetUrl = normalizedUrl,
                    currentChapter = startingChapter.coerceAtLeast(0),
                    status = ManhwaStatus.READING,
                    lastUpdated = System.currentTimeMillis()
                )
            )
        }
    }

    fun updateManhwa(
        original: ManhwaEntity,
        title: String,
        rawUrl: String,
        chapter: Int,
        status: String
    ) {
        val cleanTitle = title.trim()
        val normalizedUrl = UrlUtils.normalizeUrl(rawUrl)
        if (cleanTitle.isEmpty() || normalizedUrl.isEmpty()) return

        viewModelScope.launch {
            val updated = original.copy(
                title = cleanTitle,
                targetUrl = normalizedUrl,
                currentChapter = chapter.coerceAtLeast(0),
                status = status,
                lastUpdated = System.currentTimeMillis()
            )
            repository.update(updated)
            if (!activeTrackedIsPrivate.value && activeTrackedId.value == updated.id) {
                TrackerForegroundService.notifyInPlace(app, updated)
            }
        }
    }

    fun deleteManhwa(manhwa: ManhwaEntity) {
        viewModelScope.launch {
            if (!_openIsPrivate.value && _openManhwaId.value == manhwa.id) closeReader()
            if (_offlineSession.value?.let { !it.isPrivate && it.manhwaId == manhwa.id } == true) {
                closeOfflineReader()
            }
            if (_autoTrackSessionKey.value == (manhwa.id to false)) stopAutoTrackSession()
            if (!activeTrackedIsPrivate.value && activeTrackedId.value == manhwa.id) {
                TrackerForegroundService.stop(app)
            }
            navLearning.removeSeries(manhwa.id)
            offlineStore.deleteSeriesDownloads(manhwa.id, isPrivate = false)
            chapterUpdateStore.removeForManhwa(manhwa.id)
            scrollPositionStore.removeForSeries(manhwa.id, isPrivate = false)
            cListStore.removeSeriesEverywhere(manhwa.id)
            repository.delete(manhwa)
        }
    }

    fun selectCList(id: String?) {
        _activeCListId.value = id
    }

    fun createCList(name: String, tags: List<String>) {
        viewModelScope.launch { cListStore.createList(name, tags) }
    }

    fun updateCList(id: String, name: String, tags: List<String>) {
        viewModelScope.launch { cListStore.updateList(id, name, tags) }
    }

    fun deleteCList(id: String) {
        viewModelScope.launch {
            cListStore.deleteList(id)
            if (_activeCListId.value == id) _activeCListId.value = null
        }
    }

    fun setCListsForSeries(manhwaId: Long, selectedListIds: Set<String>) {
        viewModelScope.launch { cListStore.setMembershipsForSeries(manhwaId, selectedListIds) }
    }

    fun createCListAndAssign(manhwaId: Long, name: String, tags: List<String>) {
        viewModelScope.launch {
            cListStore.createList(name, tags, initialMemberIds = listOf(manhwaId))
        }
    }

    fun getScrollPosition(manhwaId: Long, isPrivate: Boolean, chapter: Int): com.comicjunction.app.data.ScrollPosition? =
        scrollPositionStore.getPosition(manhwaId, isPrivate, chapter)

    fun saveScrollPosition(manhwaId: Long, isPrivate: Boolean, chapter: Int, index: Int, offset: Int) {
        viewModelScope.launch {
            scrollPositionStore.savePosition(manhwaId, isPrivate, chapter, index, offset)
        }
    }

    fun checkForChapterUpdates(onNoReading: () -> Unit = {}, onDone: (com.comicjunction.app.updates.UpdateCheckSummary) -> Unit = {}) {
        if (_updateCheckState.value.isChecking) return
        val currentItems = allManhwa.value
        val readingItems = currentItems.filter { it.status == ManhwaStatus.READING }
        if (readingItems.isEmpty()) {
            onNoReading()
            return
        }

        updateCheckJob = viewModelScope.launch {
            _updateCheckState.value = UpdateCheckState(
                isChecking = true,
                currentIndex = 0,
                totalCount = readingItems.size,
                currentTitle = readingItems.firstOrNull()?.title,
                lastSummary = null
            )
            try {
                chapterUpdateStore.loadAsync()
                chapterUpdateStore.pruneDeleted(currentItems.map { it.id }.toSet())
                val (records, summary) = ChapterUpdateChecker.checkReadingSeries(
                    items = currentItems,
                    existingRecords = updateRecords.value
                ) { idx, total, title ->
                    _updateCheckState.value = _updateCheckState.value.copy(
                        isChecking = true,
                        currentIndex = idx,
                        totalCount = total,
                        currentTitle = title
                    )
                }
                chapterUpdateStore.putAll(records)
                _updateCheckState.value = UpdateCheckState(
                    isChecking = false,
                    currentIndex = readingItems.size,
                    totalCount = readingItems.size,
                    currentTitle = null,
                    lastSummary = summary
                )
                onDone(summary)
            } catch (e: kotlinx.coroutines.CancellationException) {
                _updateCheckState.value = _updateCheckState.value.copy(
                    isChecking = false,
                    currentTitle = null
                )
                throw e
            } catch (_: Exception) {
                _updateCheckState.value = _updateCheckState.value.copy(
                    isChecking = false,
                    currentTitle = null
                )
            } finally {
                updateCheckJob = null
            }
        }
    }

    fun cancelChapterUpdateCheck() {
        updateCheckJob?.cancel()
        updateCheckJob = null
        _updateCheckState.value = _updateCheckState.value.copy(
            isChecking = false,
            currentTitle = null
        )
    }

    fun dismissUpdateSummary() {
        _updateCheckState.value = _updateCheckState.value.copy(lastSummary = null)
    }

    fun incrementChapter(manhwaId: Long, isPrivate: Boolean, fromAutoSession: Boolean = false) {
        viewModelScope.launch {
            if (isPrivate) {
                val (snap, updated) = vaultRepo.adjustChapter(manhwaId, +1)
                if (_isVaultUnlocked.value) _vaultSnapshot.value = snap
                if (fromAutoSession && _autoTrackSessionKey.value == (manhwaId to true)) {
                    _sessionChapterDelta.value += 1
                }
                if (updated != null && activeTrackedIsPrivate.value && activeTrackedId.value == manhwaId && !snap.config.disableNotifications) {
                    TrackerForegroundService.notifyPrivateInPlace(app, updated, snap.config.disguiseNotifications)
                }
            } else {
                repository.incrementChapter(manhwaId)
                if (fromAutoSession && _autoTrackSessionKey.value == (manhwaId to false)) {
                    _sessionChapterDelta.value += 1
                }
                if (!activeTrackedIsPrivate.value && activeTrackedId.value == manhwaId) {
                    repository.getById(manhwaId)?.let { updated ->
                        TrackerForegroundService.notifyInPlace(app, updated)
                    }
                }
            }
        }
    }

    fun decrementChapter(manhwaId: Long, isPrivate: Boolean, fromAutoSession: Boolean = false) {
        viewModelScope.launch {
            if (isPrivate) {
                val before = _vaultSnapshot.value?.items?.firstOrNull { it.id == manhwaId }?.currentChapter ?: 0
                val (snap, updated) = vaultRepo.adjustChapter(manhwaId, -1)
                if (_isVaultUnlocked.value) _vaultSnapshot.value = snap
                if (fromAutoSession && _autoTrackSessionKey.value == (manhwaId to true) && before > 0) {
                    _sessionChapterDelta.value -= 1
                }
                if (updated != null && activeTrackedIsPrivate.value && activeTrackedId.value == manhwaId && !snap.config.disableNotifications) {
                    TrackerForegroundService.notifyPrivateInPlace(app, updated, snap.config.disguiseNotifications)
                }
            } else {
                val before = repository.getById(manhwaId)?.currentChapter ?: 0
                repository.decrementChapter(manhwaId)
                if (fromAutoSession && _autoTrackSessionKey.value == (manhwaId to false) && before > 0) {
                    _sessionChapterDelta.value -= 1
                }
                if (!activeTrackedIsPrivate.value && activeTrackedId.value == manhwaId) {
                    repository.getById(manhwaId)?.let { updated ->
                        TrackerForegroundService.notifyInPlace(app, updated)
                    }
                }
            }
        }
    }

    fun setChapterFromAutoSession(
        manhwaId: Long,
        isPrivate: Boolean,
        targetChapter: Int,
        sourceUrl: String? = null,
        forwardOnly: Boolean = false
    ) {
        val safeChapter = targetChapter.coerceAtLeast(0)
        viewModelScope.launch {
            if (isPrivate) {
                val item = _vaultSnapshot.value?.items?.firstOrNull { it.id == manhwaId } ?: return@launch
                val before = item.currentChapter
                if (forwardOnly && safeChapter < before) return@launch
                val resolvedUrl = when {
                    !forwardOnly -> null
                    UrlUtils.isHttpOrHttps(sourceUrl) -> sourceUrl
                    else -> {
                        val replaced = UrlUtils.replaceChapterInUrl(item.targetUrl, safeChapter)
                        replaced.takeIf { it != item.targetUrl }
                    }
                }
                if (before != safeChapter) {
                    val (snap, updated) = vaultRepo.setChapter(manhwaId, safeChapter)
                    if (_isVaultUnlocked.value) _vaultSnapshot.value = snap
                    if (_autoTrackSessionKey.value == (manhwaId to true)) {
                        _sessionChapterDelta.value += (safeChapter - before)
                    }
                    if (updated != null && activeTrackedIsPrivate.value && activeTrackedId.value == manhwaId && !snap.config.disableNotifications) {
                        TrackerForegroundService.notifyPrivateInPlace(app, updated, snap.config.disguiseNotifications)
                    }
                }
                if (resolvedUrl != null && resolvedUrl != item.targetUrl) {
                    val snap = vaultRepo.updateTargetUrl(manhwaId, resolvedUrl)
                    if (_isVaultUnlocked.value) _vaultSnapshot.value = snap
                }
            } else {
                val entity = repository.getById(manhwaId) ?: return@launch
                val before = entity.currentChapter
                if (forwardOnly && safeChapter < before) return@launch
                val resolvedUrl = when {
                    !forwardOnly -> null
                    UrlUtils.isHttpOrHttps(sourceUrl) -> sourceUrl
                    else -> {
                        val replaced = UrlUtils.replaceChapterInUrl(entity.targetUrl, safeChapter)
                        replaced.takeIf { it != entity.targetUrl }
                    }
                }
                if (before != safeChapter) {
                    repository.setChapter(manhwaId, safeChapter)
                    if (_autoTrackSessionKey.value == (manhwaId to false)) {
                        _sessionChapterDelta.value += (safeChapter - before)
                    }
                    if (!activeTrackedIsPrivate.value && activeTrackedId.value == manhwaId) {
                        repository.getById(manhwaId)?.let { updated ->
                            TrackerForegroundService.notifyInPlace(app, updated)
                        }
                    }
                }
                if (resolvedUrl != null && resolvedUrl != entity.targetUrl) {
                    repository.updateTargetUrl(manhwaId, resolvedUrl)
                }
            }
        }
    }

    fun updateTargetUrl(manhwaId: Long, isPrivate: Boolean, url: String) {
        if (!settings.value.autoSaveUrlEnabled) return
        if (!UrlUtils.isHttpOrHttps(url)) return
        viewModelScope.launch {
            if (isPrivate) {
                val snap = vaultRepo.updateTargetUrl(manhwaId, url)
                if (_isVaultUnlocked.value) _vaultSnapshot.value = snap
            } else {
                repository.updateTargetUrl(manhwaId, url)
            }
        }
    }

    fun startTrackingNotification(manhwa: ManhwaEntity): Boolean =
        TrackerForegroundService.start(app, manhwa)

    fun startPrivateTrackingNotification(item: PrivateManhwaItem): Boolean {
        val cfg = _vaultSnapshot.value?.config ?: return false
        if (cfg.disableNotifications) return false
        return TrackerForegroundService.startPrivate(app, item, cfg.disguiseNotifications)
    }

    suspend fun saveCoverFromWebView(
        manhwaId: Long,
        isPrivate: Boolean,
        imageSource: String,
        userAgent: String?,
        cookies: String?,
        refererUrl: String?
    ): Result<Unit> {
        return if (isPrivate) {
            vaultRepo.saveEncryptedCover(
                manhwaId = manhwaId,
                imageSource = imageSource,
                userAgent = userAgent,
                cookies = cookies,
                refererUrl = refererUrl
            ).map { snap ->
                if (_isVaultUnlocked.value) _vaultSnapshot.value = snap
            }
        } else {
            repository.saveAndSetCover(
                manhwaId = manhwaId,
                imageSource = imageSource,
                userAgent = userAgent,
                cookies = cookies,
                refererUrl = refererUrl
            ).map { }
        }
    }

    suspend fun searchCoversOnline(
        query: String,
        isPrivate: Boolean
    ): List<CatalogItem> = kotlinx.coroutines.coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope emptyList()
        val ratingFilter = if (isPrivate) CatalogRatingFilter.ALL else null
        val perSource = CatalogSource.entries.map { src ->
            async {
                catalogRepo.fetchCatalog(
                    source = src,
                    category = CatalogCategory.POPULAR,
                    query = trimmed,
                    offset = 0,
                    limit = 12,
                    ratingFilter = ratingFilter
                ).getOrNull()?.items.orEmpty().filter { !it.coverUrl.isNullOrBlank() }
            }
        }.awaitAll()

        // Round-robin merge so MangaDex, AniList, and MangaUpdates all show up near the top
        val merged = mutableListOf<CatalogItem>()
        val seen = HashSet<String>()
        val maxLen = perSource.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in perSource) {
                val item = list.getOrNull(i) ?: continue
                val url = item.coverUrl?.trim().orEmpty()
                if (url.isNotEmpty() && seen.add(url)) {
                    merged.add(item)
                }
            }
        }
        merged
    }

    suspend fun saveCoverFromCatalog(
        manhwaId: Long,
        isPrivate: Boolean,
        item: CatalogItem
    ): Result<Unit> {
        val rawUrl = item.coverUrl?.trim().orEmpty()
        if (rawUrl.isEmpty()) {
            return Result.failure(IllegalArgumentException("No cover image URL available."))
        }
        val upgradedUrl = if (item.source == CatalogSource.MANGADEX && rawUrl.endsWith(".256.jpg")) {
            rawUrl.removeSuffix(".256.jpg") + ".512.jpg"
        } else {
            rawUrl
        }
        val firstTry = saveCoverFromWebView(
            manhwaId = manhwaId,
            isPrivate = isPrivate,
            imageSource = upgradedUrl,
            userAgent = com.comicjunction.app.catalog.CatalogRepository.USER_AGENT,
            cookies = null,
            refererUrl = item.source.baseReferer
        )
        if (firstTry.isSuccess || upgradedUrl == rawUrl) return firstTry
        return saveCoverFromWebView(
            manhwaId = manhwaId,
            isPrivate = isPrivate,
            imageSource = rawUrl,
            userAgent = com.comicjunction.app.catalog.CatalogRepository.USER_AGENT,
            cookies = null,
            refererUrl = item.source.baseReferer
        )
    }

    suspend fun loadCoverStorageStats(): CoverStorageStats = storageCache.loadCoverStorageStats()

    suspend fun loadSafeCacheSizeBytes(): Long = storageCache.loadSafeCacheSizeBytes()

    suspend fun clearSafeCache(): Long = storageCache.clearSafeCache()

    suspend fun loadReaderSiteDataBytes(): Long = storageCache.loadReaderSiteDataBytes()

    suspend fun clearReaderSiteData(): Long = storageCache.clearReaderSiteData()

    // --- Offline Chapter Downloads & Strip Reader (delegated to OfflineDownloadController) ---

    fun startChapterDownload(
        manhwaId: Long,
        isPrivate: Boolean,
        title: String,
        chapter: Int,
        currentUrl: String,
        initialPayload: ExtractedChapterPayload,
        chapterCount: Int,
        userAgent: String?,
        cookies: String?,
        endChapter: Int? = null,
        isInitialPayloadComplete: Boolean = false,
        skipExisting: Boolean = true
    ) = offlineController.startChapterDownload(
        manhwaId = manhwaId,
        isPrivate = isPrivate,
        title = title,
        chapter = chapter,
        currentUrl = currentUrl,
        initialPayload = initialPayload,
        chapterCount = chapterCount,
        userAgent = userAgent,
        cookies = cookies,
        endChapter = endChapter,
        isInitialPayloadComplete = isInitialPayloadComplete,
        skipExisting = skipExisting
    )

    fun togglePauseDownloads() = offlineController.togglePauseDownloads()

    fun pauseDownloads() = offlineController.pauseDownloads()

    fun resumeDownloads() = offlineController.resumeDownloads()

    fun retryDownloadTask(taskId: String) = offlineController.retryDownloadTask(taskId)

    fun removeDownloadTask(taskId: String) = offlineController.removeDownloadTask(taskId)

    fun clearCompletedDownloads(isPrivate: Boolean) = offlineController.clearCompletedDownloads(isPrivate)

    fun cancelDownloads() = offlineController.cancelDownloads()

    fun dismissDownloadStatus() = offlineController.dismissDownloadStatus()

    suspend fun listOfflineChapters(manhwaId: Long, isPrivate: Boolean): List<OfflineChapterInfo> =
        offlineController.listOfflineChapters(manhwaId, isPrivate)

    suspend fun exportPublicOfflineChapters(
        manhwaId: Long,
        title: String,
        chapters: List<Int>,
        targetUri: Uri,
        onProgress: (String) -> Unit
    ): Result<ChapterExportResultSummary> =
        offlineController.exportPublicOfflineChapters(manhwaId, title, chapters, targetUri, onProgress)

    fun deleteExportHistoryEntry(id: String) = offlineController.deleteExportHistoryEntry(id)

    fun clearExportHistory() = offlineController.clearExportHistory()

    fun openOfflineReader(manhwaId: Long, isPrivate: Boolean, title: String, chapter: Int) =
        offlineController.openOfflineReader(manhwaId, isPrivate, title, chapter)

    fun selectOfflineChapter(chapter: Int) = offlineController.selectOfflineChapter(chapter)

    fun closeOfflineReader() = offlineController.closeOfflineReader()

    fun getPublicOfflinePages(manhwaId: Long, chapter: Int): List<File> =
        offlineController.getPublicOfflinePages(manhwaId, chapter)

    fun getPrivateOfflinePageNames(manhwaId: Long, chapter: Int): List<String> =
        offlineController.getPrivateOfflinePageNames(manhwaId, chapter)

    suspend fun loadPrivateOfflinePageBytes(manhwaId: Long, chapter: Int, fileName: String): ByteArray? =
        offlineController.loadPrivateOfflinePageBytes(manhwaId, chapter, fileName)

    suspend fun deleteOfflineChapter(manhwaId: Long, isPrivate: Boolean, chapter: Int) =
        offlineController.deleteOfflineChapter(manhwaId, isPrivate, chapter)

    suspend fun deleteSeriesOfflineDownloads(manhwaId: Long, isPrivate: Boolean) =
        offlineController.deleteSeriesOfflineDownloads(manhwaId, isPrivate)

    suspend fun loadPublicOfflineStats(): PublicOfflineStats = offlineController.loadPublicOfflineStats()

    suspend fun deleteAllPublicDownloads(): Long = offlineController.deleteAllPublicDownloads()

    // --- Backup Export & Import ---

    fun startExportFlow(includePrivate: Boolean, password: String?) {
        if (includePrivate && !password.isNullOrEmpty()) {
            triggerBuffer.clear()
            _pendingPrivateExportPassword.value = password
            _isSettingsOpen.value = false
            _isDiscoverOpen.value = false
        } else {
            _pendingPrivateExportPassword.value = null
            _readyExportRequest.value = PendingExportRequest(includePrivate = false, password = null)
        }
    }

    fun switchPendingExportToMainOnly() {
        _pendingPrivateExportPassword.value = null
        triggerBuffer.clear()
        _readyExportRequest.value = PendingExportRequest(includePrivate = false, password = null)
    }

    fun cancelPendingPrivateExport() {
        _pendingPrivateExportPassword.value = null
        triggerBuffer.clear()
    }

    fun consumeReadyExportRequest(): PendingExportRequest? {
        val req = _readyExportRequest.value
        _readyExportRequest.value = null
        return req
    }

    suspend fun exportBackup(
        uri: Uri,
        includePrivate: Boolean,
        privatePassword: String?
    ): Result<ExportResultSummary> {
        _isExportingBackup.value = true
        return try {
            app.backupManager.exportToUri(
                uri = uri,
                includePrivate = includePrivate,
                privatePassword = privatePassword
            )
        } finally {
            _isExportingBackup.value = false
        }
    }

    suspend fun inspectBackup(uri: Uri): Result<BackupManifest> =
        app.backupManager.inspectBackup(uri)

    suspend fun importBackup(
        uri: Uri,
        replaceExisting: Boolean,
        includePrivate: Boolean,
        privatePassword: String?
    ): Result<ImportResultSummary> {
        val result = app.backupManager.importFromUri(
            uri = uri,
            replaceExisting = replaceExisting,
            includePrivate = includePrivate,
            privatePassword = privatePassword
        )
        result.onSuccess { summary ->
            if (replaceExisting) {
                if (!activeTrackedIsPrivate.value && activeTrackedId.value != null) {
                    TrackerForegroundService.stop(app)
                }
                if (summary.includedPrivate && activeTrackedIsPrivate.value && activeTrackedId.value != null) {
                    TrackerForegroundService.stop(app)
                }
            }
            if (summary.includedPrivate && _isVaultUnlocked.value) {
                _vaultSnapshot.value = vaultRepo.loadSnapshot()
            }
            runCatching {
                cachedTimeLimitMs = vaultRepo.readUnlockWindowSeconds() * 1000L
                cachedSeqLength = vaultRepo.getMaxSequenceLength()
            }
        }
        return result
    }

    companion object {
        const val DRAFT_READER_ID = -999_999L
    }
}
