package com.comicjunction.app.download

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Atomically persists **public-only** unfinished/failed download tasks to `filesDir/download_queue.txt`.
 * Private Hub tasks are filtered out by [DownloadQueueCodec.encodePublicTasks] and never touch disk.
 */
class DownloadQueueStore(context: Context) {
    private val queueFile = File(context.applicationContext.filesDir, FILE_NAME)
    private val tempFile = File(context.applicationContext.filesDir, "$FILE_NAME.tmp")

    suspend fun loadPublicTasks(): List<DownloadTask> = withContext(Dispatchers.IO) {
        runCatching {
            if (!queueFile.exists()) return@runCatching emptyList()
            DownloadQueueCodec.decodePublicTasks(
                raw = queueFile.readText(Charsets.UTF_8),
                restoreActiveAsPaused = true
            )
        }.getOrDefault(emptyList())
    }

    suspend fun savePublicTasks(tasks: List<DownloadTask>) = withContext(Dispatchers.IO) {
        runCatching {
            val publicPending = tasks.filter { !it.isPrivate && it.state != DownloadTaskState.COMPLETED }
            if (publicPending.isEmpty()) {
                if (queueFile.exists()) queueFile.delete()
                if (tempFile.exists()) tempFile.delete()
                return@runCatching
            }
            tempFile.writeText(DownloadQueueCodec.encodePublicTasks(publicPending), Charsets.UTF_8)
            if (queueFile.exists()) queueFile.delete()
            if (!tempFile.renameTo(queueFile)) {
                queueFile.writeText(tempFile.readText(Charsets.UTF_8), Charsets.UTF_8)
                tempFile.delete()
            }
        }
    }

    companion object {
        private const val FILE_NAME = "download_queue.txt"
    }
}
