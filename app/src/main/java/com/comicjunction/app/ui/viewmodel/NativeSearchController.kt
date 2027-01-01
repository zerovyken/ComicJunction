package com.comicjunction.app.ui.viewmodel

import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.search.HiddenSeriesChapterExtractor
import com.comicjunction.app.search.WebSearchClient
import com.comicjunction.app.search.LiteSearchOutcome
import com.comicjunction.app.search.SearchResultKind
import com.comicjunction.app.search.SeriesChapterLink
import com.comicjunction.app.search.SeriesChaptersOutcome
import com.comicjunction.app.search.WebSearchResult
import com.comicjunction.app.ui.DraftSearchSession
import com.comicjunction.app.ui.components.NativeWebSearchState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class NativeSearchController(
    private val app: ComicJunctionApp,
    private val scope: CoroutineScope,
    private val adBlocker: AdBlocker,
    private val isSettingsOpen: MutableStateFlow<Boolean>,
    private val isPrivateSettingsOpen: MutableStateFlow<Boolean>,
    private val openInitialUrl: MutableStateFlow<String?>,
    private val draftSearch: MutableStateFlow<DraftSearchSession?>,
    private val onCommitDraftLink: (String) -> Unit
) {
    private val _nativeWebSearch = MutableStateFlow<NativeWebSearchState?>(null)
    val nativeWebSearch: StateFlow<NativeWebSearchState?> = _nativeWebSearch.asStateFlow()
    private var nativeSearchJob: Job? = null

    private val _searchFallbackNotice = MutableStateFlow<String?>(null)
    val searchFallbackNotice: StateFlow<String?> = _searchFallbackNotice.asStateFlow()

    fun consumeSearchFallbackNotice() {
        _searchFallbackNotice.value = null
    }

    fun dismissNativeWebSearch() {
        nativeSearchJob?.cancel()
        nativeSearchJob = null
        _nativeWebSearch.value = null
    }

    fun retryNativeWebSearch() {
        val current = _nativeWebSearch.value ?: return
        launchLiteDdgSearch(current.copy(selectedSeries = null, isLoadingChapters = false, chapters = emptyList()))
    }

    fun openGoogleWebViewFallback(reason: String? = null) {
        val current = _nativeWebSearch.value ?: return
        nativeSearchJob?.cancel()
        nativeSearchJob = null
        _nativeWebSearch.value = null
        openDraftWebViewInternal(
            title = current.title,
            startingChapter = current.startingChapter,
            url = current.googleFallbackUrl,
            isPrivate = current.isPrivate,
            suggestedCoverUrl = current.suggestedCoverUrl,
            existingManhwaId = current.existingManhwaId,
            existingStatus = current.existingStatus
        )
        if (!reason.isNullOrBlank()) {
            _searchFallbackNotice.value = "Couldn't load sources ($reason) — opened Google WebView"
        }
    }

    fun openUrlInDraftWebView(url: String, reason: String? = null) {
        val current = _nativeWebSearch.value ?: return
        val normalized = UrlUtils.normalizeUrl(url)
        if (!UrlUtils.isHttpOrHttps(normalized)) return
        nativeSearchJob?.cancel()
        nativeSearchJob = null
        _nativeWebSearch.value = null
        openDraftWebViewInternal(
            title = current.title,
            startingChapter = current.startingChapter,
            url = normalized,
            isPrivate = current.isPrivate,
            suggestedCoverUrl = current.suggestedCoverUrl,
            existingManhwaId = current.existingManhwaId,
            existingStatus = current.existingStatus
        )
        if (!reason.isNullOrBlank()) {
            _searchFallbackNotice.value = reason
        }
    }

    fun backFromChapterPicker() {
        nativeSearchJob?.cancel()
        nativeSearchJob = null
        val current = _nativeWebSearch.value ?: return
        _nativeWebSearch.value = current.copy(
            selectedSeries = null,
            isLoadingChapters = false,
            chapters = emptyList(),
            chapterLoadStatus = null
        )
    }

    fun onTapNativeSearchResult(result: WebSearchResult) {
        val current = _nativeWebSearch.value ?: return
        if (result.kind == SearchResultKind.CHAPTER) {
            commitNativeSearchLink(result.url, result.detectedChapter)
            return
        }
        nativeSearchJob?.cancel()
        _nativeWebSearch.value = current.copy(
            selectedSeries = result,
            isLoadingChapters = true,
            chapters = emptyList(),
            chapterLoadStatus = "Loading chapter list…"
        )
        nativeSearchJob = scope.launch {
            val tier1 = WebSearchClient.fetchSeriesChapters(result.url, current.isPrivate)
            val resolved = when (tier1) {
                is SeriesChaptersOutcome.Success -> tier1
                is SeriesChaptersOutcome.FallbackToWebView -> {
                    val active = _nativeWebSearch.value
                    if (active?.selectedSeries?.url == result.url) {
                        _nativeWebSearch.value = active.copy(
                            chapterLoadStatus = "Deep scanning page in background…"
                        )
                    }
                    HiddenSeriesChapterExtractor.extract(
                        context = app,
                        seriesUrl = tier1.url,
                        adBlocker = adBlocker,
                        isPrivate = current.isPrivate
                    )
                }
            }

            when (resolved) {
                is SeriesChaptersOutcome.Success -> {
                    val active = _nativeWebSearch.value ?: return@launch
                    if (active.selectedSeries?.url != result.url) return@launch
                    _nativeWebSearch.value = active.copy(
                        isLoadingChapters = false,
                        chapters = resolved.chapters,
                        chapterLoadStatus = null
                    )
                }

                is SeriesChaptersOutcome.FallbackToWebView -> {
                    openUrlInDraftWebView(
                        url = resolved.url,
                        reason = "Opened page in WebView to pick a chapter"
                    )
                }
            }
        }
    }

    fun onSelectNativeChapter(chapter: SeriesChapterLink) {
        commitNativeSearchLink(chapter.url, chapter.chapterNumber)
    }

    fun commitNativeSearchLink(pickedUrl: String, resolvedChapter: Int? = null) {
        val current = _nativeWebSearch.value ?: return
        nativeSearchJob?.cancel()
        nativeSearchJob = null
        val chapterToSave = resolvedChapter?.takeIf { it > 0 } ?: current.startingChapter
        draftSearch.value = DraftSearchSession(
            title = current.title,
            startingChapter = chapterToSave.coerceAtLeast(0),
            searchUrl = pickedUrl,
            isPrivate = current.isPrivate,
            suggestedCoverUrl = current.suggestedCoverUrl,
            existingManhwaId = current.existingManhwaId,
            existingStatus = current.existingStatus
        )
        _nativeWebSearch.value = null
        onCommitDraftLink(pickedUrl)
    }

    fun startDraftWebSearch(
        title: String,
        startingChapter: Int,
        useDuckDuckGo: Boolean,
        isPrivate: Boolean,
        suggestedCoverUrl: String? = null
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        val query = WebSearchClient.buildQuery(cleanTitle, startingChapter)
        val googleUrl = WebSearchClient.buildGoogleSearchUrl(query)
        if (!useDuckDuckGo) {
            dismissNativeWebSearch()
            openDraftWebViewInternal(
                title = cleanTitle,
                startingChapter = startingChapter,
                url = googleUrl,
                isPrivate = isPrivate,
                suggestedCoverUrl = suggestedCoverUrl
            )
            return
        }
        launchLiteDdgSearch(
            NativeWebSearchState(
                title = cleanTitle,
                startingChapter = startingChapter.coerceAtLeast(0),
                query = query,
                googleFallbackUrl = googleUrl,
                isPrivate = isPrivate,
                suggestedCoverUrl = suggestedCoverUrl
            )
        )
    }

    fun startEditTargetUrlSearch(
        manhwaId: Long,
        title: String,
        currentChapter: Int,
        status: String,
        useDuckDuckGo: Boolean,
        isPrivate: Boolean
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        val query = WebSearchClient.buildQuery(cleanTitle, currentChapter)
        val googleUrl = WebSearchClient.buildGoogleSearchUrl(query)
        if (!useDuckDuckGo) {
            dismissNativeWebSearch()
            openDraftWebViewInternal(
                title = cleanTitle,
                startingChapter = currentChapter,
                url = googleUrl,
                isPrivate = isPrivate,
                existingManhwaId = manhwaId,
                existingStatus = status
            )
            return
        }
        launchLiteDdgSearch(
            NativeWebSearchState(
                title = cleanTitle,
                startingChapter = currentChapter.coerceAtLeast(0),
                query = query,
                googleFallbackUrl = googleUrl,
                isPrivate = isPrivate,
                existingManhwaId = manhwaId,
                existingStatus = status
            )
        )
    }

    private fun openDraftWebViewInternal(
        title: String,
        startingChapter: Int,
        url: String,
        isPrivate: Boolean,
        suggestedCoverUrl: String? = null,
        existingManhwaId: Long? = null,
        existingStatus: String? = null
    ) {
        isSettingsOpen.value = false
        isPrivateSettingsOpen.value = false
        openInitialUrl.value = url
        draftSearch.value = DraftSearchSession(
            title = title,
            startingChapter = startingChapter.coerceAtLeast(0),
            searchUrl = url,
            isPrivate = isPrivate,
            suggestedCoverUrl = suggestedCoverUrl,
            existingManhwaId = existingManhwaId,
            existingStatus = existingStatus
        )
    }

    private fun launchLiteDdgSearch(initialState: NativeWebSearchState) {
        nativeSearchJob?.cancel()
        _nativeWebSearch.value = initialState.copy(
            isLoading = true,
            errorMessage = null,
            selectedSeries = null,
            isLoadingChapters = false,
            chapters = emptyList()
        )
        nativeSearchJob = scope.launch {
            when (val outcome = WebSearchClient.search(initialState.query, initialState.isPrivate)) {
                is LiteSearchOutcome.Success -> {
                    val active = _nativeWebSearch.value ?: return@launch
                    if (active.query != initialState.query) return@launch
                    _nativeWebSearch.value = active.copy(
                        isLoading = false,
                        results = outcome.results,
                        fromCache = outcome.fromCache,
                        errorMessage = null
                    )
                }

                is LiteSearchOutcome.FallbackToGoogle -> {
                    val active = _nativeWebSearch.value ?: return@launch
                    if (active.query != initialState.query) return@launch
                    openGoogleWebViewFallback(reason = outcome.reason)
                }
            }
        }
    }
}
