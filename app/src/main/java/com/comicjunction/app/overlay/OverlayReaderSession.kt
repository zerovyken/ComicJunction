package com.comicjunction.app.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class OverlaySourceMode {
    ONLINE_PANELS,
    OFFLINE_PUBLIC,
    OFFLINE_PRIVATE
}

data class OverlaySession(
    val mode: OverlaySourceMode,
    val manhwaId: Long,
    val isPrivate: Boolean,
    val title: String,
    val chapter: Int,
    val sourceUrl: String = "",
    val imageUrls: List<String> = emptyList(),
    val userAgent: String? = null,
    val cookies: String? = null,
    val nextUrl: String? = null,
    val prevUrl: String? = null,
    val desktopMode: Boolean = false,
    val availableOfflineChapters: List<Int> = emptyList(),
    val offlinePublicFiles: List<File> = emptyList(),
    val offlinePrivateNames: List<String> = emptyList()
)

/**
 * Strictly in-RAM bridge between Reader/Offline screens and [OverlayReaderService].
 * Zero plaintext data is ever written to disk.
 */
object OverlaySessionHolder {
    @Volatile
    var current: OverlaySession? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    fun setRunning(running: Boolean) {
        _isRunning.value = running
    }

    fun clear() {
        current = null
        _isRunning.value = false
    }
}
