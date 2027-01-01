package com.comicjunction.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.data.ExportQuality
import com.comicjunction.app.data.SettingsState
import com.comicjunction.app.download.ChapterDownloadManager
import com.comicjunction.app.download.ChapterExporter
import com.comicjunction.app.download.CompressionPreset
import com.comicjunction.app.download.ExportHistoryStore
import com.comicjunction.app.download.ExportResultSummary as ChapterExportResultSummary
import com.comicjunction.app.download.ExtractedChapterPayload
import com.comicjunction.app.download.OfflineChapterInfo
import com.comicjunction.app.download.OfflineChapterStore
import com.comicjunction.app.download.PublicOfflineStats
import com.comicjunction.app.ui.OfflineReaderSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

internal class OfflineDownloadController(
    private val application: Application,
    private val scope: CoroutineScope,
    private val settings: StateFlow<SettingsState>,
    private val downloadManager: ChapterDownloadManager,
    private val offlineStore: OfflineChapterStore,
    private val exportHistoryStore: ExportHistoryStore,
    private val offlineSession: MutableStateFlow<OfflineReaderSession?>,
    private val getLearnedNextSelector: (isPrivate: Boolean, rootDomain: String?) -> String?,
    private val onChapterOpened: (manhwaId: Long, isPrivate: Boolean, chapter: Int, sourceUrl: String?) -> Unit
) {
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
    ) {
        val rootDomain = UrlUtils.extractRootDomain(currentUrl)
        val learnedNext = getLearnedNextSelector(isPrivate, rootDomain)
        val currentSettings = settings.value
        val preset = CompressionPreset.fromKey(currentSettings.downloadCompressionKey)
        val batchSize = if (currentSettings.fastDownloadEnabled) {
            currentSettings.fastDownloadConcurrency.coerceIn(2, 8)
        } else {
            1
        }
        downloadManager.startDownloadQueue(
            manhwaId = manhwaId,
            isPrivate = isPrivate,
            title = title,
            startChapter = chapter,
            startUrl = currentUrl,
            initialPayload = initialPayload,
            chapterCount = chapterCount,
            userAgent = userAgent,
            cookies = cookies,
            learnedNextPacked = learnedNext,
            compression = preset,
            desktopMode = currentSettings.desktopModeEnabled,
            endChapter = endChapter,
            isInitialPayloadComplete = isInitialPayloadComplete,
            pageBatchSize = batchSize,
            skipExisting = skipExisting
        )
    }

    fun togglePauseDownloads() = downloadManager.togglePause()

    fun pauseDownloads() = downloadManager.pause()

    fun resumeDownloads() = downloadManager.resume()

    fun retryDownloadTask(taskId: String) =
        downloadManager.retryTask(taskId, desktopMode = settings.value.desktopModeEnabled)

    fun removeDownloadTask(taskId: String) = downloadManager.removeTask(taskId)

    fun clearCompletedDownloads(isPrivate: Boolean) = downloadManager.clearCompleted(isPrivate)

    fun cancelDownloads() = downloadManager.cancel()

    fun dismissDownloadStatus() = downloadManager.dismissStatus()

    suspend fun listOfflineChapters(manhwaId: Long, isPrivate: Boolean): List<OfflineChapterInfo> =
        offlineStore.listChapters(manhwaId, isPrivate)

    suspend fun exportPublicOfflineChapters(
        manhwaId: Long,
        title: String,
        chapters: List<Int>,
        targetUri: Uri,
        onProgress: (String) -> Unit
    ): Result<ChapterExportResultSummary> {
        val quality = ExportQuality.fromKey(settings.value.exportQualityKey)
        val result = ChapterExporter.exportPublicChaptersPdf(
            context = application,
            store = offlineStore,
            manhwaId = manhwaId,
            title = title,
            chapters = chapters,
            targetUri = targetUri,
            exportQuality = quality,
            onProgress = onProgress
        )
        result.onSuccess { summary ->
            exportHistoryStore.addEntry(
                title = title,
                chaptersLabel = summary.chaptersLabel,
                pageCount = summary.pageCount,
                bytesWritten = summary.bytesWritten,
                password = summary.password
            )
        }
        return result
    }

    fun deleteExportHistoryEntry(id: String) {
        scope.launch { exportHistoryStore.deleteEntry(id) }
    }

    fun clearExportHistory() {
        scope.launch { exportHistoryStore.clearAll() }
    }

    fun openOfflineReader(manhwaId: Long, isPrivate: Boolean, title: String, chapter: Int) {
        scope.launch {
            val chapters = offlineStore.listChapters(manhwaId, isPrivate)
            if (chapters.isEmpty()) return@launch
            val chosen = if (chapters.any { it.chapter == chapter }) chapter else chapters.last().chapter
            val chosenUrl = chapters.firstOrNull { it.chapter == chosen }?.sourceUrl
                ?.takeIf { it.isNotBlank() }
                ?: offlineStore.getChapterSourceUrl(manhwaId, isPrivate, chosen)
            offlineSession.value = OfflineReaderSession(
                manhwaId = manhwaId,
                isPrivate = isPrivate,
                title = title,
                chapter = chosen,
                availableChapters = chapters
            )
            onChapterOpened(manhwaId, isPrivate, chosen, chosenUrl)
        }
    }

    fun selectOfflineChapter(chapter: Int) {
        val current = offlineSession.value ?: return
        offlineSession.value = current.copy(chapter = chapter)
        val url = current.availableChapters.firstOrNull { it.chapter == chapter }?.sourceUrl
            ?.takeIf { it.isNotBlank() }
            ?: offlineStore.getChapterSourceUrl(current.manhwaId, current.isPrivate, chapter)
        onChapterOpened(current.manhwaId, current.isPrivate, chapter, url)
    }

    fun closeOfflineReader() {
        offlineSession.value = null
    }

    fun getPublicOfflinePages(manhwaId: Long, chapter: Int): List<File> =
        offlineStore.getPublicPageFiles(manhwaId, chapter)

    fun getPrivateOfflinePageNames(manhwaId: Long, chapter: Int): List<String> =
        offlineStore.getPrivatePageFileNames(manhwaId, chapter)

    suspend fun loadPrivateOfflinePageBytes(manhwaId: Long, chapter: Int, fileName: String): ByteArray? =
        offlineStore.loadDecryptedPrivatePage(manhwaId, chapter, fileName)

    suspend fun deleteOfflineChapter(manhwaId: Long, isPrivate: Boolean, chapter: Int) {
        offlineStore.deleteChapter(manhwaId, isPrivate, chapter)
        val active = offlineSession.value
        if (active != null && active.manhwaId == manhwaId && active.isPrivate == isPrivate) {
            val remaining = offlineStore.listChapters(manhwaId, isPrivate)
            if (remaining.isEmpty()) {
                offlineSession.value = null
            } else {
                val nextCh = if (remaining.any { it.chapter == active.chapter }) {
                    active.chapter
                } else {
                    remaining.firstOrNull { it.chapter > active.chapter }?.chapter
                        ?: remaining.last().chapter
                }
                offlineSession.value = active.copy(chapter = nextCh, availableChapters = remaining)
            }
        }
    }

    suspend fun deleteSeriesOfflineDownloads(manhwaId: Long, isPrivate: Boolean) {
        offlineStore.deleteSeriesDownloads(manhwaId, isPrivate)
        val active = offlineSession.value
        if (active != null && active.manhwaId == manhwaId && active.isPrivate == isPrivate) {
            offlineSession.value = null
        }
    }

    suspend fun loadPublicOfflineStats(): PublicOfflineStats = offlineStore.getPublicStats()

    suspend fun deleteAllPublicDownloads(): Long = offlineStore.deleteAllPublicDownloads()
}
