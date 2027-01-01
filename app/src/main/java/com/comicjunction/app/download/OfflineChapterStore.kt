package com.comicjunction.app.download

import android.content.Context
import android.util.LruCache
import com.comicjunction.app.vault.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Internal offline chapter store under `context.filesDir`:
 * - Public: `offline_chapters/<manhwaId>/ch_<chapter>/p_0001.bin` (+ `.nomedia`)
 * - Private: `.vlt/dl/<manhwaId>/ch_<chapter>/p_0001.enc` (AES-256-GCM encrypted)
 */
class OfflineChapterStore(context: Context) {

    private val appContext = context.applicationContext

    private val publicRoot: File
        get() = File(appContext.filesDir, PUBLIC_DIR).apply {
            if (!exists()) mkdirs()
            val noMedia = File(this, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
        }

    private val privateRoot: File
        get() = File(appContext.filesDir, PRIVATE_DIR).apply {
            if (!exists()) mkdirs()
            val noMedia = File(this, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
        }

    // Decrypted private pages stay in RAM and clear on vault lock.
    private val privatePageRamCache = object : LruCache<String, ByteArray>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    private val _publicChapterCounts = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val publicChapterCounts: StateFlow<Map<Long, Int>> = _publicChapterCounts.asStateFlow()

    private val _privateChapterCounts = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val privateChapterCounts: StateFlow<Map<Long, Int>> = _privateChapterCounts.asStateFlow()

    suspend fun refreshPublicCounts() = withContext(Dispatchers.IO) {
        val counts = mutableMapOf<Long, Int>()
        val root = File(appContext.filesDir, PUBLIC_DIR)
        if (root.exists()) {
            root.listFiles()?.forEach { seriesDir ->
                if (seriesDir.isDirectory) {
                    val id = seriesDir.name.toLongOrNull() ?: return@forEach
                    val chCount = seriesDir.listFiles()?.count { chDir ->
                        chDir.isDirectory && File(chDir, PUBLIC_META_FILE).exists()
                    } ?: 0
                    if (chCount > 0) counts[id] = chCount
                }
            }
        }
        _publicChapterCounts.value = counts
    }

    suspend fun refreshPrivateCounts() = withContext(Dispatchers.IO) {
        val counts = mutableMapOf<Long, Int>()
        val root = File(appContext.filesDir, PRIVATE_DIR)
        if (root.exists()) {
            root.listFiles()?.forEach { seriesDir ->
                if (seriesDir.isDirectory) {
                    val id = seriesDir.name.toLongOrNull() ?: return@forEach
                    val chCount = seriesDir.listFiles()?.count { chDir ->
                        chDir.isDirectory && File(chDir, PRIVATE_META_FILE).exists()
                    } ?: 0
                    if (chCount > 0) counts[id] = chCount
                }
            }
        }
        _privateChapterCounts.value = counts
    }

    fun clearPrivateRamState() {
        privatePageRamCache.evictAll()
        _privateChapterCounts.value = emptyMap()
    }

    fun chapterDir(manhwaId: Long, isPrivate: Boolean, chapter: Int): File {
        val root = if (isPrivate) privateRoot else publicRoot
        return File(File(root, manhwaId.toString()), "ch_${chapter.coerceAtLeast(0)}")
    }

    fun hasChapter(manhwaId: Long, isPrivate: Boolean, chapter: Int): Boolean {
        val dir = chapterDir(manhwaId, isPrivate, chapter)
        if (!dir.isDirectory) return false
        val metaName = if (isPrivate) PRIVATE_META_FILE else PUBLIC_META_FILE
        return File(dir, metaName).exists()
    }

    fun getChapterSourceUrl(manhwaId: Long, isPrivate: Boolean, chapter: Int): String? {
        val dir = chapterDir(manhwaId, isPrivate, chapter)
        if (!dir.isDirectory) return null
        val metaName = if (isPrivate) PRIVATE_META_FILE else PUBLIC_META_FILE
        val metaFile = File(dir, metaName)
        if (!metaFile.exists()) return null
        return runCatching {
            val plain = if (isPrivate) {
                VaultCrypto.decrypt(metaFile.readBytes())
            } else {
                metaFile.readBytes()
            }
            val url = JSONObject(String(plain, Charsets.UTF_8)).optString("url", "").trim()
            url.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        }.getOrNull()
    }

    fun tempChapterDir(manhwaId: Long, isPrivate: Boolean, chapter: Int): File {
        val root = if (isPrivate) privateRoot else publicRoot
        return File(File(root, manhwaId.toString()), "ch_${chapter.coerceAtLeast(0)}.tmp")
    }

    suspend fun beginChapterWrite(manhwaId: Long, isPrivate: Boolean, chapter: Int): File =
        withContext(Dispatchers.IO) {
            val tmp = tempChapterDir(manhwaId, isPrivate, chapter)
            if (tmp.exists()) tmp.deleteRecursively()
            tmp.mkdirs()
            tmp
        }

    suspend fun writePage(
        tmpDir: File,
        pageIndex: Int,
        bytes: ByteArray,
        isPrivate: Boolean
    ): Long = withContext(Dispatchers.IO) {
        val ext = if (isPrivate) "enc" else "bin"
        val name = String.format(Locale.US, "p_%04d.%s", pageIndex + 1, ext)
        val outBytes = if (isPrivate) VaultCrypto.encrypt(bytes) else bytes
        File(tmpDir, name).writeBytes(outBytes)
        outBytes.size.toLong()
    }

    suspend fun commitChapter(
        tmpDir: File,
        manhwaId: Long,
        isPrivate: Boolean,
        chapter: Int,
        pageCount: Int,
        totalBytes: Long,
        sourceUrl: String
    ) = withContext(Dispatchers.IO) {
        val metaObj = JSONObject().apply {
            put("id", manhwaId)
            put("ch", chapter)
            put("pages", pageCount)
            put("bytes", totalBytes)
            put("at", System.currentTimeMillis())
            put("url", sourceUrl)
        }
        val metaRaw = metaObj.toString().toByteArray(Charsets.UTF_8)
        if (isPrivate) {
            File(tmpDir, PRIVATE_META_FILE).writeBytes(VaultCrypto.encrypt(metaRaw))
        } else {
            File(tmpDir, PUBLIC_META_FILE).writeBytes(metaRaw)
        }

        val finalDir = chapterDir(manhwaId, isPrivate, chapter)
        if (finalDir.exists()) finalDir.deleteRecursively()
        if (!tmpDir.renameTo(finalDir)) {
            tmpDir.copyRecursively(finalDir, overwrite = true)
            tmpDir.deleteRecursively()
        }

        if (isPrivate) refreshPrivateCounts() else refreshPublicCounts()
    }

    suspend fun abortChapter(tmpDir: File) = withContext(Dispatchers.IO) {
        runCatching { if (tmpDir.exists()) tmpDir.deleteRecursively() }
    }

    suspend fun listChapters(manhwaId: Long, isPrivate: Boolean): List<OfflineChapterInfo> =
        withContext(Dispatchers.IO) {
            val root = File(appContext.filesDir, if (isPrivate) PRIVATE_DIR else PUBLIC_DIR)
            val seriesDir = File(root, manhwaId.toString())
            if (!seriesDir.exists()) return@withContext emptyList()
            val metaName = if (isPrivate) PRIVATE_META_FILE else PUBLIC_META_FILE

            seriesDir.listFiles()
                ?.filter { it.isDirectory && it.name.startsWith("ch_") && !it.name.endsWith(".tmp") }
                ?.mapNotNull { chDir ->
                    val metaFile = File(chDir, metaName)
                    if (!metaFile.exists()) return@mapNotNull null
                    runCatching {
                        val plain = if (isPrivate) {
                            VaultCrypto.decrypt(metaFile.readBytes())
                        } else {
                            metaFile.readBytes()
                        }
                        val obj = JSONObject(String(plain, Charsets.UTF_8))
                        OfflineChapterInfo(
                            manhwaId = manhwaId,
                            isPrivate = isPrivate,
                            chapter = obj.getInt("ch"),
                            pageCount = obj.getInt("pages"),
                            totalBytes = obj.optLong("bytes", directorySize(chDir)),
                            savedAt = obj.optLong("at", metaFile.lastModified()),
                            sourceUrl = obj.optString("url", "")
                        )
                    }.getOrNull()
                }
                ?.sortedBy { it.chapter }
                ?: emptyList()
        }

    fun getPublicPageFiles(manhwaId: Long, chapter: Int): List<File> {
        val dir = chapterDir(manhwaId, isPrivate = false, chapter = chapter)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("p_") && it.name.endsWith(".bin") }
            ?.sortedBy { it.name }
            ?: emptyList()
    }

    fun getPrivatePageFileNames(manhwaId: Long, chapter: Int): List<String> {
        val dir = chapterDir(manhwaId, isPrivate = true, chapter = chapter)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("p_") && it.name.endsWith(".enc") }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
    }

