package com.comicjunction.app.backup

import android.content.Context
import android.net.Uri
import com.comicjunction.app.BuildConfig
import com.comicjunction.app.adblock.UserAdBlockRuleStore
import com.comicjunction.app.data.AppSettings
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.data.ManhwaRepository
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.data.NavLearningStore
import com.comicjunction.app.vault.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports and restores `.cjbackup` ZIP archives through SAF.
 * Public data lives under `public/`; private library data is encrypted in memory
 * into `private.enc` (AES-256-GCM + PBKDF2) without writing plaintext temp files.
 * `manifest.json` omits private counts, titles, URLs, and hints.
 */
class BackupManager(
    context: Context,
    private val repository: ManhwaRepository,
    private val settings: AppSettings,
    private val navLearning: NavLearningStore,
    private val vaultRepo: VaultRepository,
    private val userAdBlockRules: UserAdBlockRuleStore
) {
    private val appContext = context.applicationContext

    suspend fun exportToUri(
        uri: Uri,
        includePrivate: Boolean,
        privatePassword: String?
    ): Result<ExportResultSummary> = withContext(Dispatchers.IO) {
        runCatching {
            if (includePrivate && (privatePassword == null || privatePassword.length < MIN_PASSWORD_LEN)) {
                throw IllegalArgumentException("Create a password with at least $MIN_PASSWORD_LEN characters.")
            }

            val publicItems = repository.getAllOnce()
            val currentSettings = settings.state.value
            val (nextSelectors, prevSelectors) = navLearning.exportSelectors()

            val coversToWrite = LinkedHashMap<String, ByteArray>()
            val libraryArr = JSONArray()

            publicItems.forEachIndexed { index, entity ->
                val coverBytes = repository.readCoverBytes(entity.coverImagePath)
                var coverEntryName = ""
                if (coverBytes != null && coverBytes.isNotEmpty()) {
                    coverEntryName = "cover_${index + 1}.bin"
                    coversToWrite[coverEntryName] = coverBytes
                }
                libraryArr.put(
                    JSONObject().apply {
                        put("title", entity.title)
                        put("targetUrl", entity.targetUrl)
                        put("currentChapter", entity.currentChapter)
                        put("status", entity.status)
                        put("lastUpdated", entity.lastUpdated)
                        put("coverFile", coverEntryName)
                    }
                )
            }

            val settingsJson = JSONObject().apply {
                put("adBlockDefaultEnabled", currentSettings.adBlockDefaultEnabled)
                put("desktopModeEnabled", currentSettings.desktopModeEnabled)
                put("hapticsEnabled", currentSettings.hapticsEnabled)
                put("autoSaveUrlEnabled", currentSettings.autoSaveUrlEnabled)
                put("autoPinNotificationOnStart", currentSettings.autoPinNotificationOnStart)
                put("autoHideToolbarOnLaunch", currentSettings.autoHideToolbarOnLaunch)
                put("downloadCompressionKey", currentSettings.downloadCompressionKey)
                put("panelModeDefaultEnabled", currentSettings.panelModeDefaultEnabled)
                put("dnsProviderKey", currentSettings.dnsProviderKey)
                put("navNext", JSONObject().apply { nextSelectors.forEach { (k, v) -> put(k, v) } })
                put("navPrev", JSONObject().apply { prevSelectors.forEach { (k, v) -> put(k, v) } })
                put("userAdBlockRules", JSONArray(userAdBlockRules.exportJson()))
            }

            val encryptedPrivateBlob: ByteArray? = if (includePrivate && privatePassword != null) {
                val plainPrivate = vaultRepo.exportPayloadBytes()
                try {
                    BackupCrypto.encrypt(plainPrivate, privatePassword)
                } finally {
                    plainPrivate.fill(0)
                }
            } else {
                null
            }

            val manifestJson = JSONObject().apply {
                put("version", BackupManifest.CURRENT_VERSION)
                put("exportedAt", System.currentTimeMillis())
                put("appVersion", BuildConfig.VERSION_NAME)
                put("publicCount", publicItems.size)
                put("hasPrivate", encryptedPrivateBlob != null)
            }

            val outputStream = appContext.contentResolver.openOutputStream(uri)
                ?: throw IOException("Could not open the selected file for saving.")

            outputStream.use { rawOut ->
                ZipOutputStream(rawOut.buffered()).use { zos ->
                    writeZipEntry(zos, ENTRY_MANIFEST, manifestJson.toString().toByteArray(Charsets.UTF_8))
                    writeZipEntry(zos, ENTRY_PUBLIC_LIBRARY, libraryArr.toString().toByteArray(Charsets.UTF_8))
                    writeZipEntry(zos, ENTRY_PUBLIC_SETTINGS, settingsJson.toString().toByteArray(Charsets.UTF_8))
                    coversToWrite.forEach { (fileName, bytes) ->
                        writeZipEntry(zos, "$ENTRY_PUBLIC_COVERS_PREFIX$fileName", bytes)
                    }
                    if (encryptedPrivateBlob != null) {
                        writeZipEntry(zos, ENTRY_PRIVATE_ENC, encryptedPrivateBlob)
                    }
                }
            }

            ExportResultSummary(
                mainCount = publicItems.size,
                includedPrivate = encryptedPrivateBlob != null
            )
        }
    }

    suspend fun inspectBackup(uri: Uri): Result<BackupManifest> = withContext(Dispatchers.IO) {
        runCatching {
            var manifestBytes: ByteArray? = null
            var hasLibraryEntry = false
            var hasPrivateEntry = false

            val inputStream = appContext.contentResolver.openInputStream(uri)
                ?: throw InvalidBackupException("Could not open the selected backup file.")

            inputStream.use { rawIn ->
                ZipInputStream(rawIn.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && isSafeZipEntryName(name)) {
                            when (name) {
                                ENTRY_MANIFEST -> manifestBytes = readEntryCapped(zis, MAX_MANIFEST_BYTES)
                                ENTRY_PUBLIC_LIBRARY -> hasLibraryEntry = true
                                ENTRY_PRIVATE_ENC -> hasPrivateEntry = true
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            val rawManifest = manifestBytes
                ?: throw InvalidBackupException("This file is not a valid ComicJunction backup.")
            if (!hasLibraryEntry && !hasPrivateEntry) {
                throw InvalidBackupException("This backup file is empty.")
            }

            val obj = runCatching { JSONObject(String(rawManifest, Charsets.UTF_8)) }
                .getOrElse { throw InvalidBackupException("Backup metadata could not be read.") }

            val version = obj.optInt("version", 0)
            if (version < 1 || version > BackupManifest.CURRENT_VERSION) {
                throw InvalidBackupException("This backup was created by a newer version of ComicJunction.")
            }

            BackupManifest(
                version = version,
                exportedAt = obj.optLong("exportedAt", 0L),
                appVersion = obj.optString("appVersion", ""),
                publicCount = obj.optInt("publicCount", 0).coerceAtLeast(0),
                hasPrivate = obj.optBoolean("hasPrivate", false) || hasPrivateEntry
            )
        }
    }

    /**
     * Imports main library data (no password required) and optionally decrypts + imports
     * the password-protected private library (`private.enc`).
     *
     * When [includePrivate] is true and a private archive exists, password verification happens
     * BEFORE any database or vault mutations so a wrong password never leaves partial state.
     */
    suspend fun importFromUri(
        uri: Uri,
        replaceExisting: Boolean,
        includePrivate: Boolean,
        privatePassword: String?
    ): Result<ImportResultSummary> = withContext(Dispatchers.IO) {
        runCatching {
            if (includePrivate && privatePassword.isNullOrEmpty()) {
                throw WrongPasswordException()
            }

            var manifestBytes: ByteArray? = null
            var libraryBytes: ByteArray? = null
            var settingsBytes: ByteArray? = null
            var privateEncBytes: ByteArray? = null
            val publicCovers = LinkedHashMap<String, ByteArray>()

            val inputStream = appContext.contentResolver.openInputStream(uri)
                ?: throw InvalidBackupException("Could not open the selected backup file.")

            inputStream.use { rawIn ->
                ZipInputStream(rawIn.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && isSafeZipEntryName(name)) {
                            when {
                                name == ENTRY_MANIFEST ->
                                    manifestBytes = readEntryCapped(zis, MAX_MANIFEST_BYTES)
                                name == ENTRY_PUBLIC_LIBRARY ->
                                    libraryBytes = readEntryCapped(zis, MAX_LIBRARY_BYTES)
                                name == ENTRY_PUBLIC_SETTINGS ->
                                    settingsBytes = readEntryCapped(zis, MAX_SETTINGS_BYTES)
                                name == ENTRY_PRIVATE_ENC && includePrivate ->
                                    privateEncBytes = readEntryCapped(zis, MAX_PRIVATE_ENC_BYTES)
                                name.startsWith(ENTRY_PUBLIC_COVERS_PREFIX) -> {
                                    val leafName = name.removePrefix(ENTRY_PUBLIC_COVERS_PREFIX)
                                    if (isSafeLeafFileName(leafName)) {
                                        publicCovers[leafName] = readEntryCapped(zis, MAX_COVER_BYTES)
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            if (manifestBytes == null) {
                throw InvalidBackupException("This file is not a valid ComicJunction backup.")
            }

            // 1. Verify and decrypt private.enc FIRST before mutating any local data
            val encBytes = privateEncBytes
            val decryptedPrivateBytes: ByteArray? = if (includePrivate && encBytes != null) {
                val pwd = privatePassword ?: throw WrongPasswordException()
                BackupCrypto.decrypt(encBytes, pwd)
            } else {
                null
            }

            var importedMainCount = 0
            var importedPrivateCount = 0

            try {
                // 2. Import main library
                libraryBytes?.let { rawLibrary ->
                    val arr = JSONArray(String(rawLibrary, Charsets.UTF_8))
                    if (replaceExisting) {
                        repository.deleteAllWithCovers()
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val title = obj.optString("title").trim()
                            val url = obj.optString("targetUrl").trim()
                            if (title.isEmpty() || url.isEmpty()) continue
                            val coverFile = obj.optString("coverFile").takeIf { it.isNotBlank() }
                            val savedCoverPath = coverFile?.let { key ->
                                publicCovers[key]?.let { bytes ->
                                    repository.saveRawCoverBytes(bytes).getOrNull()
                                }
                            }
                            repository.insert(
                                ManhwaEntity(
                                    title = title,
                                    coverImagePath = savedCoverPath,
                                    targetUrl = url,
                                    currentChapter = obj.optInt("currentChapter", 0).coerceAtLeast(0),
                                    status = obj.optString("status", ManhwaStatus.READING)
                                        .ifBlank { ManhwaStatus.READING },
                                    lastUpdated = obj.optLong("lastUpdated", System.currentTimeMillis())
                                )
                            )
                            importedMainCount++
                        }
                    } else {
                        val existingByKey = LinkedHashMap<String, ManhwaEntity>()
                        repository.getAllOnce().forEach { entity ->
                            existingByKey[dedupKey(entity.title, entity.targetUrl)] = entity
                        }
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val title = obj.optString("title").trim()
                            val url = obj.optString("targetUrl").trim()
                            if (title.isEmpty() || url.isEmpty()) continue
                            val incomingCh = obj.optInt("currentChapter", 0).coerceAtLeast(0)
                            val incomingStatus = obj.optString("status", ManhwaStatus.READING)
                                .ifBlank { ManhwaStatus.READING }
                            val incomingTs = obj.optLong("lastUpdated", System.currentTimeMillis())
                            val coverFile = obj.optString("coverFile").takeIf { it.isNotBlank() }

                            val key = dedupKey(title, url)
                            val existing = existingByKey[key]
                            if (existing == null) {
                                val savedCoverPath = coverFile?.let { ck ->
                                    publicCovers[ck]?.let { bytes ->
                                        repository.saveRawCoverBytes(bytes).getOrNull()
                                    }
                                }
                                val entity = ManhwaEntity(
                                    title = title,
                                    coverImagePath = savedCoverPath,
                                    targetUrl = url,
                                    currentChapter = incomingCh,
                                    status = incomingStatus,
                                    lastUpdated = incomingTs
                                )
                                val newId = repository.insert(entity)
                                existingByKey[key] = entity.copy(id = newId)
                                importedMainCount++
                            } else if (incomingTs > existing.lastUpdated || existing.coverImagePath.isNullOrBlank()) {
                                val newCover = if (existing.coverImagePath.isNullOrBlank() && coverFile != null) {
                                    publicCovers[coverFile]?.let { bytes ->
                                        repository.saveRawCoverBytes(bytes).getOrNull()
                                    }
                                } else {
                                    null
                                }
                                val shouldUpdateMeta = incomingTs > existing.lastUpdated
                                if (shouldUpdateMeta || newCover != null) {
                                    val updated = existing.copy(
                                        currentChapter = if (shouldUpdateMeta) incomingCh else existing.currentChapter,
                                        status = if (shouldUpdateMeta) incomingStatus else existing.status,
                                        lastUpdated = if (shouldUpdateMeta) incomingTs else existing.lastUpdated,
                                        coverImagePath = newCover ?: existing.coverImagePath
                                    )
                                    repository.update(updated)
                                    existingByKey[key] = updated
                                    importedMainCount++
                                }
                            }
                        }
                    }
                }

                // 3. Import public settings & learned site button selectors
                settingsBytes?.let { rawSettings ->
                    val sObj = JSONObject(String(rawSettings, Charsets.UTF_8))
                    if (replaceExisting) {
                        val cur = settings.state.value
                        settings.applyBackupSettings(
                            adBlockDefaultEnabled = sObj.optBoolean("adBlockDefaultEnabled", cur.adBlockDefaultEnabled),
                            desktopModeEnabled = sObj.optBoolean("desktopModeEnabled", cur.desktopModeEnabled),
                            hapticsEnabled = sObj.optBoolean("hapticsEnabled", cur.hapticsEnabled),
                            autoSaveUrlEnabled = sObj.optBoolean("autoSaveUrlEnabled", cur.autoSaveUrlEnabled),
                            autoPinNotificationOnStart = sObj.optBoolean("autoPinNotificationOnStart", cur.autoPinNotificationOnStart),
                            autoHideToolbarOnLaunch = sObj.optBoolean("autoHideToolbarOnLaunch", cur.autoHideToolbarOnLaunch),
                            downloadCompressionKey = sObj.optString("downloadCompressionKey", cur.downloadCompressionKey)
                                .ifBlank { cur.downloadCompressionKey },
                            panelModeDefaultEnabled = sObj.optBoolean("panelModeDefaultEnabled", cur.panelModeDefaultEnabled),
                            dnsProviderKey = sObj.optString("dnsProviderKey", cur.dnsProviderKey)
                                .ifBlank { cur.dnsProviderKey }
                        )
                    }
                    val nextMap = mutableMapOf<String, String>()
                    sObj.optJSONObject("navNext")?.let { obj ->
                        obj.keys().forEach { k ->
                            val v = obj.optString(k)
                            if (v.isNotBlank()) nextMap[k] = v
                        }
                    }
                    val prevMap = mutableMapOf<String, String>()
                    sObj.optJSONObject("navPrev")?.let { obj ->
                        obj.keys().forEach { k ->
                            val v = obj.optString(k)
                            if (v.isNotBlank()) prevMap[k] = v
                        }
                    }
                    if (nextMap.isNotEmpty() || prevMap.isNotEmpty() || replaceExisting) {
                        navLearning.importSelectors(nextMap, prevMap, replace = replaceExisting)
                    }
                    sObj.optJSONArray("userAdBlockRules")?.let { rulesArr ->
                        userAdBlockRules.importJson(rulesArr.toString(), replace = replaceExisting)
                    } ?: run {
                        if (replaceExisting) userAdBlockRules.clearAll()
                    }
                }

                // 4. Import decrypted Private Hub payload (re-encrypted with local Keystore key)
                if (decryptedPrivateBytes != null) {
                    val (_, count) = vaultRepo.importPayloadBytes(
                        plainBytes = decryptedPrivateBytes,
                        replace = replaceExisting
                    )
                    importedPrivateCount = count
                }
            } finally {
                decryptedPrivateBytes?.fill(0)
            }

            ImportResultSummary(
                mainCount = importedMainCount,
                privateCount = importedPrivateCount,
                includedPrivate = decryptedPrivateBytes != null,
                replaced = replaceExisting
            )
        }
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name)
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun readEntryCapped(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zis.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw InvalidBackupException("Backup file contains data that is too large.")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun isSafeZipEntryName(name: String): Boolean {
        return name.isNotBlank() &&
            !name.startsWith("/") &&
            !name.startsWith("\\") &&
            !name.contains("..") &&
            !name.contains("\\")
    }

    private fun isSafeLeafFileName(name: String): Boolean {
        return name.isNotBlank() &&
            !name.contains("/") &&
            !name.contains("\\") &&
            !name.contains("..")
    }

    private fun dedupKey(title: String, url: String): String {
        return "${title.trim().lowercase()}|${url.trim()}"
    }

    companion object {
        const val MIN_PASSWORD_LEN = 4
        const val BACKUP_EXTENSION = "cjbackup"

        private const val ENTRY_MANIFEST = "manifest.json"
        private const val ENTRY_PUBLIC_LIBRARY = "public/library.json"
        private const val ENTRY_PUBLIC_SETTINGS = "public/settings.json"
        private const val ENTRY_PUBLIC_COVERS_PREFIX = "public/covers/"
        private const val ENTRY_PRIVATE_ENC = "private.enc"

        private const val MAX_MANIFEST_BYTES = 64 * 1024
        private const val MAX_LIBRARY_BYTES = 10 * 1024 * 1024
        private const val MAX_SETTINGS_BYTES = 1024 * 1024
        private const val MAX_COVER_BYTES = 20 * 1024 * 1024
        private const val MAX_PRIVATE_ENC_BYTES = 100 * 1024 * 1024

        fun defaultBackupFileName(): String {
            val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            return "ComicJunction_Backup_$stamp.$BACKUP_EXTENSION"
        }
    }
}
