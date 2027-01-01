package com.comicjunction.app.download

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

/**
 * Pure-Kotlin helper that preserves strict discovery order and deduplicates streamed URL batches.
 */
internal object PipelineUrlQueue {
    fun filterNewOrdered(seen: MutableSet<String>, incoming: List<String>): List<String> {
        if (incoming.isEmpty()) return emptyList()
        val added = ArrayList<String>(incoming.size)
        for (raw in incoming) {
            val url = raw.trim()
            if (url.isNotEmpty() && seen.add(url)) {
                added.add(url)
            }
        }
        return added
    }
}

/**
 * Downloads and WebP-compresses pages in parallel while the hidden WebView discovers
 * URLs. Pages are written in discovery order to [tmpDir] and committed in [finish].
 */
internal class PipelinedChapterDownloader(
    parentScope: CoroutineScope,
    private val httpClient: OkHttpClient,
    private val store: OfflineChapterStore,
    private val manhwaId: Long,
    private val isPrivate: Boolean,
    private val chapter: Int,
    private val sourceUrl: String,
    private val compression: CompressionPreset,
    batchSize: Int,
    private val waitIfPaused: suspend () -> Unit,
    private val onProgress: (done: Int, total: Int, bytesSoFar: Long) -> Unit,
    private val getHeaders: () -> Pair<String?, String?>
) {
    private val safeBatch = batchSize.coerceIn(1, 8)
    private val downloadSemaphore = Semaphore(safeBatch)
    private val compressSemaphore = Semaphore(if (safeBatch <= 2) 2 else 3)
    private val pipelineJob = SupervisorJob(parentScope.coroutineContext[Job])
    private val pipelineScope = CoroutineScope(parentScope.coroutineContext + pipelineJob)

    private val lock = Any()
    private val seenUrls = LinkedHashSet<String>()
    private val pageJobs = ArrayList<Job>()
    private val doneCounter = AtomicInteger(0)

    private val writeMutex = Mutex()
    private val pendingResults = HashMap<Int, ByteArray>()
    private val finishedIndices = HashSet<Int>()
    private var nextWriteIndex = 0
    private var savedCount = 0
    private var totalBytes = 0L

    private var tmpDir: File? = null
    @Volatile private var aborted = false
    @Volatile private var finished = false

    fun discoveredCount(): Int = synchronized(lock) { seenUrls.size }
    fun completedCount(): Int = doneCounter.get()

    private suspend fun getOrCreateTmpDir(): File? = writeMutex.withLock {
        if (aborted) return@withLock null
        val existing = tmpDir
        if (existing != null) return@withLock existing
        val created = store.beginChapterWrite(manhwaId, isPrivate, chapter)
        tmpDir = created
        created
    }

    fun enqueueUrls(urls: List<String>) {
        if (aborted || finished || urls.isEmpty()) return
        val scheduled = ArrayList<Pair<Int, String>>()
        val totalNow: Int
        synchronized(lock) {
            if (aborted || finished) return
            val fresh = PipelineUrlQueue.filterNewOrdered(seenUrls, urls)
            if (fresh.isEmpty()) return
            val startIdx = seenUrls.size - fresh.size
            for (i in fresh.indices) {
                scheduled.add((startIdx + i) to fresh[i])
            }
            totalNow = seenUrls.size
        }

        for ((idx, imgUrl) in scheduled) {
            val job = pipelineScope.launch(Dispatchers.IO) {
                try {
                    coroutineContext.ensureActive()
                    waitIfPaused()
                    val dir = getOrCreateTmpDir() ?: return@launch
                    val (ua, cookies) = getHeaders()
                    val raw = downloadSemaphore.withPermit {
                        coroutineContext.ensureActive()
                        ImageFetchRetry.fetchWithRetry(httpClient, imgUrl, ua, cookies, sourceUrl)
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
                        if (!aborted) {
                            if (processed != null) pendingResults[idx] = processed
                            finishedIndices.add(idx)
                            flushReady(dir)
                        }
                        totalBytes
                    }
                    if (!aborted) {
                        onProgress(doneCounter.incrementAndGet(), discoveredCount(), bytesSnapshot)
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    val dir = writeMutex.withLock { tmpDir }
                    val bytesSnapshot = writeMutex.withLock {
                        if (!aborted && dir != null) {
                            finishedIndices.add(idx)
                            flushReady(dir)
                        }
                        totalBytes
                    }
                    if (!aborted) {
                        onProgress(doneCounter.incrementAndGet(), discoveredCount(), bytesSnapshot)
                    }
                }
            }
            synchronized(lock) {
                if (aborted) {
                    job.cancel()
                } else {
                    pageJobs.add(job)
                }
            }
        }
        if (scheduled.isNotEmpty()) {
            onProgress(doneCounter.get(), totalNow, totalBytes)
        }
    }

    private suspend fun flushReady(dir: File) {
        val total = discoveredCount()
        while (nextWriteIndex < total && nextWriteIndex in finishedIndices) {
            val bytes = pendingResults.remove(nextWriteIndex)
            if (bytes != null) {
                totalBytes += store.writePage(dir, savedCount, bytes, isPrivate)
                savedCount++
            }
            nextWriteIndex++
        }
    }

    suspend fun finish(finalUrls: List<String>, commit: Boolean): Long {
        if (!commit) {
            abort()
            return 0L
        }
        enqueueUrls(finalUrls)
        val jobsSnapshot = synchronized(lock) {
            finished = true
            pageJobs.toList()
        }
        for (job in jobsSnapshot) {
            job.join()
        }
        val dir = writeMutex.withLock { tmpDir } ?: return 0L
        val finalSaved: Int
        val finalBytes: Long
        writeMutex.withLock {
            flushReady(dir)
            finalSaved = savedCount
            finalBytes = totalBytes
        }
        pipelineJob.cancel()
        return if (finalSaved > 0) {
            store.commitChapter(
                tmpDir = dir,
                manhwaId = manhwaId,
                isPrivate = isPrivate,
                chapter = chapter,
                pageCount = finalSaved,
                totalBytes = finalBytes,
                sourceUrl = sourceUrl
            )
            finalBytes
        } else {
            store.abortChapter(dir)
            0L
        }
    }

    suspend fun abort() {
        val jobs = synchronized(lock) {
            aborted = true
            finished = true
            pageJobs.toList()
        }
        pipelineJob.cancel()
        for (job in jobs) {
            runCatching { job.cancelAndJoin() }
        }
        val dir = writeMutex.withLock {
            val d = tmpDir
            tmpDir = null
            d
        }
        if (dir != null) {
            runCatching { store.abortChapter(dir) }
        }
    }
}
