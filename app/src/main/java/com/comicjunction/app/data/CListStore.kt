package com.comicjunction.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import androidx.compose.runtime.Immutable
import java.util.UUID

/**
 * Custom playlist-style collection for the public Library (like YouTube playlists).
 * Strictly contains title, tags, and member series IDs — NO notes or reviews.
 */
@Immutable
data class CList(
    val id: String,
    val name: String,
    val tags: List<String> = emptyList(),
    val manhwaIds: List<Long> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

class CListStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, FILE_NAME)
    private val mutex = Mutex()

    private val _lists = MutableStateFlow<List<CList>>(emptyList())
    val lists: StateFlow<List<CList>> = _lists.asStateFlow()

    @Volatile
    private var loaded = false

    suspend fun loadAsync() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (loaded) return@withContext
            _lists.value = readFromDisk()
            loaded = true
        }
    }

    suspend fun createList(name: String, tags: List<String>, initialMemberIds: List<Long> = emptyList()): CList? {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null
        val cleanTags = sanitizeTags(tags)
        val now = System.currentTimeMillis()
        val created = CList(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            tags = cleanTags,
            manhwaIds = initialMemberIds.distinct(),
            createdAt = now,
            updatedAt = now
        )
        mutate { current -> current + created }
        return created
    }

    suspend fun updateList(id: String, name: String, tags: List<String>) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val cleanTags = sanitizeTags(tags)
        val now = System.currentTimeMillis()
        mutate { current ->
            current.map { list ->
                if (list.id == id) list.copy(name = cleanName, tags = cleanTags, updatedAt = now)
                else list
            }
        }
    }

    suspend fun deleteList(id: String) {
        mutate { current -> current.filterNot { it.id == id } }
    }

    suspend fun toggleMember(listId: String, manhwaId: Long) {
        val now = System.currentTimeMillis()
        mutate { current ->
            current.map { list ->
                if (list.id != listId) list
                else {
                    val nextMembers = if (manhwaId in list.manhwaIds) {
                        list.manhwaIds.filterNot { it == manhwaId }
                    } else {
                        list.manhwaIds + manhwaId
                    }
                    list.copy(manhwaIds = nextMembers, updatedAt = now)
                }
            }
        }
    }

    suspend fun setMembershipsForSeries(manhwaId: Long, selectedListIds: Set<String>) {
        val now = System.currentTimeMillis()
        mutate { current ->
            current.map { list ->
                val shouldContain = list.id in selectedListIds
                val alreadyContains = manhwaId in list.manhwaIds
                when {
                    shouldContain && !alreadyContains -> list.copy(manhwaIds = list.manhwaIds + manhwaId, updatedAt = now)
                    !shouldContain && alreadyContains -> list.copy(manhwaIds = list.manhwaIds.filterNot { it == manhwaId }, updatedAt = now)
                    else -> list
                }
            }
        }
    }

    suspend fun removeSeriesEverywhere(manhwaId: Long) {
        val now = System.currentTimeMillis()
        mutate { current ->
            var anyChanged = false
            val next = current.map { list ->
                if (manhwaId in list.manhwaIds) {
                    anyChanged = true
                    list.copy(manhwaIds = list.manhwaIds.filterNot { it == manhwaId }, updatedAt = now)
                } else {
                    list
                }
            }
            if (anyChanged) next else current
        }
    }

    private suspend fun mutate(transform: (List<CList>) -> List<CList>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                _lists.value = readFromDisk()
                loaded = true
            }
            val next = transform(_lists.value)
            _lists.value = next
            writeToDisk(next)
        }
    }

    private fun sanitizeTags(tags: List<String>): List<String> =
        tags.map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(12)

    private fun readFromDisk(): List<CList> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = ArrayList<CList>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val name = obj.optString("name").trim()
                if (id.isBlank() || name.isBlank()) continue
                val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
                val tags = ArrayList<String>(tagsArr.length())
                for (t in 0 until tagsArr.length()) {
                    val tag = tagsArr.optString(t).trim()
                    if (tag.isNotEmpty()) tags.add(tag)
                }
                val membersArr = obj.optJSONArray("manhwaIds") ?: JSONArray()
                val members = ArrayList<Long>(membersArr.length())
                for (m in 0 until membersArr.length()) {
                    val mid = membersArr.optLong(m, -1L)
                    if (mid > 0L) members.add(mid)
                }
                out.add(
                    CList(
                        id = id,
                        name = name,
                        tags = tags,
                        manhwaIds = members.distinct(),
                        createdAt = obj.optLong("createdAt", 0L),
                        updatedAt = obj.optLong("updatedAt", 0L)
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun writeToDisk(lists: List<CList>) {
        runCatching {
            val arr = JSONArray()
            lists.forEach { list ->
                val tagsArr = JSONArray()
                list.tags.forEach { tagsArr.put(it) }
                val membersArr = JSONArray()
                list.manhwaIds.forEach { membersArr.put(it) }
                arr.put(
                    JSONObject().apply {
                        put("id", list.id)
                        put("name", list.name)
                        put("tags", tagsArr)
                        put("manhwaIds", membersArr)
                        put("createdAt", list.createdAt)
                        put("updatedAt", list.updatedAt)
                    }
                )
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val FILE_NAME = "clists.json"
    }
}