    suspend fun loadDecryptedPrivatePage(
        manhwaId: Long,
        chapter: Int,
        fileName: String
    ): ByteArray? = withContext(Dispatchers.IO) {
        val cacheKey = "${manhwaId}_${chapter}_$fileName"
        privatePageRamCache.get(cacheKey)?.let { return@withContext it }
        runCatching {
            val file = File(chapterDir(manhwaId, isPrivate = true, chapter = chapter), fileName)
            if (!file.exists()) return@runCatching null
            val plain = VaultCrypto.decrypt(file.readBytes())
            privatePageRamCache.put(cacheKey, plain)
            plain
        }.getOrNull()
    }

    suspend fun deleteChapter(manhwaId: Long, isPrivate: Boolean, chapter: Int) =
        withContext(Dispatchers.IO) {
            if (isPrivate) {
                val prefix = "${manhwaId}_${chapter}_"
                privatePageRamCache.snapshot().keys
                    .filter { it.startsWith(prefix) }
                    .forEach { privatePageRamCache.remove(it) }
            }
            val dir = chapterDir(manhwaId, isPrivate, chapter)
            if (dir.exists()) dir.deleteRecursively()
            val seriesDir = dir.parentFile
            if (seriesDir != null && seriesDir.exists() && seriesDir.listFiles().isNullOrEmpty()) {
                seriesDir.delete()
            }
            if (isPrivate) refreshPrivateCounts() else refreshPublicCounts()
        }

