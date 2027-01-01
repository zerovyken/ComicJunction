package com.comicjunction.app.download

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.mangadex.MangaDexUrlParser
import com.comicjunction.app.panel.HtmlPanelFetcher
import com.comicjunction.app.panel.PanelScriptAndDomParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

/**
 * Manages offline chapter downloads with separate public/private queues.
 * Public tasks persist via `DownloadQueueStore` as `PAUSED` across restarts;
 * private tasks stay in RAM and clear on [cancelPrivateIfRunning].
 */
class ChapterDownloadManager(
    context: Context,
    private val store: OfflineChapterStore,
    private val adBlocker: AdBlocker
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueStore = DownloadQueueStore(appContext)
    private val taskLock = Any()

    private val httpClient: OkHttpClient by lazy {
        ComicJunctionApp.sharedHttpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private val _status = MutableStateFlow(DownloadQueueStatus())
    val status: StateFlow<DownloadQueueStatus> = _status.asStateFlow()

    private val _publicTasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val publicTasks: StateFlow<List<DownloadTask>> = _publicTasks.asStateFlow()

    private val _privateTasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val privateTasks: StateFlow<List<DownloadTask>> = _privateTasks.asStateFlow()

    @Volatile
    private var isPausedFlag = false

    private val webExtractor = HiddenChapterWebExtractor(appContext, adBlocker)
    private val mangaDexRunner = MangaDexDownloadRunner(
        store = store,
        scope = scope,
        httpClient = { httpClient },
        updateStatus = { transform -> _status.value = transform(_status.value) },
        setStatus = { next -> _status.value = next },
        onTaskUpsert = { task -> upsertTask(task) },
        isPausedCheck = { isPausedFlag }
    )

    private var activeJob: Job? = null

    init {
        scope.launch {
            val restored = queueStore.loadPublicTasks()
            if (restored.isNotEmpty()) {
                synchronized(taskLock) {
                    if (_publicTasks.value.isEmpty()) {
                        _publicTasks.value = restored
                    }
                }
            }
        }
    }

    fun isRunning(): Boolean = activeJob?.isActive == true

    fun startDownloadQueue(
        manhwaId: Long,
        isPrivate: Boolean,
        title: String,
        startChapter: Int,
        startUrl: String,
        initialPayload: ExtractedChapterPayload,
        chapterCount: Int,
        userAgent: String?,
        cookies: String?,
        learnedNextPacked: String?,
        compression: CompressionPreset,
        desktopMode: Boolean,
        endChapter: Int? = null,
        isInitialPayloadComplete: Boolean = false,
        pageBatchSize: Int = 1,
        skipExisting: Boolean = true
    ) {
        val currentChapterNum = UrlUtils.extractChapterNumber(startUrl) ?: startChapter
        val targetStartChapter = startChapter.coerceAtLeast(0)
        val normalizedEndChapter = endChapter?.coerceAtLeast(targetStartChapter)
        val count = if (normalizedEndChapter != null) {
            (normalizedEndChapter - targetStartChapter + 1).coerceIn(1, MAX_CHAIN_CHAPTERS)
        } else {
            chapterCount.coerceIn(1, MAX_CHAIN_CHAPTERS)
        }
        val effectiveEndChapter = normalizedEndChapter?.coerceAtMost(targetStartChapter + count - 1)
        activeJob?.cancel()
        isPausedFlag = false

        val startLabel = if (effectiveEndChapter != null && effectiveEndChapter > targetStartChapter) {
            "Preparing Ch. $targetStartChapter–$effectiveEndChapter…"
        } else {
            "Preparing Ch. $targetStartChapter…"
        }
        _status.value = DownloadQueueStatus(
            isRunning = true,
            manhwaId = manhwaId,
            isPrivate = isPrivate,
            title = title,
            currentChapter = targetStartChapter,
            chapterIndex = 1,
            totalChapters = count,
            currentPage = 0,
            totalPages = if (isInitialPayloadComplete) initialPayload.imageUrls.size else 0,
            queuedCount = (count - 1).coerceAtLeast(0),
            isPaused = false,
            message = startLabel
        )

        if (MangaDexUrlParser.isMangaDexSeriesUrl(startUrl)) {
            activeJob = scope.launch {
                mangaDexRunner.runQueue(
                    manhwaId = manhwaId,
                    isPrivate = isPrivate,
                    title = title,
                    startChapter = targetStartChapter,
                    endChapter = effectiveEndChapter,
                    startUrl = startUrl,
                    count = count,
                    compression = compression,
                    skipExisting = skipExisting
                )
            }
            return
        }

        activeJob = scope.launch {
            var hiddenWebView: WebView? = null
            var completed = 0
            var failed = 0
            var skipped = 0
            var totalSavedBytes = 0L
            var stopMessage: String? = null
            var stopIsError = false
            val visitedUrls = mutableSetOf<String>()

            try {
                val jumpingToDifferentStart = effectiveEndChapter != null && targetStartChapter != currentChapterNum
                var currentCh = targetStartChapter
                var currentUrl = if (jumpingToDifferentStart) {
                    val replaced = UrlUtils.replaceChapterInUrl(startUrl, targetStartChapter)
                    val sameAsStart = UrlUtils.stripFragmentAndTrailingSlash(replaced) ==
                        UrlUtils.stripFragmentAndTrailingSlash(startUrl)
                    if (sameAsStart) {
                        val storedStart = store.getChapterSourceUrl(manhwaId, isPrivate, targetStartChapter)
                        if (!storedStart.isNullOrBlank()) {
                            storedStart
                        } else {
                            _status.value = DownloadQueueStatus(
                                isRunning = false,
                                manhwaId = manhwaId,
                                isPrivate = isPrivate,
                                title = title,
                                totalChapters = count,
                                message = "Open Ch. $targetStartChapter once to start downloading from that chapter",
                                isError = true
                            )
                            return@launch
                        }
                    } else {
                        replaced
                    }
                } else {
                    startUrl
                }

                val canReuseInitial = !jumpingToDifferentStart &&
                    isInitialPayloadComplete &&
                    !initialPayload.isCloudflareChallenge &&
                    initialPayload.imageUrls.isNotEmpty()
                var currentPayload: ExtractedChapterPayload? = if (canReuseInitial) initialPayload else null
                val seedUrlsForFirst = if (!jumpingToDifferentStart && !initialPayload.isCloudflareChallenge) {
                    initialPayload.imageUrls
                } else {
                    emptyList()
                }
                val seedNextForFirst = if (!jumpingToDifferentStart) initialPayload.nextUrl else null

                var activeCookies = cookies
                var activeUa = userAgent
                val allowedRoot = UrlUtils.extractRootDomain(startUrl)

                for (idx in 1..count) {
                    coroutineContext.ensureActive()
                    waitIfPaused()
                    if (effectiveEndChapter != null && currentCh > effectiveEndChapter) {
                        break
                    }

                    val normCurrent = UrlUtils.stripFragmentAndTrailingSlash(currentUrl)
                    if (normCurrent != null && !visitedUrls.add(normCurrent) && idx > 1) {
                        stopMessage = "Reached last available chapter"
                        break
                    }

                    // Skip chapters that are already saved unless user opted to re-download
                    if (skipExisting && store.hasChapter(manhwaId, isPrivate, currentCh)) {
                        skipped++
                        if (idx < count) {
                            val nextCh = currentCh + 1
                            if (effectiveEndChapter != null && nextCh > effectiveEndChapter) break

                            val cleanCur = UrlUtils.stripFragmentAndTrailingSlash(currentUrl)
                            val storedNext = store.getChapterSourceUrl(manhwaId, isPrivate, nextCh)
                            val storedSkipped = store.getChapterSourceUrl(manhwaId, isPrivate, currentCh)
                            var nextUrl: String? = resolveNextUrl(currentUrl, currentPayload?.nextUrl, nextCh, allowedRoot)

                            if (nextUrl.isNullOrBlank() && !storedNext.isNullOrBlank() &&
                                UrlUtils.stripFragmentAndTrailingSlash(storedNext) != cleanCur
                            ) {
                                nextUrl = storedNext
                            }
                            if (nextUrl.isNullOrBlank() && !storedSkipped.isNullOrBlank()) {
                                val fromStored = resolveNextUrl(storedSkipped, null, nextCh, allowedRoot)
                                if (!fromStored.isNullOrBlank() &&
                                    UrlUtils.stripFragmentAndTrailingSlash(fromStored) != cleanCur
                                ) {
                                    nextUrl = fromStored
                                }
                            }
                            // Lightweight link-only probe (zero image downloads) for non-numeric URLs
                            if (nextUrl.isNullOrBlank()) {
                                _status.value = _status.value.copy(
                                    currentChapter = currentCh,
                                    chapterIndex = idx,
                                    queuedCount = (count - idx).coerceAtLeast(0),
                                    message = "Skipping Ch. $currentCh • finding Ch. $nextCh…"
                                )
                                val probeUrl = storedSkipped?.takeIf { UrlUtils.isHttpOrHttps(it) } ?: currentUrl
                                val fastProbe = HtmlPanelFetcher.tryFetch(
                                    url = probeUrl,
                                    chapterFallback = currentCh,
                                    adBlocker = adBlocker,
                                    userAgent = activeUa,
                                    desktopMode = desktopMode,
                                    allowedRoot = allowedRoot,
                                    minPanelsRequired = 0
                                )
                                if (fastProbe?.nextUrl != null) {
                                    nextUrl = resolveNextUrl(probeUrl, fastProbe.nextUrl, nextCh, allowedRoot)
                                    activeCookies = fastProbe.cookies ?: activeCookies
                                    activeUa = fastProbe.userAgent ?: activeUa
                                }
                                if (nextUrl.isNullOrBlank()) {
                                    if (hiddenWebView == null) {
                                        hiddenWebView = webExtractor.createHiddenWebView(
                                            userAgent = activeUa,
                                            desktopMode = desktopMode
                                        )
                                    }
                                    val wvProbe = webExtractor.loadAndExtract(
                                        webView = hiddenWebView,
                                        chapterNumber = currentCh,
                                        url = probeUrl,
                                        learnedNextPacked = learnedNextPacked,
                                        allowedRoot = allowedRoot,
                                        seedUrls = emptyList(),
                                        seedNextUrl = null,
                                        onUrlsDiscovered = {},
                                        onScanStatus = {}
                                    )
                                    if (wvProbe?.nextUrl != null) {
                                        nextUrl = resolveNextUrl(probeUrl, wvProbe.nextUrl, nextCh, allowedRoot)
                                    }
                                }
                            }

                            if (nextUrl.isNullOrBlank()) {
                                stopMessage = "Saved $completed chapter${if (completed == 1) "" else "s"} — couldn't find link after Ch. $currentCh"
                                stopIsError = completed == 0
                                break
                            }
                            currentUrl = nextUrl
                            currentCh = UrlUtils.extractChapterNumber(nextUrl) ?: nextCh
                            currentPayload = null
                            continue
                        } else {
                            break
                        }
                    }

                    val task = DownloadTask(
                        id = taskId(manhwaId, isPrivate, currentCh),
                        manhwaId = manhwaId,
                        isPrivate = isPrivate,
                        title = title,
                        chapter = currentCh,
                        sourceUrl = currentUrl,
                        compressionKey = compression.key,
                        state = DownloadTaskState.PREPARING
                    )
                    upsertTask(task)

                    // Try HTTP + HTML extraction before spawning a WebView.
                    if (currentPayload == null) {
                        _status.value = _status.value.copy(
                            currentChapter = currentCh,
                            chapterIndex = idx,
                            currentPage = 0,
                            totalPages = 0,
                            queuedCount = (count - idx).coerceAtLeast(0),
                            message = "Preparing Ch. $currentCh…"
                        )

                        val fast = HtmlPanelFetcher.tryFetch(
                            url = currentUrl,
                            chapterFallback = currentCh,
                            adBlocker = adBlocker,
                            userAgent = activeUa,
                            desktopMode = desktopMode,
                            allowedRoot = allowedRoot,
                            minPanelsRequired = 2
                        )
                        if (fast != null && fast.imageUrls.isNotEmpty()) {
                            val mergedUrls = PanelScriptAndDomParser.mergeUniqueUrls(
                                if (idx == 1) seedUrlsForFirst else emptyList(),
                                fast.imageUrls
                            )
                            currentPayload = ExtractedChapterPayload(
                                imageUrls = mergedUrls,
                                nextUrl = fast.nextUrl ?: if (idx == 1) seedNextForFirst else null,
                                isCloudflareChallenge = false,
                                prevUrl = fast.prevUrl
                            )
                            activeCookies = fast.cookies ?: activeCookies
                            activeUa = fast.userAgent ?: activeUa
                        }
                    }

                    // Fallback: silent background page fetch pipelined straight into concurrent OkHttp downloads
                    var pipelinedBytes: Long? = null
                    if (currentPayload == null) {
                        val safeBatch = pageBatchSize.coerceIn(1, 8)
                        _status.value = _status.value.copy(
                            currentChapter = currentCh,
                            chapterIndex = idx,
                            currentPage = 0,
                            totalPages = 0,
                            queuedCount = (count - idx).coerceAtLeast(0),
                            message = "Finding pages for Ch. $currentCh…"
                        )

                        if (hiddenWebView == null) {
                            hiddenWebView = webExtractor.createHiddenWebView(
                                userAgent = activeUa,
                                desktopMode = desktopMode
                            )
                        }
                        val activeWebView = hiddenWebView
                        val curHeadersRef = java.util.concurrent.atomic.AtomicReference<Pair<String?, String?>>(activeUa to activeCookies)
                        val pipeline = PipelinedChapterDownloader(
                            parentScope = this,
                            httpClient = httpClient,
                            store = store,
                            manhwaId = manhwaId,
                            isPrivate = isPrivate,
                            chapter = currentCh,
                            sourceUrl = currentUrl,
                            compression = compression,
                            batchSize = safeBatch,
                            waitIfPaused = { waitIfPaused() },
                            onProgress = { done, total, bytesSoFar ->
                                upsertTask(
                                    task.copy(
                                        state = DownloadTaskState.DOWNLOADING,
                                        pagesDone = done,
                                        pagesTotal = total,
                                        bytesSaved = bytesSoFar,
                                        updatedAtMs = System.currentTimeMillis()
                                    )
                                )
                                _status.value = _status.value.copy(
                                    currentPage = done,
                                    totalPages = total,
                                    message = "Downloading Ch. $currentCh ($done/$total)"
                                )
                            },
                            getHeaders = { curHeadersRef.get() }
                        )
                        val fetched = try {
                            webExtractor.loadAndExtract(
                                webView = activeWebView,
                                chapterNumber = currentCh,
                                url = currentUrl,
                                learnedNextPacked = learnedNextPacked,
                                allowedRoot = allowedRoot,
                                seedUrls = if (idx == 1) seedUrlsForFirst else emptyList(),
                                seedNextUrl = if (idx == 1) seedNextForFirst else null,
                                onUrlsDiscovered = { batch ->
                                    pipeline.enqueueUrls(batch)
                                },
                                onScanStatus = { msg ->
                                    if (pipeline.discoveredCount() == 0) {
                                        _status.value = _status.value.copy(message = msg)
                                    }
                                }
                            )
                        } catch (t: Throwable) {
                            pipeline.abort()
                            throw t
                        }
                        if (fetched == null) {
                            pipeline.abort()
                            failed++
                            upsertTask(
                                task.copy(
                                    state = DownloadTaskState.FAILED,
                                    errorMessage = "Timed out loading chapter",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                            if (count == 1) {
                                stopMessage = "Timed out loading Ch. $currentCh"
                                stopIsError = true
                                break
                            }
                            currentPayload = null
                            val nextUrl = resolveNextUrl(currentUrl, null, currentCh + 1, allowedRoot)
                            if (nextUrl.isNullOrBlank()) break
                            currentUrl = nextUrl
                            currentCh++
                            continue
                        }
                        if (fetched.isCloudflareChallenge) {
                            pipeline.abort()
                            failed++
                            upsertTask(
                                task.copy(
                                    state = DownloadTaskState.NEEDS_CHECK,
                                    errorMessage = "Verification required — open in Reader once, then retry",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                            stopMessage = "Verification required on Ch. $currentCh — open once, then retry"
                            stopIsError = true
                            break
                        }
                        currentPayload = fetched
                        activeCookies = withContext(Dispatchers.Main) {
                            runCatching { CookieManager.getInstance().getCookie(currentUrl) }.getOrNull()
                        } ?: activeCookies
                        activeUa = withContext(Dispatchers.Main) {
                            runCatching { activeWebView.settings.userAgentString }.getOrNull()
                        } ?: activeUa
                        curHeadersRef.set(activeUa to activeCookies)
                        if (fetched.imageUrls.isNotEmpty() || pipeline.discoveredCount() > 0) {
                            pipelinedBytes = pipeline.finish(fetched.imageUrls, commit = true)
                        } else {
                            pipeline.abort()
                        }
                    }

                    val urls = currentPayload.imageUrls
                    if (urls.isEmpty()) {
                        failed++
                        upsertTask(
                            task.copy(
                                state = if (currentPayload.isCloudflareChallenge) {
                                    DownloadTaskState.NEEDS_CHECK
                                } else {
                                    DownloadTaskState.FAILED
                                },
                                errorMessage = if (currentPayload.isCloudflareChallenge) {
                                    "Verification required"
                                } else {
                                    "No pages found"
                                },
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                        if (count == 1) {
                            stopMessage = if (currentPayload.isCloudflareChallenge) {
                                "Verification required — open once, then retry"
                            } else {
                                "No comic pages found on this chapter"
                            }
                            stopIsError = true
                            break
                        }
                    } else {
                        val safeBatch = pageBatchSize.coerceIn(1, 8)
                        val chBytes = if (pipelinedBytes != null) {
                            pipelinedBytes
                        } else {
                            upsertTask(
                                task.copy(
                                    state = DownloadTaskState.DOWNLOADING,
                                    pagesDone = 0,
                                    pagesTotal = urls.size,
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                            _status.value = _status.value.copy(
                                currentChapter = currentCh,
                                chapterIndex = idx,
                                currentPage = 0,
                                totalPages = urls.size,
                                queuedCount = (count - idx).coerceAtLeast(0),
                                message = "Downloading Ch. $currentCh (0/${urls.size})"
                            )

                            downloadSingleChapter(
                                manhwaId = manhwaId,
                                isPrivate = isPrivate,
                                chapter = currentCh,
                                sourceUrl = currentUrl,
                                imageUrls = urls,
                                userAgent = activeUa,
                                cookies = activeCookies,
                                compression = compression,
                                batchSize = safeBatch,
                                onPageProgress = { done, total, bytesSoFar ->
                                    upsertTask(
                                        task.copy(
                                            state = DownloadTaskState.DOWNLOADING,
                                            pagesDone = done,
                                            pagesTotal = total,
                                            bytesSaved = bytesSoFar,
                                            updatedAtMs = System.currentTimeMillis()
                                        )
                                    )
                                    _status.value = _status.value.copy(
                                        currentPage = done,
                                        totalPages = total,
                                        message = "Downloading Ch. $currentCh ($done/$total)"
                                    )
                                }
                            )
                        }
                        if (chBytes > 0L) {
                            completed++
                            totalSavedBytes += chBytes
                            upsertTask(
                                task.copy(
                                    state = DownloadTaskState.COMPLETED,
                                    pagesDone = urls.size,
                                    pagesTotal = urls.size,
                                    bytesSaved = chBytes,
                                    errorMessage = null,
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                        } else {
                            failed++
                            upsertTask(
                                task.copy(
                                    state = DownloadTaskState.FAILED,
                                    errorMessage = "Could not save pages",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                        }
                    }

                    if (idx < count) {
                        val nextCh = currentCh + 1
                        if (effectiveEndChapter != null && nextCh > effectiveEndChapter) break
                        val nextUrl = resolveNextUrl(
                            currentUrl = currentUrl,
                            extractedNext = currentPayload.nextUrl,
                            nextChapterNumber = nextCh,
                            allowedRoot = allowedRoot
                        )
                        if (nextUrl.isNullOrBlank()) {
                            stopMessage = "Saved $completed chapter${if (completed == 1) "" else "s"} — couldn't find next link"
                            break
                        }
                        currentUrl = nextUrl
                        currentCh = UrlUtils.extractChapterNumber(nextUrl) ?: nextCh
                        currentPayload = null
                        delay(CHAIN_DELAY_MS)
                    }
                }
            } finally {
                val wv = hiddenWebView
                if (wv != null) {
                    withContext(Dispatchers.Main) {
                        runCatching {
                            wv.stopLoading()
                            wv.loadUrl("about:blank")
                            wv.destroy()
                        }
                    }
                }
            }

            val finalMsg = stopMessage ?: buildString {
                if (completed == 0 && skipped > 0 && failed == 0) {
                    append("All $skipped chapter${if (skipped == 1) "" else "s"} already saved")
                } else {
                    append("Saved $completed chapter${if (completed == 1) "" else "s"}")
                    if (skipped > 0) append(" ($skipped already saved)")
                    if (failed > 0) append(" ($failed failed)")
                }
            }
            _status.value = DownloadQueueStatus(
                isRunning = false,
                manhwaId = manhwaId,
                isPrivate = isPrivate,
                title = title,
                totalChapters = count,
                completedChapters = completed,
                failedChapters = failed,
                savedBytes = totalSavedBytes,
                isPaused = false,
                queuedCount = 0,
                message = finalMsg,
                isError = stopIsError
            )
        }
    }

    fun pause() {
        if (!isRunning()) return
        isPausedFlag = true
        _status.value = _status.value.copy(isPaused = true, message = "Paused — tap Resume to continue")
        updateMatchingTasks(isPrivate = _status.value.isPrivate) { task ->
            if (task.state.isActive) task.copy(state = DownloadTaskState.PAUSED) else task
        }
    }

    fun resume() {
        if (!isRunning()) return
        isPausedFlag = false
        _status.value = _status.value.copy(isPaused = false, message = "Resuming Ch. ${_status.value.currentChapter}…")
        updateMatchingTasks(isPrivate = _status.value.isPrivate) { task ->
            if (task.state == DownloadTaskState.PAUSED) task.copy(state = DownloadTaskState.DOWNLOADING) else task
        }
    }

    fun togglePause() {
        if (isPausedFlag) resume() else pause()
    }

    fun retryTask(taskId: String, userAgent: String? = null, desktopMode: Boolean = false) {
        val task = (_publicTasks.value + _privateTasks.value).firstOrNull { it.id == taskId } ?: return
        upsertTask(
            task.copy(
                state = DownloadTaskState.QUEUED,
                errorMessage = null,
                retryCount = task.retryCount + 1,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        startDownloadQueue(
            manhwaId = task.manhwaId,
            isPrivate = task.isPrivate,
            title = task.title,
            startChapter = task.chapter,
            startUrl = task.sourceUrl,
            initialPayload = ExtractedChapterPayload(emptyList(), null, false),
            chapterCount = 1,
            userAgent = userAgent,
            cookies = null,
            learnedNextPacked = null,
            compression = CompressionPreset.fromKey(task.compressionKey),
            desktopMode = desktopMode,
            skipExisting = false
        )
    }

    fun removeTask(taskId: String) {
        synchronized(taskLock) {
            val nextPub = _publicTasks.value.filterNot { it.id == taskId }
            if (nextPub.size != _publicTasks.value.size) {
                _publicTasks.value = nextPub
                persistPublicTasksAsync(nextPub)
                return
            }
            _privateTasks.value = _privateTasks.value.filterNot { it.id == taskId }
        }
    }

    fun clearCompleted(isPrivate: Boolean) {
        synchronized(taskLock) {
            if (isPrivate) {
                _privateTasks.value = _privateTasks.value.filterNot { it.state == DownloadTaskState.COMPLETED }
            } else {
                val next = _publicTasks.value.filterNot { it.state == DownloadTaskState.COMPLETED }
                _publicTasks.value = next
                persistPublicTasksAsync(next)
            }
        }
    }

    fun cancel() {
        val prev = _status.value
        isPausedFlag = false
        activeJob?.cancel()
        activeJob = null
        if (prev.isRunning) {
            updateMatchingTasks(prev.isPrivate) { task ->
                if (task.state.isActive) task.copy(state = DownloadTaskState.PAUSED, errorMessage = "Cancelled") else task
            }
            _status.value = prev.copy(
                isRunning = false,
                isPaused = false,
                message = "Download cancelled"
            )
        }
    }

    fun cancelPrivateIfRunning() {
        if (_status.value.isPrivate) {
            isPausedFlag = false
            activeJob?.cancel()
            activeJob = null
            _status.value = DownloadQueueStatus()
        }
        synchronized(taskLock) {
            _privateTasks.value = emptyList()
        }
    }

    fun dismissStatus() {
        if (!_status.value.isRunning) {
            _status.value = DownloadQueueStatus()
        }
    }

    private suspend fun waitIfPaused() {
        while (isPausedFlag) {
            coroutineContext.ensureActive()
            delay(250L)
        }
    }

    private fun upsertTask(task: DownloadTask) {
        synchronized(taskLock) {
            val flow = if (task.isPrivate) _privateTasks else _publicTasks
            val current = flow.value
            val idx = current.indexOfFirst { it.id == task.id }
            val updated = if (idx >= 0) {
                current.toMutableList().apply { set(idx, task) }
            } else {
                listOf(task) + current
            }
            flow.value = updated
            if (!task.isPrivate) {
                persistPublicTasksAsync(updated)
            }
        }
    }

    private fun updateMatchingTasks(isPrivate: Boolean, transform: (DownloadTask) -> DownloadTask) {
        synchronized(taskLock) {
            val flow = if (isPrivate) _privateTasks else _publicTasks
            val updated = flow.value.map(transform)
            flow.value = updated
            if (!isPrivate) {
                persistPublicTasksAsync(updated)
            }
        }
    }

    private fun persistPublicTasksAsync(tasks: List<DownloadTask>) {
        val snapshot = tasks.toList()
        scope.launch { queueStore.savePublicTasks(snapshot) }
    }

    private fun resolveNextUrl(
        currentUrl: String,
        extractedNext: String?,
        nextChapterNumber: Int,
        allowedRoot: String?
    ): String? {
        val cleanCur = UrlUtils.stripFragmentAndTrailingSlash(currentUrl)
        if (!extractedNext.isNullOrBlank()) {
            val cleanNext = UrlUtils.stripFragmentAndTrailingSlash(extractedNext)
            val nextRoot = UrlUtils.extractRootDomain(extractedNext)
            if (cleanNext != cleanCur && (allowedRoot == null || nextRoot == allowedRoot)) {
                return extractedNext
            }
        }
        val replaced = UrlUtils.replaceChapterInUrl(currentUrl, nextChapterNumber)
        return if (UrlUtils.stripFragmentAndTrailingSlash(replaced) != cleanCur) replaced else null
    }

    private suspend fun downloadSingleChapter(
        manhwaId: Long,
        isPrivate: Boolean,
        chapter: Int,
        sourceUrl: String,
        imageUrls: List<String>,
        userAgent: String?,
        cookies: String?,
        compression: CompressionPreset,
        batchSize: Int = 1,
        onPageProgress: (done: Int, total: Int, bytesSoFar: Long) -> Unit
    ): Long {
        val tmpDir = store.beginChapterWrite(manhwaId, isPrivate, chapter)
        var savedCount = 0
        var totalBytes = 0L

        return try {
            val safeBatch = batchSize.coerceIn(1, 8)
            if (safeBatch <= 1) {
                for ((index, imgUrl) in imageUrls.withIndex()) {
                    coroutineContext.ensureActive()
                    waitIfPaused()
                    val raw = ImageFetchRetry.fetchWithRetry(httpClient, imgUrl, userAgent, cookies, sourceUrl)
                    if (raw != null && ImageFetchRetry.isValidImageBytes(raw)) {
                        val processed = WebpCompressor.compressIfSmaller(raw, compression)
                        totalBytes += store.writePage(tmpDir, savedCount, processed, isPrivate)
                        savedCount++
                    }
                    onPageProgress(index + 1, imageUrls.size, totalBytes)
                }
            } else {
                val downloadSemaphore = Semaphore(safeBatch)
                val compressLimit = if (safeBatch <= 2) 2 else 3
                val compressSemaphore = Semaphore(compressLimit)
                val writeMutex = Mutex()
                val doneCounter = AtomicInteger(0)
                val pendingResults = HashMap<Int, ByteArray>()
                val finishedFlags = BooleanArray(imageUrls.size)
                var nextWriteIndex = 0

                suspend fun flushReady() {
                    while (nextWriteIndex < imageUrls.size && finishedFlags[nextWriteIndex]) {
                        val bytes = pendingResults.remove(nextWriteIndex)
                        if (bytes != null) {
                            totalBytes += store.writePage(tmpDir, savedCount, bytes, isPrivate)
                            savedCount++
                        }
                        nextWriteIndex++
                    }
                }

                coroutineScope {
                    imageUrls.mapIndexed { idx, imgUrl ->
                        launch {
                            waitIfPaused()
                            val raw = downloadSemaphore.withPermit {
                                coroutineContext.ensureActive()
                                ImageFetchRetry.fetchWithRetry(httpClient, imgUrl, userAgent, cookies, sourceUrl)
                            }
                            val processed = if (raw != null && ImageFetchRetry.isValidImageBytes(raw)) {
                                compressSemaphore.withPermit {
                                    coroutineContext.ensureActive()
                                    withContext(Dispatchers.Default) {
                                        WebpCompressor.compressIfSmaller(raw, compression)
                                    }
                                }
                            } else {
                                null
                            }
                            val bytesSnapshot = writeMutex.withLock {
                                if (processed != null) pendingResults[idx] = processed
                                finishedFlags[idx] = true
                                flushReady()
                                totalBytes
                            }
                            onPageProgress(doneCounter.incrementAndGet(), imageUrls.size, bytesSnapshot)
                        }
                    }
                }
            }

            if (savedCount > 0) {
                store.commitChapter(
                    tmpDir = tmpDir,
                    manhwaId = manhwaId,
                    isPrivate = isPrivate,
                    chapter = chapter,
                    pageCount = savedCount,
                    totalBytes = totalBytes,
                    sourceUrl = sourceUrl
                )
                totalBytes
            } else {
                store.abortChapter(tmpDir)
                0L
            }
        } catch (e: Exception) {
            store.abortChapter(tmpDir)
            throw e
        }
    }

    private fun taskId(manhwaId: Long, isPrivate: Boolean, chapter: Int): String =
        "${if (isPrivate) "p" else "m"}_${manhwaId}_$chapter"

    companion object {
        const val MAX_CHAIN_CHAPTERS = 100
        private const val CHAIN_DELAY_MS = 1_600L
    }
}
