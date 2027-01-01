package com.comicjunction.app.download

import com.comicjunction.app.mangadex.MangaDexAtHomePayload
import com.comicjunction.app.mangadex.MangaDexFeedResult
import com.comicjunction.app.mangadex.MangaDexReaderClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.coroutines.coroutineContext

internal class MangaDexDownloadRunner(
    private val store: OfflineChapterStore,
    private val scope: CoroutineScope,
    private val httpClient: () -> OkHttpClient,
    private val updateStatus: ((DownloadQueueStatus) -> DownloadQueueStatus) -> Unit,
    private val setStatus: (DownloadQueueStatus) -> Unit,
    private val onTaskUpsert: (DownloadTask) -> Unit = {},
    private val isPausedCheck: () -> Boolean = { false }
) {
    suspend fun runQueue(
        manhwaId: Long,
        isPrivate: Boolean,
        title: String,
        startChapter: Int,
        endChapter: Int?,
        startUrl: String,
        count: Int,
        compression: CompressionPreset,
        skipExisting: Boolean = true
    ) {
        var completed = 0
        var failed = 0
        var skipped = 0
        var totalSavedBytes = 0L

        updateStatus { it.copy(message = "Loading chapter list…") }

        val mangaId = MangaDexReaderClient.resolveMangaId(startUrl).getOrElse { err ->
            setStatus(
                DownloadQueueStatus(
                    isRunning = false,
                    manhwaId = manhwaId,
                    isPrivate = isPrivate,
                    title = title,
                    message = err.message ?: "Could not load MangaDex series",
                    isError = true
                )
            )
            return
        }

        val feedResult = MangaDexReaderClient.fetchEnglishFeed(mangaId, useCache = true)
        val chapters = when (feedResult) {
            is MangaDexFeedResult.Success -> feedResult.chapters
            is MangaDexFeedResult.NoEnglishChapters -> {
                setStatus(
                    DownloadQueueStatus(
                        isRunning = false,
                        manhwaId = manhwaId,
                        isPrivate = isPrivate,
                        title = title,
                        message = "No English chapters on MangaDex — try Search Sources",
                        isError = true
                    )
                )
                return
            }
            is MangaDexFeedResult.Failure -> {
                setStatus(
                    DownloadQueueStatus(
                        isRunning = false,
                        manhwaId = manhwaId,
                        isPrivate = isPrivate,
                        title = title,
                        message = feedResult.message,
                        isError = true
                    )
                )
                return
            }
        }

        val slice = if (endChapter != null) {
            chapters
                .filter { it.chapterNumber in startChapter..endChapter }
                .take(ChapterDownloadManager.MAX_CHAIN_CHAPTERS)
        } else {
            val startIdx = MangaDexReaderClient.findChapterIndex(chapters, startUrl, startChapter)
            if (startIdx < 0) emptyList() else chapters.drop(startIdx).take(count)
        }
        if (slice.isEmpty()) {
            val errMsg = if (endChapter != null) {
                "No English chapters found in Ch. $startChapter–$endChapter"
            } else {
                "No matching English chapter found"
            }
            setStatus(
                DownloadQueueStatus(
                    isRunning = false,
                    manhwaId = manhwaId,
                    isPrivate = isPrivate,
                    title = title,
                    message = errMsg,
                    isError = true
                )
            )
            return
        }

        val filteredSlice = if (skipExisting) {
            slice.filter { ch ->
                val exists = store.hasChapter(manhwaId, isPrivate, ch.chapterNumber)
                if (exists) skipped++
                !exists
            }
        } else {
            slice
        }
        if (filteredSlice.isEmpty()) {
            setStatus(
                DownloadQueueStatus(
                    isRunning = false,
                    manhwaId = manhwaId,
                    isPrivate = isPrivate,
                    title = title,
                    totalChapters = slice.size,
                    message = "All ${slice.size} selected chapters are already saved"
                )
            )
            return
        }

        val queuedTasks = filteredSlice.map { chInfo ->
            DownloadTask(
                id = "${if (isPrivate) "p" else "m"}_${manhwaId}_${chInfo.chapterNumber}",
                manhwaId = manhwaId,
                isPrivate = isPrivate,
                title = title,
                chapter = chInfo.chapterNumber,
                sourceUrl = chInfo.webUrl,
                compressionKey = compression.key,
                state = DownloadTaskState.QUEUED,
                pagesTotal = chInfo.pages
            ).also(onTaskUpsert)
        }

        val useDataSaver = compression != CompressionPreset.ORIGINAL
        val effectiveCompression = when (compression) {
            CompressionPreset.BALANCED -> CompressionPreset.ORIGINAL
            else -> compression
        }

        val client = httpClient()
        for ((offsetIdx, chInfo) in filteredSlice.withIndex()) {
            coroutineContext.ensureActive()
            while (isPausedCheck()) {
                coroutineContext.ensureActive()
                delay(250L)
            }
            val idx = offsetIdx + 1
            val chNum = chInfo.chapterNumber
            val task = queuedTasks[offsetIdx]

            onTaskUpsert(task.copy(state = DownloadTaskState.PREPARING, updatedAtMs = System.currentTimeMillis()))
            updateStatus {
                it.copy(
                    currentChapter = chNum,
                    chapterIndex = idx,
                    totalChapters = filteredSlice.size,
                    currentPage = 0,
                    totalPages = chInfo.pages,
                    queuedCount = (filteredSlice.size - idx).coerceAtLeast(0),
                    message = "Preparing Ch. ${chInfo.chapterRaw}…"
                )
            }

            val initialPayload = MangaDexReaderClient.fetchAtHomePages(chInfo.id, useDataSaver).getOrNull()
            if (initialPayload == null || initialPayload.imageUrls.isEmpty()) {
                failed++
                onTaskUpsert(
                    task.copy(
                        state = DownloadTaskState.FAILED,
                        errorMessage = "Could not load chapter pages",
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                continue
            }
            var activePayload: MangaDexAtHomePayload = initialPayload

            val tmpDir = store.beginChapterWrite(manhwaId, isPrivate, chNum)
            var savedPages = 0
            var chBytes = 0L
            var refreshedNodeOnce = false

            try {
                val totalExpectedPages = activePayload.imageUrls.size
                onTaskUpsert(
                    task.copy(
                        state = DownloadTaskState.DOWNLOADING,
                        pagesDone = 0,
                        pagesTotal = totalExpectedPages,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                for (pIdx in 0 until totalExpectedPages) {
                    coroutineContext.ensureActive()
                    while (isPausedCheck()) {
                        coroutineContext.ensureActive()
                        delay(250L)
                    }
                    val imgUrl = activePayload.imageUrls.getOrNull(pIdx) ?: continue
                    val t0 = System.currentTimeMillis()
                    var bytes = ImageFetchRetry.fetchWithRetry(
                        httpClient = client,
                        url = imgUrl,
                        userAgent = MangaDexReaderClient.USER_AGENT,
                        cookies = null,
                        refererUrl = "https://mangadex.org/"
                    )
                    var usedUrl = imgUrl

                    if ((bytes == null || !ImageFetchRetry.isValidImageBytes(bytes)) && !refreshedNodeOnce) {
                        refreshedNodeOnce = true
                        val fresh = MangaDexReaderClient.fetchAtHomePages(chInfo.id, useDataSaver).getOrNull()
                        val altUrl = fresh?.imageUrls?.getOrNull(pIdx)
                        if (fresh != null && !altUrl.isNullOrBlank()) {
                            activePayload = fresh
                            usedUrl = altUrl
                            bytes = ImageFetchRetry.fetchWithRetry(
                                httpClient = client,
                                url = altUrl,
                                userAgent = MangaDexReaderClient.USER_AGENT,
                                cookies = null,
                                refererUrl = "https://mangadex.org/"
                            )
                        }
                    }

                    val elapsed = System.currentTimeMillis() - t0
                    val validBytes = bytes?.takeIf { ImageFetchRetry.isValidImageBytes(it) }
                    scope.launch {
                        MangaDexReaderClient.reportAtHomeDelivery(
                            imageUrl = usedUrl,
                            success = validBytes != null,
                            bytes = validBytes?.size ?: 0,
                            durationMs = elapsed
                        )
                    }

                    if (validBytes != null) {
                        val processed = WebpCompressor.compressIfSmaller(validBytes, effectiveCompression)
                        chBytes += store.writePage(tmpDir, savedPages, processed, isPrivate)
                        savedPages++
                    }

                    val done = pIdx + 1
                    onTaskUpsert(
                        task.copy(
                            state = DownloadTaskState.DOWNLOADING,
                            pagesDone = done,
                            pagesTotal = totalExpectedPages,
                            bytesSaved = chBytes,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    updateStatus {
                        it.copy(
                            currentPage = done,
                            totalPages = totalExpectedPages,
                            message = "Downloading Ch. ${chInfo.chapterRaw} ($done/$totalExpectedPages)"
                        )
                    }
                }

                if (savedPages > 0) {
                    store.commitChapter(
                        tmpDir = tmpDir,
                        manhwaId = manhwaId,
                        isPrivate = isPrivate,
                        chapter = chNum,
                        pageCount = savedPages,
                        totalBytes = chBytes,
                        sourceUrl = chInfo.webUrl
                    )
                    completed++
                    totalSavedBytes += chBytes
                    onTaskUpsert(
                        task.copy(
                            state = DownloadTaskState.COMPLETED,
                            pagesDone = savedPages,
                            pagesTotal = totalExpectedPages,
                            bytesSaved = chBytes,
                            errorMessage = null,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                } else {
                    runCatching { tmpDir.deleteRecursively() }
                    failed++
                    onTaskUpsert(
                        task.copy(
                            state = DownloadTaskState.FAILED,
                            errorMessage = "No valid pages saved",
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            } catch (e: Exception) {
                runCatching { tmpDir.deleteRecursively() }
                onTaskUpsert(
                    task.copy(
                        state = DownloadTaskState.PAUSED,
                        errorMessage = "Interrupted",
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                throw e
            }

            if (offsetIdx < filteredSlice.lastIndex) {
                delay(1_200L)
            }
        }

        val finalMsg = buildString {
            append("Saved $completed chapter${if (completed == 1) "" else "s"}")
            if (skipped > 0) append(" ($skipped already saved)")
            if (failed > 0) append(" ($failed failed)")
        }
        setStatus(
            DownloadQueueStatus(
                isRunning = false,
                manhwaId = manhwaId,
                isPrivate = isPrivate,
                title = title,
                totalChapters = filteredSlice.size,
                completedChapters = completed,
                failedChapters = failed,
                savedBytes = totalSavedBytes,
                queuedCount = 0,
                message = finalMsg,
                isError = completed == 0 && failed > 0
            )
        )
    }
}
