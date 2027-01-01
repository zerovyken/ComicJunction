package com.comicjunction.app.ui.viewmodel

import com.comicjunction.app.catalog.CatalogCategory
import com.comicjunction.app.catalog.CatalogItem
import com.comicjunction.app.catalog.CatalogRatingFilter
import com.comicjunction.app.catalog.CatalogRepository
import com.comicjunction.app.catalog.CatalogSource
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.data.ManhwaRepository
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.ui.CatalogUiState
import com.comicjunction.app.vault.VaultRepository
import com.comicjunction.app.vault.VaultSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class CatalogDiscoverController(
    private val scope: CoroutineScope,
    private val repository: ManhwaRepository,
    private val vaultRepo: VaultRepository,
    private val catalogRepo: CatalogRepository,
    private val isSettingsOpen: MutableStateFlow<Boolean>,
    private val isDiscoverOpen: MutableStateFlow<Boolean>,
    private val isPrivateSettingsOpen: MutableStateFlow<Boolean>,
    private val isPrivateDiscoverOpen: MutableStateFlow<Boolean>,
    private val isVaultUnlocked: StateFlow<Boolean>,
    private val vaultSnapshot: MutableStateFlow<VaultSnapshot?>,
    private val onOpenSeries: (id: Long, isPrivate: Boolean, initialUrl: String) -> Unit
) {
    private val _catalogState = MutableStateFlow(CatalogUiState())
    val catalogState: StateFlow<CatalogUiState> = _catalogState.asStateFlow()
    private var catalogFetchJob: Job? = null
    private var catalogSearchDebounceJob: Job? = null
    private var catalogLoadedOnce = false

    // RAM-only Private Discover catalog state — never cached to disk, wiped immediately on lock
    private val _privateCatalogState = MutableStateFlow(CatalogUiState())
    val privateCatalogState: StateFlow<CatalogUiState> = _privateCatalogState.asStateFlow()
    private var privateCatalogFetchJob: Job? = null
    private var privateCatalogLoadMoreJob: Job? = null
    private var privateCatalogSearchDebounceJob: Job? = null
    private var privateCatalogLoadedOnce = false

    fun hasPrivateDataInMemory(): Boolean =
        privateCatalogLoadedOnce || _privateCatalogState.value.items.isNotEmpty()

    fun resetPrivate() {
        privateCatalogFetchJob?.cancel()
        privateCatalogFetchJob = null
        privateCatalogLoadMoreJob?.cancel()
        privateCatalogLoadMoreJob = null
        privateCatalogSearchDebounceJob?.cancel()
        privateCatalogSearchDebounceJob = null
        privateCatalogLoadedOnce = false
        isPrivateDiscoverOpen.value = false
        _privateCatalogState.value = CatalogUiState()
    }

    fun openDiscover() {
        isSettingsOpen.value = false
        isDiscoverOpen.value = true
        if (!catalogLoadedOnce) {
            catalogLoadedOnce = true
            val src = _catalogState.value.selectedSource
            scope.launch {
                val genres = catalogRepo.fetchGenreTags(source = src, includePrivateTags = false)
                _catalogState.value = _catalogState.value.copy(genres = genres)
            }
            refreshCatalog()
        }
    }

    fun closeDiscover() {
        isDiscoverOpen.value = false
    }

    fun selectCatalogSource(source: CatalogSource) {
        if (_catalogState.value.selectedSource == source) return
        catalogSearchDebounceJob?.cancel()
        catalogFetchJob?.cancel()
        _catalogState.value = _catalogState.value.copy(
            selectedSource = source,
            selectedGenreId = null,
            genres = emptyList(),
            items = emptyList(),
            hasMore = false,
            isFromCache = false,
            errorMessage = null
        )
        scope.launch {
            val genres = catalogRepo.fetchGenreTags(source = source, includePrivateTags = false)
            if (_catalogState.value.selectedSource == source) {
                _catalogState.value = _catalogState.value.copy(genres = genres)
            }
        }
        refreshCatalog()
    }

    fun selectCatalogCategory(category: CatalogCategory) {
        if (_catalogState.value.selectedCategory == category && _catalogState.value.items.isNotEmpty()) return
        _catalogState.value = _catalogState.value.copy(selectedCategory = category)
        refreshCatalog()
    }

    fun selectCatalogGenre(genreTagId: String?) {
        if (_catalogState.value.selectedGenreId == genreTagId) return
        _catalogState.value = _catalogState.value.copy(selectedGenreId = genreTagId)
        refreshCatalog()
    }

    fun setCatalogSearchQuery(query: String) {
        _catalogState.value = _catalogState.value.copy(searchQuery = query)
        catalogSearchDebounceJob?.cancel()
        catalogSearchDebounceJob = scope.launch {
            delay(450)
            refreshCatalog()
        }
    }

    fun submitCatalogSearch() {
        catalogSearchDebounceJob?.cancel()
        refreshCatalog()
    }

    fun refreshCatalog() {
        catalogFetchJob?.cancel()
        val state = _catalogState.value
        val source = state.selectedSource
        catalogFetchJob = scope.launch {
            val cached = catalogRepo.loadCachedPage(
                source = source,
                category = state.selectedCategory,
                genreTagId = state.selectedGenreId,
                query = state.searchQuery
            )
            if (cached != null) {
                _catalogState.value = _catalogState.value.copy(
                    items = cached.items,
                    hasMore = cached.offset + cached.items.size < cached.total,
                    isFromCache = true,
                    isLoading = false,
                    errorMessage = null
                )
            } else {
                _catalogState.value = _catalogState.value.copy(
                    isLoading = true,
                    errorMessage = null
                )
            }

            val result = catalogRepo.fetchCatalog(
                source = source,
                category = state.selectedCategory,
                genreTagId = state.selectedGenreId,
                query = state.searchQuery,
                offset = 0
            )
            if (_catalogState.value.selectedSource != source) return@launch
            result.onSuccess { page ->
                _catalogState.value = _catalogState.value.copy(
                    items = page.items,
                    hasMore = page.offset + page.items.size < page.total,
                    isFromCache = false,
                    isLoading = false,
                    isLoadingMore = false,
                    errorMessage = null
                )
            }.onFailure { err ->
                _catalogState.value = _catalogState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    errorMessage = if (_catalogState.value.items.isEmpty()) {
                        err.message ?: "Could not load catalog"
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun loadMoreCatalog() {
        val state = _catalogState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        val source = state.selectedSource
        val nextOffset = state.items.size
        _catalogState.value = state.copy(isLoadingMore = true)

        scope.launch {
            val result = catalogRepo.fetchCatalog(
                source = source,
                category = state.selectedCategory,
                genreTagId = state.selectedGenreId,
                query = state.searchQuery,
                offset = nextOffset
            )
            if (_catalogState.value.selectedSource != source) return@launch
            result.onSuccess { page ->
                val existingIds = _catalogState.value.items.map { it.id }.toSet()
                val merged = _catalogState.value.items + page.items.filterNot { it.id in existingIds }
                _catalogState.value = _catalogState.value.copy(
                    items = merged,
                    hasMore = nextOffset + page.items.size < page.total,
                    isFromCache = false,
                    isLoadingMore = false
                )
            }.onFailure {
                _catalogState.value = _catalogState.value.copy(isLoadingMore = false)
            }
        }
    }

    fun addFromCatalog(item: CatalogItem, openImmediately: Boolean = false) {
        scope.launch {
            val newId = repository.insert(
                ManhwaEntity(
                    title = item.title,
                    coverImagePath = null,
                    targetUrl = item.mangadexUrl,
                    currentChapter = 0,
                    status = ManhwaStatus.READING,
                    lastUpdated = System.currentTimeMillis()
                )
            )
            val coverUrl = item.coverUrl
            if (!coverUrl.isNullOrBlank()) {
                launch {
                    repository.saveAndSetCover(
                        manhwaId = newId,
                        imageSource = coverUrl,
                        userAgent = CatalogRepository.USER_AGENT,
                        cookies = null,
                        refererUrl = item.source.baseReferer
                    )
                }
            }
            if (openImmediately) {
                isDiscoverOpen.value = false
                onOpenSeries(newId, false, item.mangadexUrl)
            }
        }
    }

    fun openPrivateDiscover() {
        if (!isVaultUnlocked.value) return
        isPrivateSettingsOpen.value = false
        isPrivateDiscoverOpen.value = true
        if (!privateCatalogLoadedOnce) {
            privateCatalogLoadedOnce = true
            val src = _privateCatalogState.value.selectedSource
            scope.launch {
                val genres = catalogRepo.fetchGenreTags(source = src, includePrivateTags = true)
                if (isVaultUnlocked.value && _privateCatalogState.value.selectedSource == src) {
                    _privateCatalogState.value = _privateCatalogState.value.copy(genres = genres)
                }
            }
            refreshPrivateCatalog()
        }
    }

    fun closePrivateDiscover() {
        isPrivateDiscoverOpen.value = false
    }

    fun selectPrivateCatalogSource(source: CatalogSource) {
        if (!isVaultUnlocked.value) return
        if (_privateCatalogState.value.selectedSource == source) return
        privateCatalogSearchDebounceJob?.cancel()
        privateCatalogFetchJob?.cancel()
        privateCatalogLoadMoreJob?.cancel()
        _privateCatalogState.value = _privateCatalogState.value.copy(
            selectedSource = source,
            selectedGenreId = null,
            genres = emptyList(),
            items = emptyList(),
            hasMore = false,
            isFromCache = false,
            errorMessage = null
        )
        scope.launch {
            val genres = catalogRepo.fetchGenreTags(source = source, includePrivateTags = true)
            if (isVaultUnlocked.value && _privateCatalogState.value.selectedSource == source) {
                _privateCatalogState.value = _privateCatalogState.value.copy(genres = genres)
            }
        }
        refreshPrivateCatalog()
    }

    fun selectPrivateCatalogCategory(category: CatalogCategory) {
        if (_privateCatalogState.value.selectedCategory == category && _privateCatalogState.value.items.isNotEmpty()) return
        _privateCatalogState.value = _privateCatalogState.value.copy(selectedCategory = category)
        refreshPrivateCatalog()
    }

    fun selectPrivateCatalogRating(rating: CatalogRatingFilter) {
        if (_privateCatalogState.value.selectedRating == rating && _privateCatalogState.value.items.isNotEmpty()) return
        _privateCatalogState.value = _privateCatalogState.value.copy(selectedRating = rating)
        refreshPrivateCatalog()
    }

    fun selectPrivateCatalogGenre(genreTagId: String?) {
        if (_privateCatalogState.value.selectedGenreId == genreTagId) return
        _privateCatalogState.value = _privateCatalogState.value.copy(selectedGenreId = genreTagId)
        refreshPrivateCatalog()
    }

    fun setPrivateCatalogSearchQuery(query: String) {
        _privateCatalogState.value = _privateCatalogState.value.copy(searchQuery = query)
        privateCatalogSearchDebounceJob?.cancel()
        privateCatalogSearchDebounceJob = scope.launch {
            delay(450)
            refreshPrivateCatalog()
        }
    }

    fun submitPrivateCatalogSearch() {
        privateCatalogSearchDebounceJob?.cancel()
        refreshPrivateCatalog()
    }

    fun refreshPrivateCatalog() {
        if (!isVaultUnlocked.value) return
        privateCatalogFetchJob?.cancel()
        privateCatalogLoadMoreJob?.cancel()
        val state = _privateCatalogState.value
        val source = state.selectedSource
        privateCatalogFetchJob = scope.launch {
            _privateCatalogState.value = _privateCatalogState.value.copy(
                isLoading = true,
                isLoadingMore = false,
                isFromCache = false,
                errorMessage = null
            )

            // Keep catalog results in RAM only (no plaintext disk cache).
            val result = catalogRepo.fetchCatalog(
                source = source,
                category = state.selectedCategory,
                genreTagId = state.selectedGenreId,
                query = state.searchQuery,
                offset = 0,
                ratingFilter = state.selectedRating
            )
            if (!isVaultUnlocked.value || _privateCatalogState.value.selectedSource != source) return@launch

            result.onSuccess { page ->
                _privateCatalogState.value = _privateCatalogState.value.copy(
                    items = page.items,
                    hasMore = page.offset + page.items.size < page.total,
                    isFromCache = false,
                    isLoading = false,
                    isLoadingMore = false,
                    errorMessage = null
                )
            }.onFailure { err ->
                _privateCatalogState.value = _privateCatalogState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    errorMessage = if (_privateCatalogState.value.items.isEmpty()) {
                        err.message ?: "Could not load catalog"
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun loadMorePrivateCatalog() {
        if (!isVaultUnlocked.value) return
        val state = _privateCatalogState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        val source = state.selectedSource
        val nextOffset = state.items.size
        _privateCatalogState.value = state.copy(isLoadingMore = true)

        privateCatalogLoadMoreJob?.cancel()
        privateCatalogLoadMoreJob = scope.launch {
            val result = catalogRepo.fetchCatalog(
                source = source,
                category = state.selectedCategory,
                genreTagId = state.selectedGenreId,
                query = state.searchQuery,
                offset = nextOffset,
                ratingFilter = state.selectedRating
            )
            if (!isVaultUnlocked.value || _privateCatalogState.value.selectedSource != source) return@launch

            result.onSuccess { page ->
                val existingIds = _privateCatalogState.value.items.map { it.id }.toSet()
                val merged = _privateCatalogState.value.items + page.items.filterNot { it.id in existingIds }
                _privateCatalogState.value = _privateCatalogState.value.copy(
                    items = merged,
                    hasMore = nextOffset + page.items.size < page.total,
                    isFromCache = false,
                    isLoadingMore = false
                )
            }.onFailure {
                _privateCatalogState.value = _privateCatalogState.value.copy(isLoadingMore = false)
            }
        }
    }

    fun addPrivateFromCatalog(item: CatalogItem, openImmediately: Boolean = false) {
        if (!isVaultUnlocked.value) return
        scope.launch {
            val snap = vaultRepo.addItem(item.title, item.mangadexUrl, startingChapter = 0)
            val created = snap.items.firstOrNull {
                it.title == item.title && it.targetUrl == item.mangadexUrl
            } ?: snap.items.maxByOrNull { it.lastUpdated }
            if (isVaultUnlocked.value) {
                vaultSnapshot.value = snap
            }

            val coverUrl = item.coverUrl
            if (created != null && !coverUrl.isNullOrBlank()) {
                launch {
                    vaultRepo.saveEncryptedCover(
                        manhwaId = created.id,
                        imageSource = coverUrl,
                        userAgent = CatalogRepository.USER_AGENT,
                        cookies = null,
                        refererUrl = item.source.baseReferer
                    ).onSuccess { updatedSnap ->
                        if (isVaultUnlocked.value) {
                            vaultSnapshot.value = updatedSnap
                        }
                    }
                }
            }

            if (openImmediately && created != null && isVaultUnlocked.value) {
                isPrivateDiscoverOpen.value = false
                onOpenSeries(created.id, true, created.targetUrl)
            }
        }
    }
}
