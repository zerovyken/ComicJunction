package com.comicjunction.app.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

@Immutable
data class ScrollPosition(
    val index: Int = 0,
    val offset: Int = 0
)

/**
 * Stores per-series/chapter scroll positions.
 * Public library positions persist to `scroll_positions.json`.
 * Private Hub positions stay strictly in RAM (never written to disk).
 */
class ScrollPositionStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, FILE_NAME)
    private val mutex = Mutex()

    private val publicMap = LinkedHashMap<String, ScrollPosition>()
    private val privateRamMap = LinkedHashMap<String, ScrollPosition>()

    @Volatile
    private var loaded = false

    private fun key(manhwaId: Long, chapter: Int): String = "${manhwaId}_$chapter"

    suspend fun loadAsync() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (loaded) return@withContext
            readFromDisk()
            loaded = true
        }
    }

    fun getPosition(manhwaId: Long, isPrivate: Boolean, chapter: Int): ScrollPosition? {
        val k = key(manhwaId, chapter)
        return synchronized(this) {
            if (isPrivate) privateRamMap[k] else publicMap[k]
        }
    }

    suspend fun savePosition(
        manhwaId: Long,
        isPrivate: Boolean,
        chapter: Int,
        index: Int,
        offset: Int
    ) {
        val safeIdx = index.coerceAtLeast(0)
        val safeOff = offset.coerceAtLeast(0)
        val k = key(manhwaId, chapter)
        if (isPrivate) {
            synchronized(this) {
                privateRamMap[k] = ScrollPosition(safeIdx, safeOff)
                while (privateRamMap.size > MAX_ENTRIES) {
                    val oldest = privateRamMap.keys.firstOrNull() ?: break
                    privateRamMap.remove(oldest)
                }
            }
            return
        }
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!loaded) {
                    readFromDisk()
                    loaded = true
                }
                synchronized(this@ScrollPositionStore) {
                    publicMap[k] = ScrollPosition(safeIdx, safeOff)
                    while (publicMap.size > MAX_ENTRIES) {
                        val oldest = publicMap.keys.firstOrNull() ?: break
                        publicMap.remove(oldest)
                    }
                }
                writeToDisk()
            }
        }
    }

    suspend fun removeForSeries(manhwaId: Long, isPrivate: Boolean = false) {
        val prefix = "${manhwaId}_"
        if (isPrivate) {
            synchronized(this) {
                privateRamMap.keys.removeAll { it.startsWith(prefix) }
            }
            return
        }
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!loaded) {
                    readFromDisk()
                    loaded = true
                }
                val changed = synchronized(this@ScrollPositionStore) {
                    publicMap.keys.removeAll { it.startsWith(prefix) }
                }
                if (changed) writeToDisk()
            }
        }
    }

    fun clearPrivateRam() {
        synchronized(this) { privateRamMap.clear() }
    }

    private fun readFromDisk() {
        if (!file.exists()) return
        runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val keys = obj.keys()
            synchronized(this) {
                publicMap.clear()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optJSONObject(k) ?: continue
                    publicMap[k] = ScrollPosition(
                        index = v.optInt("i", 0).coerceAtLeast(0),
                        offset = v.optInt("o", 0).coerceAtLeast(0)
                    )
                }
            }
        }
    }

    private fun writeToDisk() {
        runCatching {
            val obj = JSONObject()
            synchronized(this) {
                publicMap.forEach { (k, v) ->
                    obj.put(k, JSONObject().put("i", v.index).put("o", v.offset))
                }
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(obj.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val FILE_NAME = "scroll_positions.json"
        private const val MAX_ENTRIES = 500
    }
}