    suspend fun deleteSeriesDownloads(manhwaId: Long, isPrivate: Boolean) =
        withContext(Dispatchers.IO) {
            if (isPrivate) {
                val prefix = "${manhwaId}_"
                privatePageRamCache.snapshot().keys
                    .filter { it.startsWith(prefix) }
                    .forEach { privatePageRamCache.remove(it) }
            }
            val root = File(appContext.filesDir, if (isPrivate) PRIVATE_DIR else PUBLIC_DIR)
            val seriesDir = File(root, manhwaId.toString())
            if (seriesDir.exists()) seriesDir.deleteRecursively()
            if (isPrivate) refreshPrivateCounts() else refreshPublicCounts()
        }

    suspend fun deleteAllPrivateDownloads() = withContext(Dispatchers.IO) {
        privatePageRamCache.evictAll()
        val root = File(appContext.filesDir, PRIVATE_DIR)
        if (root.exists()) {
            root.listFiles()?.forEach {
                if (it.name != ".nomedia") it.deleteRecursively()
            }
        }
        _privateChapterCounts.value = emptyMap()
    }

    suspend fun deleteAllPublicDownloads(): Long = withContext(Dispatchers.IO) {
        val before = getPublicStats().totalBytes
        val root = File(appContext.filesDir, PUBLIC_DIR)
        if (root.exists()) {
            root.listFiles()?.forEach {
                if (it.name != ".nomedia") it.deleteRecursively()
            }
        }
        _publicChapterCounts.value = emptyMap()
        before
    }

    suspend fun getPublicStats(): PublicOfflineStats = withContext(Dispatchers.IO) {
        val root = File(appContext.filesDir, PUBLIC_DIR)
        if (!root.exists()) return@withContext PublicOfflineStats(0, 0, 0L)
        var series = 0
        var chapters = 0
        var bytes = 0L
        root.listFiles()?.forEach { seriesDir ->
            if (!seriesDir.isDirectory) return@forEach
            val chDirs = seriesDir.listFiles()?.filter {
                it.isDirectory && File(it, PUBLIC_META_FILE).exists()
            }.orEmpty()
            if (chDirs.isNotEmpty()) {
                series++
                chapters += chDirs.size
                chDirs.forEach { bytes += directorySize(it) }
            }
        }
        PublicOfflineStats(series, chapters, bytes)
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.listFiles()?.forEach { child ->
            sum += if (child.isDirectory) directorySize(child) else child.length()
        }
        return sum
    }

    companion object {
        private const val PUBLIC_DIR = "offline_chapters"
        private const val PRIVATE_DIR = ".vlt/dl"
        private const val PUBLIC_META_FILE = "meta.json"
        private const val PRIVATE_META_FILE = "meta.enc"
    }
}
