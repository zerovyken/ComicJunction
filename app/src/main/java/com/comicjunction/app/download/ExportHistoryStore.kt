package com.comicjunction.app.download

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

@Immutable
data class ExportHistoryEntry(
    val id: String,
    val title: String,
    val chaptersLabel: String,
    val pageCount: Int,
    val bytesWritten: Long,
    val password: String,
    val exportedAtMs: Long
)

/**
 * Persists a local list of exported **public** PDFs and their generated passwords inside
 * private app storage (`filesDir/export_history.json`) so users can always recover a password.
 */
class ExportHistoryStore(context: Context) {

    private val appContext = context.applicationContext
    private val historyFile: File
        get() = File(appContext.filesDir, FILE_NAME)

    private val _entries = MutableStateFlow<List<ExportHistoryEntry>>(emptyList())
    val entries: StateFlow<List<ExportHistoryEntry>> = _entries.asStateFlow()

    suspend fun loadAsync() = withContext(Dispatchers.IO) {
        val parsed = runCatching { readFromDisk() }.getOrDefault(emptyList())
        _entries.value = parsed
    }

    suspend fun addEntry(
        title: String,
        chaptersLabel: String,
        pageCount: Int,
        bytesWritten: Long,
        password: String
    ): ExportHistoryEntry = withContext(Dispatchers.IO) {
        val entry = ExportHistoryEntry(
            id = UUID.randomUUID().toString(),
            title = title,
            chaptersLabel = chaptersLabel,
            pageCount = pageCount,
            bytesWritten = bytesWritten,
            password = password,
            exportedAtMs = System.currentTimeMillis()
        )
        val current = _entries.value.ifEmpty { runCatching { readFromDisk() }.getOrDefault(emptyList()) }
        val updated = (listOf(entry) + current).take(MAX_ENTRIES)
        writeToDisk(updated)
        _entries.value = updated
        entry
    }

    suspend fun deleteEntry(id: String) = withContext(Dispatchers.IO) {
        val updated = _entries.value.filterNot { it.id == id }
        writeToDisk(updated)
        _entries.value = updated
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        runCatching { if (historyFile.exists()) historyFile.delete() }
        _entries.value = emptyList()
    }

    private fun readFromDisk(): List<ExportHistoryEntry> {
        val file = historyFile
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText(Charsets.UTF_8))
        val list = ArrayList<ExportHistoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            list.add(
                ExportHistoryEntry(
                    id = id,
                    title = obj.optString("title", "Untitled"),
                    chaptersLabel = obj.optString("chapters", ""),
                    pageCount = obj.optInt("pages", 0),
                    bytesWritten = obj.optLong("bytes", 0L),
                    password = obj.optString("password", ""),
                    exportedAtMs = obj.optLong("at", 0L)
                )
            )
        }
        return list.sortedByDescending { it.exportedAtMs }
    }

    private fun writeToDisk(entries: List<ExportHistoryEntry>) {
        val arr = JSONArray()
        for (entry in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("title", entry.title)
                    put("chapters", entry.chaptersLabel)
                    put("pages", entry.pageCount)
                    put("bytes", entry.bytesWritten)
                    put("password", entry.password)
                    put("at", entry.exportedAtMs)
                }
            )
        }
        historyFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    companion object {
        private const val FILE_NAME = "export_history.json"
        private const val MAX_ENTRIES = 200
    }
}
