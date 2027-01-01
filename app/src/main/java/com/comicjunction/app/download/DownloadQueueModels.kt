package com.comicjunction.app.download

import androidx.compose.runtime.Immutable

enum class DownloadTaskState(val label: String) {
    QUEUED("Queued"),
    PREPARING("Preparing"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Saved"),
    FAILED("Failed"),
    NEEDS_CHECK("Needs check");

    val isActive: Boolean
        get() = this == PREPARING || this == DOWNLOADING

    val isPending: Boolean
        get() = this == QUEUED || this == PREPARING || this == DOWNLOADING

    val isRetryable: Boolean
        get() = this == FAILED || this == NEEDS_CHECK

    companion object {
        fun fromName(raw: String?): DownloadTaskState =
            entries.firstOrNull { it.name == raw } ?: PAUSED
    }
}

@Immutable
data class DownloadTask(
    val id: String,
    val manhwaId: Long,
    val isPrivate: Boolean,
    val title: String,
    val chapter: Int,
    val sourceUrl: String,
    val compressionKey: String = CompressionPreset.BALANCED.key,
    val state: DownloadTaskState = DownloadTaskState.QUEUED,
    val pagesDone: Int = 0,
    val pagesTotal: Int = 0,
    val bytesSaved: Long = 0L,
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs
) {
    val progressFraction: Float
        get() = when {
            state == DownloadTaskState.COMPLETED -> 1f
            pagesTotal <= 0 -> 0f
            else -> (pagesDone.toFloat() / pagesTotal.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Pure Kotlin TSV codec for persisting **public-only** download tasks across restarts.
 * Avoids Android `org.json` stubs so queue serialization is directly JVM unit-testable.
 */
object DownloadQueueCodec {
    private const val HEADER = "CJDLQ1"

    fun encodePublicTasks(tasks: List<DownloadTask>): String = buildString {
        append(HEADER).append('\n')
        for (t in tasks) {
            if (t.isPrivate || t.state == DownloadTaskState.COMPLETED) continue
            append(esc(t.id)).append('\t')
            append(t.manhwaId).append('\t')
            append(esc(t.title)).append('\t')
            append(t.chapter).append('\t')
            append(esc(t.sourceUrl)).append('\t')
            append(esc(t.compressionKey)).append('\t')
            append(t.state.name).append('\t')
            append(t.pagesDone).append('\t')
            append(t.pagesTotal).append('\t')
            append(t.bytesSaved).append('\t')
            append(esc(t.errorMessage.orEmpty())).append('\t')
            append(t.retryCount).append('\t')
            append(t.createdAtMs).append('\t')
            append(t.updatedAtMs)
            append('\n')
        }
    }

    fun decodePublicTasks(raw: String, restoreActiveAsPaused: Boolean = true): List<DownloadTask> {
        val lines = raw.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.isEmpty() || lines.first() != HEADER) return emptyList()

        val result = ArrayList<DownloadTask>()
        for (line in lines.drop(1)) {
            val parts = line.split('\t')
            if (parts.size < 14) continue
            val id = unesc(parts[0])
            val manhwaId = parts[1].toLongOrNull() ?: continue
            val title = unesc(parts[2])
            val chapter = parts[3].toIntOrNull() ?: continue
            val sourceUrl = unesc(parts[4])
            val compressionKey = unesc(parts[5]).ifBlank { CompressionPreset.BALANCED.key }
            val parsedState = DownloadTaskState.fromName(parts[6])
            val restoredState = if (restoreActiveAsPaused && parsedState.isPending) {
                DownloadTaskState.PAUSED
            } else {
                parsedState
            }
            val pagesDone = parts[7].toIntOrNull()?.coerceAtLeast(0) ?: 0
            val pagesTotal = parts[8].toIntOrNull()?.coerceAtLeast(0) ?: 0
            val bytesSaved = parts[9].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val errorMsg = unesc(parts[10]).ifBlank { null }
            val retryCount = parts[11].toIntOrNull()?.coerceAtLeast(0) ?: 0
            val createdAt = parts[12].toLongOrNull() ?: 0L
            val updatedAt = parts[13].toLongOrNull() ?: createdAt

            if (id.isBlank() || sourceUrl.isBlank()) continue
            result.add(
                DownloadTask(
                    id = id,
                    manhwaId = manhwaId,
                    isPrivate = false,
                    title = title,
                    chapter = chapter,
                    sourceUrl = sourceUrl,
                    compressionKey = compressionKey,
                    state = restoredState,
                    pagesDone = pagesDone,
                    pagesTotal = pagesTotal,
                    bytesSaved = bytesSaved,
                    errorMessage = errorMsg,
                    retryCount = retryCount,
                    createdAtMs = createdAt,
                    updatedAtMs = updatedAt
                )
            )
        }
        return result
    }

    private fun esc(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
    }

    private fun unesc(s: String): String = buildString(s.length) {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    '\\' -> append('\\')
                    't' -> append('\t')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    else -> append(s[i + 1])
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}
