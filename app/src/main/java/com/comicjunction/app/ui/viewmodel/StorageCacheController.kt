package com.comicjunction.app.ui.viewmodel

import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import coil.imageLoader
import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.catalog.CatalogRepository
import com.comicjunction.app.storage.CoverStorageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal class StorageCacheController(
    private val app: ComicJunctionApp,
    private val catalogRepo: CatalogRepository
) {
    suspend fun loadCoverStorageStats(): CoverStorageStats = app.coverStorage.getStorageStats()

    suspend fun loadSafeCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        directorySizeBytes(app.cacheDir) + catalogRepo.getCacheSizeBytes()
    }

    suspend fun clearSafeCache(): Long {
        val beforeBytes = withContext(Dispatchers.IO) {
            directorySizeBytes(app.cacheDir) + catalogRepo.getCacheSizeBytes()
        }
        withContext(Dispatchers.Main) {
            runCatching {
                val temp = WebView(app)
                temp.clearCache(true)
                temp.destroy()
            }
        }
        val catalogFreed = withContext(Dispatchers.IO) {
            catalogRepo.clearCache()
        }
        val tempFreed = withContext(Dispatchers.IO) {
            deleteChildrenRecursively(app.cacheDir)
        }
        runCatching {
            app.imageLoader.memoryCache?.clear()
        }
        return maxOf(beforeBytes, catalogFreed + tempFreed)
    }

    suspend fun loadReaderSiteDataBytes(): Long = withContext(Dispatchers.IO) {
        directorySizeBytes(File(app.dataDir, "app_webview"))
    }

    suspend fun clearReaderSiteData(): Long {
        val webViewDir = File(app.dataDir, "app_webview")
        val beforeBytes = withContext(Dispatchers.IO) {
            directorySizeBytes(webViewDir)
        }
        withContext(Dispatchers.Main) {
            runCatching { WebStorage.getInstance().deleteAllData() }
            runCatching {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
            runCatching {
                val temp = WebView(app)
                temp.clearCache(true)
                temp.clearFormData()
                temp.clearHistory()
                temp.destroy()
            }
        }
        withContext(Dispatchers.IO) {
            listOf(webViewDir, File(webViewDir, "Default")).forEach { base ->
                if (base.exists() && base.isDirectory) {
                    HEAVY_WEBVIEW_SUBDIRS.forEach { name ->
                        val target = File(base, name)
                        if (target.exists()) {
                            deleteChildrenRecursively(target)
                            runCatching { target.delete() }
                        }
                    }
                }
            }
        }
        runCatching { app.imageLoader.memoryCache?.clear() }
        val afterBytes = withContext(Dispatchers.IO) {
            directorySizeBytes(webViewDir)
        }
        return (beforeBytes - afterBytes).coerceAtLeast(0L)
    }

    private fun directorySizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) directorySizeBytes(child) else child.length()
        }
        return total
    }

    private fun deleteChildrenRecursively(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                freed += deleteChildrenRecursively(child)
                runCatching { child.delete() }
            } else {
                val len = child.length()
                if (runCatching { child.delete() }.getOrDefault(false)) {
                    freed += len
                }
            }
        }
        return freed
    }

    companion object {
        private val HEAVY_WEBVIEW_SUBDIRS = listOf(
            "Service Worker",
            "CacheStorage",
            "IndexedDB",
            "File System",
            "blob_storage",
            "Code Cache",
            "GPUCache",
            "DawnCache",
            "DawnGraphiteCache",
            "DawnWebGPUCache",
            "Local Storage",
            "Session Storage",
            "WebStorage",
            "Shared Dictionary",
            "databases"
        )
    }
}
