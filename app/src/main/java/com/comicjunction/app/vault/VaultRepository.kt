package com.comicjunction.app.vault

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import com.comicjunction.app.adblock.UserAdBlockRule
import com.comicjunction.app.storage.PrivateCoverStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Manages the completely separate, AES-256-GCM encrypted Private Vault.
 * Zero plaintext titles, URLs, chapters, or cover bytes are written to disk.
 * Decrypted data exists strictly in memory while the vault is unlocked.
 */
class VaultRepository(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()

    private val vaultDir: File
        get() = File(appContext.filesDir, VAULT_DIR_NAME).apply {
            if (!exists()) mkdirs()
            val noMedia = File(this, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
        }

    private val indexFile: File
        get() = File(vaultDir, INDEX_FILE_NAME)

    private val httpClient: OkHttpClient by lazy {
        com.comicjunction.app.ComicJunctionApp.sharedHttpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    // Decrypted cover bytes cached strictly in RAM; wiped immediately when vault locks
    private val coverRamCache = object : LruCache<String, ByteArray>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    private fun createDefaultConfig(): VaultConfig {
        val salt = VaultCrypto.generateSalt()
        val hash = VaultCrypto.hashSequence(TriggerAction.DEFAULT_SEQUENCE, salt)
        return VaultConfig(
            needsCustomSetup = true,
            sequenceHash = hash,
            sequenceSaltB64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            sequenceLength = TriggerAction.DEFAULT_SEQUENCE.size,
            timeLimitSeconds = TriggerAction.DEFAULT_TIME_LIMIT_SECONDS,
            autoLockOnBackground = true,
            disguiseNotifications = true,
            disableNotifications = false
        )
    }

    private fun readSnapshotLocked(): VaultSnapshot {
        val file = indexFile
        if (!file.exists()) {
            val initial = VaultSnapshot(config = createDefaultConfig(), items = emptyList())
            writeSnapshotLocked(initial)
            return initial
        }
        return runCatching {
            val decrypted = VaultCrypto.decrypt(file.readBytes())
            val root = JSONObject(String(decrypted, Charsets.UTF_8))
            val cfgObj = root.getJSONObject("cfg")
            val mutedIds = mutableSetOf<Long>()
            cfgObj.optJSONArray("mutes")?.let { mArr ->
                for (i in 0 until mArr.length()) mutedIds.add(mArr.getLong(i))
            }
            val panelModeIds = mutableSetOf<Long>()
            cfgObj.optJSONArray("pnlIds")?.let { pArr ->
                for (i in 0 until pArr.length()) panelModeIds.add(pArr.getLong(i))
            }
            val nextSelectors = mutableMapOf<String, String>()
            cfgObj.optJSONObject("selN")?.let { sObj ->
                sObj.keys().forEach { k ->
                    val v = sObj.optString(k)
                    if (v.isNotBlank()) nextSelectors[k] = v
                }
            }
            val prevSelectors = mutableMapOf<String, String>()
            cfgObj.optJSONObject("selP")?.let { sObj ->
                sObj.keys().forEach { k ->
                    val v = sObj.optString(k)
                    if (v.isNotBlank()) prevSelectors[k] = v
                }
            }
            val customAdRules = buildList {
                cfgObj.optJSONArray("adRules")?.let { rArr ->
                    for (i in 0 until rArr.length()) {
                        rArr.optJSONObject(i)?.let { UserAdBlockRule.fromJson(it)?.let(::add) }
                    }
                }
            }
            val config = VaultConfig(
                needsCustomSetup = cfgObj.optBoolean("setup", true),
                sequenceHash = cfgObj.getString("hash"),
                sequenceSaltB64 = cfgObj.getString("salt"),
                sequenceLength = cfgObj.optInt("len", TriggerAction.DEFAULT_SEQUENCE.size),
                timeLimitSeconds = cfgObj.optInt("tl", TriggerAction.DEFAULT_TIME_LIMIT_SECONDS),
                autoLockOnBackground = cfgObj.optBoolean("autoLock", true),
                panicFlipLock = cfgObj.optBoolean("panicFlip", true),
                secureScreenEnabled = cfgObj.optBoolean("flagSec", true),
                disguiseNotifications = cfgObj.optBoolean("disguise", true),
                disableNotifications = cfgObj.optBoolean("noNotif", false),
                mutedPromptIds = mutedIds,
                panelModeIds = panelModeIds,
                learnedNextSelectors = nextSelectors,
                learnedPrevSelectors = prevSelectors,
                customAdBlockRules = customAdRules
            )
            val arr = root.optJSONArray("items") ?: JSONArray()
            val items = ArrayList<PrivateManhwaItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                items.add(
                    PrivateManhwaItem(
                        id = obj.getLong("id"),
                        title = obj.getString("t"),
                        coverFileName = obj.optString("c").takeIf { it.isNotBlank() },
                        targetUrl = obj.getString("u"),
                        currentChapter = obj.optInt("ch", 0),
                        status = obj.optString("st", "Reading"),
                        lastUpdated = obj.optLong("lu", System.currentTimeMillis())
                    )
                )
            }
            VaultSnapshot(config = config, items = items.sortedByDescending { it.lastUpdated })
        }.getOrElse {
            // If encrypted file cannot be decrypted/corrupted, reinitialize cleanly without leaking
            val fresh = VaultSnapshot(config = createDefaultConfig(), items = emptyList())
            writeSnapshotLocked(fresh)
            fresh
        }
    }

    private fun writeSnapshotLocked(snapshot: VaultSnapshot) {
        val cfgObj = JSONObject().apply {
            put("setup", snapshot.config.needsCustomSetup)
            put("hash", snapshot.config.sequenceHash)
            put("salt", snapshot.config.sequenceSaltB64)
            put("len", snapshot.config.sequenceLength)
            put("tl", snapshot.config.timeLimitSeconds)
            put("autoLock", snapshot.config.autoLockOnBackground)
            put("panicFlip", snapshot.config.panicFlipLock)
            put("flagSec", snapshot.config.secureScreenEnabled)
            put("disguise", snapshot.config.disguiseNotifications)
            put("noNotif", snapshot.config.disableNotifications)
            put("mutes", JSONArray().apply { snapshot.config.mutedPromptIds.forEach { put(it) } })
            put("pnlIds", JSONArray().apply { snapshot.config.panelModeIds.forEach { put(it) } })
            put("selN", JSONObject().apply { snapshot.config.learnedNextSelectors.forEach { (k, v) -> put(k, v) } })
            put("selP", JSONObject().apply { snapshot.config.learnedPrevSelectors.forEach { (k, v) -> put(k, v) } })
            put("adRules", JSONArray().apply { snapshot.config.customAdBlockRules.forEach { put(it.toJson()) } })
        }
        val arr = JSONArray()
        snapshot.items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("t", item.title)
                    put("c", item.coverFileName ?: "")
                    put("u", item.targetUrl)
                    put("ch", item.currentChapter)
                    put("st", item.status)
                    put("lu", item.lastUpdated)
                }
            )
        }
        val root = JSONObject().apply {
            put("cfg", cfgObj)
            put("items", arr)
        }
        val encrypted = VaultCrypto.encrypt(root.toString().toByteArray(Charsets.UTF_8))
        val target = indexFile
        val tmp = File(vaultDir, "$INDEX_FILE_NAME.tmp")
        try {
            tmp.writeBytes(encrypted)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    /**
     * Loads minimal non-sensitive trigger metadata (`timeLimitSeconds`, `sequenceLength`)
     * for silent sequence buffering — never returns items or plaintext sequence!
     */
    suspend fun readUnlockWindowSeconds(): Int = withContext(Dispatchers.IO) {
        mutex.withLock { readSnapshotLocked().config.timeLimitSeconds }
    }

    suspend fun getMaxSequenceLength(): Int = withContext(Dispatchers.IO) {
        mutex.withLock { readSnapshotLocked().config.sequenceLength }
    }

    /**
     * Verifies a candidate sequence against the salted SHA-256 hash.
     * Returns the decrypted [VaultSnapshot] on exact match, or `null` silently on mismatch.
     */
    suspend fun tryUnlock(candidate: List<TriggerAction>): VaultSnapshot? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val snapshot = readSnapshotLocked()
            val salt = Base64.decode(snapshot.config.sequenceSaltB64, Base64.NO_WRAP)
            val candidateHash = VaultCrypto.hashSequence(candidate, salt)
            if (VaultCrypto.constantTimeEquals(candidateHash, snapshot.config.sequenceHash)) {
                snapshot
            } else {
                null
            }
        }
    }

    suspend fun loadSnapshot(): VaultSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock { readSnapshotLocked() }
    }

    suspend fun saveCustomSequence(
        steps: List<TriggerAction>,
        timeLimitSeconds: Int
    ): VaultSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = readSnapshotLocked()
            val salt = VaultCrypto.generateSalt()
            val hash = VaultCrypto.hashSequence(steps, salt)
            val updated = current.copy(
                config = current.config.copy(
                    needsCustomSetup = false,
                    sequenceHash = hash,
                    sequenceSaltB64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                    sequenceLength = steps.size,
                    timeLimitSeconds = timeLimitSeconds.coerceIn(
                        TriggerAction.MIN_TIME_SECONDS,
                        TriggerAction.MAX_TIME_SECONDS
                    )
                )
            )
            writeSnapshotLocked(updated)
            updated
        }
    }

    suspend fun updateConfig(transform: (VaultConfig) -> VaultConfig): VaultSnapshot =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = readSnapshotLocked()
                val updated = current.copy(config = transform(current.config))
                writeSnapshotLocked(updated)
                updated
            }
        }

    suspend fun addItem(title: String, targetUrl: String, startingChapter: Int): VaultSnapshot =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = readSnapshotLocked()
                val nextId = System.currentTimeMillis()
                val item = PrivateManhwaItem(
                    id = if (current.items.any { it.id == nextId }) nextId + 1L else nextId,
                    title = title.trim(),
                    coverFileName = null,
                    targetUrl = targetUrl,
                    currentChapter = startingChapter.coerceAtLeast(0),
                    lastUpdated = System.currentTimeMillis()
                )
                val updated = current.copy(
                    items = (listOf(item) + current.items).sortedByDescending { it.lastUpdated }
                )
                writeSnapshotLocked(updated)
                updated
            }
        }

    suspend fun updateItem(
        id: Long,
        title: String,
        targetUrl: String,
        chapter: Int,
        status: String
    ): VaultSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = readSnapshotLocked()
            val now = System.currentTimeMillis()
            val items = current.items.map { item ->
                if (item.id == id) {
                    item.copy(
                        title = title.trim(),
                        targetUrl = targetUrl,
                        currentChapter = chapter.coerceAtLeast(0),
                        status = status,
                        lastUpdated = now
                    )
                } else {
                    item
                }
            }.sortedByDescending { it.lastUpdated }
            val updated = current.copy(items = items)
            writeSnapshotLocked(updated)
            updated
        }
    }

    suspend fun deleteItem(id: Long): VaultSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = readSnapshotLocked()
            val target = current.items.firstOrNull { it.id == id }
            if (target?.coverFileName != null) {
                deleteCoverFile(target.coverFileName)
            }
            val updated = current.copy(items = current.items.filterNot { it.id == id })
            writeSnapshotLocked(updated)
            updated
        }
    }

    suspend fun adjustChapter(id: Long, delta: Int): Pair<VaultSnapshot, PrivateManhwaItem?> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = readSnapshotLocked()
                val now = System.currentTimeMillis()
                var changedItem: PrivateManhwaItem? = null
                val items = current.items.map { item ->
                    if (item.id == id) {
                        val nextCh = (item.currentChapter + delta).coerceAtLeast(0)
                        item.copy(currentChapter = nextCh, lastUpdated = now).also { changedItem = it }
                    } else {
                        item
                    }
                }.sortedByDescending { it.lastUpdated }
                val updated = current.copy(items = items)
                writeSnapshotLocked(updated)
                updated to changedItem
            }
        }

    suspend fun setChapter(id: Long, chapter: Int): Pair<VaultSnapshot, PrivateManhwaItem?> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = readSnapshotLocked()
                val now = System.currentTimeMillis()
                var changedItem: PrivateManhwaItem? = null
                val items = current.items.map { item ->
                    if (item.id == id) {
                        item.copy(currentChapter = chapter.coerceAtLeast(0), lastUpdated = now)
                            .also { changedItem = it }
                    } else {
                        item
                    }
                }.sortedByDescending { it.lastUpdated }
                val updated = current.copy(items = items)
                writeSnapshotLocked(updated)
                updated to changedItem
            }
        }

    suspend fun updateTargetUrl(id: Long, url: String): VaultSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = readSnapshotLocked()
            val now = System.currentTimeMillis()
            val items = current.items.map { item ->
                if (item.id == id) item.copy(targetUrl = url, lastUpdated = now) else item
            }.sortedByDescending { it.lastUpdated }
            val updated = current.copy(items = items)
            writeSnapshotLocked(updated)
            updated
        }
    }

    suspend fun getItem(id: Long): PrivateManhwaItem? = withContext(Dispatchers.IO) {
        mutex.withLock { readSnapshotLocked().items.firstOrNull { it.id == id } }
    }

    /**
     * Downloads or decodes an image, encrypts it with AES-256-GCM before writing to disk,
     * replaces any old encrypted cover file, and updates the encrypted vault index.
     */
    suspend fun saveEncryptedCover(
        manhwaId: Long,
        imageSource: String,
        userAgent: String?,
        cookies: String?,
        refererUrl: String?
    ): Result<VaultSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = if (imageSource.startsWith("data:", ignoreCase = true)) {
                PrivateCoverStorage.decodeDataUri(imageSource)
            } else {
                val reqBuilder = Request.Builder()
                    .url(imageSource)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                if (!userAgent.isNullOrBlank()) reqBuilder.header("User-Agent", userAgent)
                if (!cookies.isNullOrBlank()) reqBuilder.header("Cookie", cookies)
                if (!refererUrl.isNullOrBlank()) reqBuilder.header("Referer", refererUrl)

                httpClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Failed to fetch image (HTTP ${response.code})")
                    }
                    response.body?.bytes() ?: throw IOException("Empty response body")
                }
            }

            if (rawBytes.isEmpty() || rawBytes.size > MAX_IMAGE_BYTES) {
                throw IOException("Invalid image size")
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("Not a valid image")
            }

            val encryptedBytes = VaultCrypto.encrypt(rawBytes)
            val fileName = "cv_${UUID.randomUUID().toString().replace("-", "").take(16)}.enc"
            val dest = File(vaultDir, fileName)
            val tmp = File(vaultDir, "$fileName.tmp")
            try {
                tmp.writeBytes(encryptedBytes)
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
            } catch (e: Exception) {
                tmp.delete()
                throw e
            }

            // Cache decrypted bytes strictly in RAM for instant display
            coverRamCache.put(fileName, rawBytes)

            mutex.withLock {
                val current = readSnapshotLocked()
                val oldFileName = current.items.firstOrNull { it.id == manhwaId }?.coverFileName
                val now = System.currentTimeMillis()
                val items = current.items.map { item ->
                    if (item.id == manhwaId) {
                        item.copy(coverFileName = fileName, lastUpdated = now)
                    } else {
                        item
                    }
                }.sortedByDescending { it.lastUpdated }
                val updated = current.copy(items = items)
                writeSnapshotLocked(updated)
                if (!oldFileName.isNullOrBlank() && oldFileName != fileName) {
                    deleteCoverFile(oldFileName)
                }
                updated
            }
        }
    }

    suspend fun loadDecryptedCoverBytes(coverFileName: String?): ByteArray? =
        withContext(Dispatchers.IO) {
            if (coverFileName.isNullOrBlank()) return@withContext null
            coverRamCache.get(coverFileName)?.let { return@withContext it }
            runCatching {
                val file = File(vaultDir, coverFileName)
                if (!file.exists()) return@runCatching null
                val plain = VaultCrypto.decrypt(file.readBytes())
                coverRamCache.put(coverFileName, plain)
                plain
            }.getOrNull()
        }

    fun clearMemoryCache() {
        coverRamCache.evictAll()
    }

    /**
     * Serializes the decrypted Private Hub items, privacy settings, learned selectors,
     * and decrypted cover bytes strictly in memory as UTF-8 JSON for backup encryption.
     * Never writes plaintext to disk.
     */
    suspend fun exportPayloadBytes(): ByteArray = withContext(Dispatchers.IO) {
        mutex.withLock {
            val snapshot = readSnapshotLocked()
            val cfgObj = JSONObject().apply {
                put("autoLock", snapshot.config.autoLockOnBackground)
                put("panicFlip", snapshot.config.panicFlipLock)
                put("flagSec", snapshot.config.secureScreenEnabled)
                put("disguise", snapshot.config.disguiseNotifications)
                put("noNotif", snapshot.config.disableNotifications)
                put("selN", JSONObject().apply {
                    snapshot.config.learnedNextSelectors.forEach { (k, v) -> put(k, v) }
                })
                put("selP", JSONObject().apply {
                    snapshot.config.learnedPrevSelectors.forEach { (k, v) -> put(k, v) }
                })
                put("adRules", JSONArray().apply {
                    snapshot.config.customAdBlockRules.forEach { put(it.toJson()) }
                })
            }

            val coversObj = JSONObject()
            val itemsArr = JSONArray()
            val dir = vaultDir

            snapshot.items.forEach { item ->
                val safeCover = item.coverFileName?.takeIf { isValidCoverName(it) }
                var exportedCoverKey = ""
                if (safeCover != null) {
                    val plainCover = coverRamCache.get(safeCover) ?: runCatching {
                        val file = File(dir, safeCover).canonicalFile
                        if (file.parentFile == dir.canonicalFile && file.isFile) {
                            VaultCrypto.decrypt(file.readBytes())
                        } else {
                            null
                        }
                    }.getOrNull()
                    if (plainCover != null && plainCover.isNotEmpty() && plainCover.size <= MAX_IMAGE_BYTES) {
                        exportedCoverKey = safeCover
                        coversObj.put(
                            safeCover,
                            Base64.encodeToString(plainCover, Base64.NO_WRAP)
                        )
                    }
                }
                itemsArr.put(
                    JSONObject().apply {
                        put("t", item.title)
                        put("c", exportedCoverKey)
                        put("u", item.targetUrl)
                        put("ch", item.currentChapter)
                        put("st", item.status)
                        put("lu", item.lastUpdated)
                    }
                )
            }

            val root = JSONObject().apply {
                put("v", 1)
                put("cfg", cfgObj)
                put("items", itemsArr)
                put("covers", coversObj)
            }
            root.toString().toByteArray(Charsets.UTF_8)
        }
    }

    /**
     * Imports a decrypted Private Hub backup payload into the local Android Keystore vault.
     * Re-encrypts every cover with the device's local key and keeps the local unlock gesture
     * intact so the user never gets locked out. Returns the updated snapshot and imported count.
     */
    suspend fun importPayloadBytes(
        plainBytes: ByteArray,
        replace: Boolean
    ): Pair<VaultSnapshot, Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val root = JSONObject(String(plainBytes, Charsets.UTF_8))
            val current = readSnapshotLocked()
            val oldCoverNames = current.items.mapNotNull { it.coverFileName }.toSet()

            val coversObj = root.optJSONObject("covers")
            val importedCoverCache = mutableMapOf<String, String>()

            fun importCoverIfPresent(coverKey: String?): String? {
                if (coverKey.isNullOrBlank() || coversObj == null) return null
                importedCoverCache[coverKey]?.let { return it }
                val b64 = coversObj.optString(coverKey).takeIf { it.isNotBlank() } ?: return null
                return runCatching {
                    val rawBytes = Base64.decode(b64, Base64.DEFAULT)
                    if (rawBytes.isEmpty() || rawBytes.size > MAX_IMAGE_BYTES) return@runCatching null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                    val newName = writeEncryptedCoverLocked(rawBytes)
                    importedCoverCache[coverKey] = newName
                    newName
                }.getOrNull()
            }

            val itemsArr = root.optJSONArray("items") ?: JSONArray()
            val usedIds = if (replace) mutableSetOf<Long>() else current.items.map { it.id }.toMutableSet()
            var nextIdSeed = System.currentTimeMillis()
            fun allocateId(): Long {
                var id = nextIdSeed++
                while (id in usedIds) {
                    id = nextIdSeed++
                }
                usedIds.add(id)
                return id
            }

            val importedItems = ArrayList<PrivateManhwaItem>(itemsArr.length())
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val title = obj.optString("t").trim()
                val url = obj.optString("u").trim()
                if (title.isEmpty() || url.isEmpty()) continue
                val coverKey = obj.optString("c").takeIf { it.isNotBlank() }
                val savedCover = importCoverIfPresent(coverKey)
                importedItems.add(
                    PrivateManhwaItem(
                        id = allocateId(),
                        title = title,
                        coverFileName = savedCover,
                        targetUrl = url,
                        currentChapter = obj.optInt("ch", 0).coerceAtLeast(0),
                        status = obj.optString("st", "Reading").ifBlank { "Reading" },
                        lastUpdated = obj.optLong("lu", System.currentTimeMillis())
                    )
                )
            }

            var importedCount = 0
            val finalItems: List<PrivateManhwaItem> = if (replace) {
                importedCount = importedItems.size
                importedItems.sortedByDescending { it.lastUpdated }
            } else {
                val byKey = LinkedHashMap<String, PrivateManhwaItem>()
                current.items.forEach { existing ->
                    byKey[dedupKey(existing.title, existing.targetUrl)] = existing
                }
                importedItems.forEach { incoming ->
                    val key = dedupKey(incoming.title, incoming.targetUrl)
                    val existing = byKey[key]
                    if (existing == null) {
                        byKey[key] = incoming
                        importedCount++
                    } else {
                        val merged = when {
                            incoming.lastUpdated > existing.lastUpdated -> incoming.copy(
                                id = existing.id,
                                coverFileName = incoming.coverFileName ?: existing.coverFileName
                            )
                            existing.coverFileName == null && incoming.coverFileName != null ->
                                existing.copy(coverFileName = incoming.coverFileName)
                            else -> existing
                        }
                        if (merged != existing) {
                            byKey[key] = merged
                            importedCount++
                        }
                    }
                }
                byKey.values.sortedByDescending { it.lastUpdated }
            }

            val cfgObj = root.optJSONObject("cfg")
            val updatedConfig = if (cfgObj != null) {
                val inNext = mutableMapOf<String, String>()
                cfgObj.optJSONObject("selN")?.let { sObj ->
                    sObj.keys().forEach { k ->
                        val v = sObj.optString(k)
                        if (v.isNotBlank()) inNext[k] = v.take(300)
                    }
                }
                val inPrev = mutableMapOf<String, String>()
                cfgObj.optJSONObject("selP")?.let { sObj ->
                    sObj.keys().forEach { k ->
                        val v = sObj.optString(k)
                        if (v.isNotBlank()) inPrev[k] = v.take(300)
                    }
                }
                val inAdRules = buildList {
                    cfgObj.optJSONArray("adRules")?.let { rArr ->
                        for (i in 0 until rArr.length()) {
                            rArr.optJSONObject(i)?.let { UserAdBlockRule.fromJson(it)?.let(::add) }
                        }
                    }
                }
                val mergedAdRules = if (replace) {
                    inAdRules
                } else {
                    val map = LinkedHashMap<String, UserAdBlockRule>()
                    current.config.customAdBlockRules.forEach { map["${it.domain}|${it.type.key}|${it.value}"] = it }
                    inAdRules.forEach { map["${it.domain}|${it.type.key}|${it.value}"] = it }
                    map.values.toList()
                }
                current.config.copy(
                    autoLockOnBackground = if (replace) cfgObj.optBoolean("autoLock", current.config.autoLockOnBackground) else current.config.autoLockOnBackground,
                    panicFlipLock = if (replace) cfgObj.optBoolean("panicFlip", current.config.panicFlipLock) else current.config.panicFlipLock,
                    secureScreenEnabled = if (replace) cfgObj.optBoolean("flagSec", current.config.secureScreenEnabled) else current.config.secureScreenEnabled,
                    disguiseNotifications = if (replace) cfgObj.optBoolean("disguise", current.config.disguiseNotifications) else current.config.disguiseNotifications,
                    disableNotifications = if (replace) cfgObj.optBoolean("noNotif", current.config.disableNotifications) else current.config.disableNotifications,
                    learnedNextSelectors = if (replace) inNext else (current.config.learnedNextSelectors + inNext),
                    learnedPrevSelectors = if (replace) inPrev else (current.config.learnedPrevSelectors + inPrev),
                    customAdBlockRules = mergedAdRules
                )
            } else {
                current.config
            }

            val updatedSnapshot = VaultSnapshot(config = updatedConfig, items = finalItems)
            writeSnapshotLocked(updatedSnapshot)

            // Clean up any replaced/unused old covers and any imported covers not referenced
            val keptCovers = finalItems.mapNotNull { it.coverFileName }.toSet()
            oldCoverNames.filterNot { it in keptCovers }.forEach { deleteCoverFile(it) }
            importedCoverCache.values.filterNot { it in keptCovers }.forEach { deleteCoverFile(it) }

            updatedSnapshot to importedCount
        }
    }

    private fun writeEncryptedCoverLocked(rawBytes: ByteArray): String {
        val encryptedBytes = VaultCrypto.encrypt(rawBytes)
        val fileName = "cv_${UUID.randomUUID().toString().replace("-", "").take(16)}.enc"
        val dest = File(vaultDir, fileName)
        val tmp = File(vaultDir, "$fileName.tmp")
        try {
            tmp.writeBytes(encryptedBytes)
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        return fileName
    }

    private fun isValidCoverName(fileName: String): Boolean {
        return fileName.isNotBlank() &&
            !fileName.contains("..") &&
            !fileName.contains("/") &&
            !fileName.contains("\\")
    }

    private fun dedupKey(title: String, url: String): String {
        return "${title.trim().lowercase()}|${url.trim()}"
    }

    suspend fun wipeVault(): VaultSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock {
            coverRamCache.evictAll()
            val dir = vaultDir
            dir.listFiles()?.forEach { file ->
                if (file.name != ".nomedia") {
                    runCatching { file.delete() }
                }
            }
            val fresh = VaultSnapshot(config = createDefaultConfig(), items = emptyList())
            writeSnapshotLocked(fresh)
            fresh
        }
    }

    private fun deleteCoverFile(fileName: String) {
        coverRamCache.remove(fileName)
        runCatching {
            val target = File(vaultDir, fileName).canonicalFile
            val allowedDir = vaultDir.canonicalFile
            if (target.parentFile == allowedDir && target.exists()) {
                target.delete()
            }
        }
    }

    companion object {
        private const val VAULT_DIR_NAME = ".vlt"
        private const val INDEX_FILE_NAME = "idx.enc"
        private const val MAX_IMAGE_BYTES = 20 * 1024 * 1024
    }
}
