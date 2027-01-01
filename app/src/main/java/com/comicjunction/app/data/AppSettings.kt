package com.comicjunction.app.data

import android.content.Context
import androidx.compose.runtime.Immutable
import com.comicjunction.app.network.DnsProvider
import com.comicjunction.app.network.DohDnsResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class SettingsState(
    val adBlockDefaultEnabled: Boolean = true,
    val desktopModeEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val autoSaveUrlEnabled: Boolean = true,
    val autoPinNotificationOnStart: Boolean = false,
    val autoHideToolbarOnLaunch: Boolean = false,
    val hasSeenTutorial: Boolean = false,
    val downloadCompressionKey: String = "balanced",
    val panelModeDefaultEnabled: Boolean = false,
    val dnsProviderKey: String = DnsProvider.SYSTEM.key,
    val nightModeEnabled: Boolean = false,
    val nightDimLevel: Float = 0.35f,
    val nightWarmthLevel: Float = 0.20f,
    val amoledBlackEnabled: Boolean = false,
    val noVolumeModeEnabled: Boolean = false,
    val volumeKeyNavEnabled: Boolean = false,
    val resumeScrollEnabled: Boolean = true,
    val autoScrollPresetKey: String = AutoScrollPreset.CONTINUOUS.key,
    val autoScrollSpeed: Float = 65f,
    val autoScrollChunkPauseMs: Int = 1800,
    val tapZonesEnabled: Boolean = false,
    val keepScreenOnEnabled: Boolean = false,
    val readTimerMinutes: Int = 0,
    val inactivityTimeoutSec: Int = 0,
    val librarySortKey: String = LibrarySort.LAST_UPDATED.key,
    val exportQualityKey: String = ExportQuality.BALANCED.key,
    val fastDownloadEnabled: Boolean = false,
    val fastDownloadConcurrency: Int = 4,
    val skipExistingOnDownload: Boolean = true,
    val localServerPort: Int = 8765,
    val localServerSyncLibrary: Boolean = false,
    val localServerAllowProgressSync: Boolean = true,
    val localServerAllowOffline: Boolean = true,
    val localServerAllowDiscover: Boolean = true,
    val localServerAllowProxy: Boolean = true,
    val localServerHasPassword: Boolean = false,
    val autoCheckAppUpdates: Boolean = true,
    val includeBetaAppUpdates: Boolean = false,
    val lastAppUpdateCheckMs: Long = 0L,
    val skippedAppVersionCode: Int = 0,
    val skippedAppVersionName: String = "",
    val lastSeenAppVersionCode: Int = 0
)

class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _state = MutableStateFlow(readState().also {
        DohDnsResolver.setProvider(DnsProvider.fromKey(it.dnsProviderKey))
    })
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private fun readState(): SettingsState = SettingsState(
        adBlockDefaultEnabled = prefs.getBoolean(KEY_ADBLOCK_DEFAULT, true),
        desktopModeEnabled = prefs.getBoolean(KEY_DESKTOP_MODE, false),
        hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
        autoSaveUrlEnabled = prefs.getBoolean(KEY_AUTO_SAVE_URL, true),
        autoPinNotificationOnStart = prefs.getBoolean(KEY_AUTO_PIN_NOTIF, false),
        autoHideToolbarOnLaunch = prefs.getBoolean(KEY_AUTO_HIDE_TOOLBAR, false),
        hasSeenTutorial = prefs.getBoolean(KEY_HAS_SEEN_TUTORIAL, false),
        downloadCompressionKey = prefs.getString(KEY_DOWNLOAD_COMPRESSION, "balanced") ?: "balanced",
        panelModeDefaultEnabled = prefs.getBoolean(KEY_PANEL_MODE_DEFAULT, false),
        dnsProviderKey = prefs.getString(KEY_DNS_PROVIDER, DnsProvider.SYSTEM.key) ?: DnsProvider.SYSTEM.key,
        nightModeEnabled = prefs.getBoolean(KEY_NIGHT_MODE, false),
        nightDimLevel = prefs.getFloat(KEY_NIGHT_DIM, 0.35f).coerceIn(0f, 0.80f),
        nightWarmthLevel = prefs.getFloat(KEY_NIGHT_WARMTH, 0.20f).coerceIn(0f, 0.65f),
        amoledBlackEnabled = prefs.getBoolean(KEY_AMOLED_BLACK, false),
        noVolumeModeEnabled = prefs.getBoolean(KEY_NO_VOLUME_MODE, false),
        volumeKeyNavEnabled = prefs.getBoolean(KEY_VOLUME_KEY_NAV, false),
        resumeScrollEnabled = prefs.getBoolean(KEY_RESUME_SCROLL, true),
        autoScrollPresetKey = prefs.getString(KEY_AUTO_SCROLL_PRESET, AutoScrollPreset.CONTINUOUS.key)
            ?: AutoScrollPreset.CONTINUOUS.key,
        autoScrollSpeed = prefs.getFloat(KEY_AUTO_SCROLL_SPEED, 65f).coerceIn(15f, 220f),
        autoScrollChunkPauseMs = prefs.getInt(KEY_AUTO_SCROLL_PAUSE_MS, 1800).coerceIn(500, 5000),
        tapZonesEnabled = prefs.getBoolean(KEY_TAP_ZONES, false),
        keepScreenOnEnabled = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false),
        readTimerMinutes = prefs.getInt(KEY_READ_TIMER_MIN, 0).coerceIn(0, 240),
        inactivityTimeoutSec = prefs.getInt(KEY_INACTIVITY_SEC, 0).coerceIn(0, 3600),
        librarySortKey = prefs.getString(KEY_LIBRARY_SORT, LibrarySort.LAST_UPDATED.key)
            ?: LibrarySort.LAST_UPDATED.key,
        exportQualityKey = prefs.getString(KEY_EXPORT_QUALITY, ExportQuality.BALANCED.key)
            ?: ExportQuality.BALANCED.key,
        fastDownloadEnabled = prefs.getBoolean(KEY_FAST_DOWNLOAD, false),
        fastDownloadConcurrency = prefs.getInt(KEY_FAST_DOWNLOAD_CONCURRENCY, 4).coerceIn(2, 8),
        skipExistingOnDownload = prefs.getBoolean(KEY_SKIP_EXISTING_ON_DOWNLOAD, true),
        localServerPort = prefs.getInt(KEY_LOCAL_SERVER_PORT, 8765).coerceIn(1024, 65535),
        localServerSyncLibrary = prefs.getBoolean(KEY_LOCAL_SERVER_SYNC_LIB, false),
        localServerAllowProgressSync = prefs.getBoolean(KEY_LOCAL_SERVER_PROGRESS_SYNC, true),
        localServerAllowOffline = prefs.getBoolean(KEY_LOCAL_SERVER_OFFLINE, true),
        localServerAllowDiscover = prefs.getBoolean(KEY_LOCAL_SERVER_DISCOVER, true),
        localServerAllowProxy = prefs.getBoolean(KEY_LOCAL_SERVER_PROXY, true),
        localServerHasPassword = !prefs.getString(KEY_LOCAL_SERVER_PASS_HASH, null).isNullOrBlank(),
        autoCheckAppUpdates = prefs.getBoolean(KEY_AUTO_CHECK_APP_UPDATES, true),
        includeBetaAppUpdates = prefs.getBoolean(KEY_INCLUDE_BETA_APP_UPDATES, false),
        lastAppUpdateCheckMs = prefs.getLong(KEY_LAST_APP_UPDATE_CHECK_MS, 0L).coerceAtLeast(0L),
        skippedAppVersionCode = prefs.getInt(KEY_SKIPPED_APP_VERSION_CODE, 0).coerceAtLeast(0),
        skippedAppVersionName = prefs.getString(KEY_SKIPPED_APP_VERSION_NAME, "").orEmpty(),
        lastSeenAppVersionCode = prefs.getInt(KEY_LAST_SEEN_APP_VERSION_CODE, 0).coerceAtLeast(0)
    )

    fun setAdBlockDefaultEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ADBLOCK_DEFAULT, enabled).apply()
        _state.value = _state.value.copy(adBlockDefaultEnabled = enabled)
    }

    fun setDesktopModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DESKTOP_MODE, enabled).apply()
        _state.value = _state.value.copy(desktopModeEnabled = enabled)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply()
        _state.value = _state.value.copy(hapticsEnabled = enabled)
    }

    fun setAutoSaveUrlEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SAVE_URL, enabled).apply()
        _state.value = _state.value.copy(autoSaveUrlEnabled = enabled)
    }

    fun setAutoPinNotificationOnStart(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_PIN_NOTIF, enabled).apply()
        _state.value = _state.value.copy(autoPinNotificationOnStart = enabled)
    }

    fun setAutoHideToolbarOnLaunch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_HIDE_TOOLBAR, enabled).apply()
        _state.value = _state.value.copy(autoHideToolbarOnLaunch = enabled)
    }

    fun setHasSeenTutorial(seen: Boolean) {
        prefs.edit().putBoolean(KEY_HAS_SEEN_TUTORIAL, seen).apply()
        _state.value = _state.value.copy(hasSeenTutorial = seen)
    }

    fun setDownloadCompressionKey(key: String) {
        prefs.edit().putString(KEY_DOWNLOAD_COMPRESSION, key).apply()
        _state.value = _state.value.copy(downloadCompressionKey = key)
    }

    fun setPanelModeDefaultEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PANEL_MODE_DEFAULT, enabled).apply()
        _state.value = _state.value.copy(panelModeDefaultEnabled = enabled)
    }

    fun setDnsProviderKey(key: String) {
        val provider = DnsProvider.fromKey(key)
        prefs.edit().putString(KEY_DNS_PROVIDER, provider.key).apply()
        DohDnsResolver.setProvider(provider)
        _state.value = _state.value.copy(dnsProviderKey = provider.key)
    }

    fun setNightModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NIGHT_MODE, enabled).apply()
        _state.value = _state.value.copy(nightModeEnabled = enabled)
    }

    fun setNightDimLevel(level: Float) {
        val safe = level.coerceIn(0f, 0.80f)
        prefs.edit().putFloat(KEY_NIGHT_DIM, safe).apply()
        _state.value = _state.value.copy(nightDimLevel = safe)
    }

    fun setNightWarmthLevel(level: Float) {
        val safe = level.coerceIn(0f, 0.65f)
        prefs.edit().putFloat(KEY_NIGHT_WARMTH, safe).apply()
        _state.value = _state.value.copy(nightWarmthLevel = safe)
    }

    fun setAmoledBlackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AMOLED_BLACK, enabled).apply()
        _state.value = _state.value.copy(amoledBlackEnabled = enabled)
    }

    fun setNoVolumeModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NO_VOLUME_MODE, enabled).apply()
        _state.value = _state.value.copy(noVolumeModeEnabled = enabled)
    }

    fun setVolumeKeyNavEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOLUME_KEY_NAV, enabled).apply()
        _state.value = _state.value.copy(volumeKeyNavEnabled = enabled)
    }

    fun setResumeScrollEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RESUME_SCROLL, enabled).apply()
        _state.value = _state.value.copy(resumeScrollEnabled = enabled)
    }

    fun setAutoScrollPresetKey(key: String) {
        val preset = AutoScrollPreset.fromKey(key)
        prefs.edit().putString(KEY_AUTO_SCROLL_PRESET, preset.key).apply()
        _state.value = _state.value.copy(autoScrollPresetKey = preset.key)
    }

    fun setAutoScrollSpeed(speed: Float) {
        val safe = speed.coerceIn(15f, 220f)
        prefs.edit().putFloat(KEY_AUTO_SCROLL_SPEED, safe).apply()
        _state.value = _state.value.copy(autoScrollSpeed = safe)
    }

    fun setAutoScrollChunkPauseMs(pauseMs: Int) {
        val safe = pauseMs.coerceIn(500, 5000)
        prefs.edit().putInt(KEY_AUTO_SCROLL_PAUSE_MS, safe).apply()
        _state.value = _state.value.copy(autoScrollChunkPauseMs = safe)
    }

    fun setTapZonesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TAP_ZONES, enabled).apply()
        _state.value = _state.value.copy(tapZonesEnabled = enabled)
    }

    fun setKeepScreenOnEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
        _state.value = _state.value.copy(keepScreenOnEnabled = enabled)
    }

    fun setReadTimerMinutes(minutes: Int) {
        val safe = minutes.coerceIn(0, 240)
        prefs.edit().putInt(KEY_READ_TIMER_MIN, safe).apply()
        _state.value = _state.value.copy(readTimerMinutes = safe)
    }

    fun setInactivityTimeoutSec(seconds: Int) {
        val safe = seconds.coerceIn(0, 3600)
        prefs.edit().putInt(KEY_INACTIVITY_SEC, safe).apply()
        _state.value = _state.value.copy(inactivityTimeoutSec = safe)
    }

    fun setLibrarySortKey(key: String) {
        val sort = LibrarySort.fromKey(key)
        prefs.edit().putString(KEY_LIBRARY_SORT, sort.key).apply()
        _state.value = _state.value.copy(librarySortKey = sort.key)
    }

    fun setExportQualityKey(key: String) {
        val quality = ExportQuality.fromKey(key)
        prefs.edit().putString(KEY_EXPORT_QUALITY, quality.key).apply()
        _state.value = _state.value.copy(exportQualityKey = quality.key)
    }

    fun setFastDownloadEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FAST_DOWNLOAD, enabled).apply()
        _state.value = _state.value.copy(fastDownloadEnabled = enabled)
    }

    fun setFastDownloadConcurrency(count: Int) {
        val safe = count.coerceIn(2, 8)
        prefs.edit().putInt(KEY_FAST_DOWNLOAD_CONCURRENCY, safe).apply()
        _state.value = _state.value.copy(fastDownloadConcurrency = safe)
    }

    fun setLocalServerPort(port: Int) {
        val safe = port.coerceIn(1024, 65535)
        prefs.edit().putInt(KEY_LOCAL_SERVER_PORT, safe).apply()
        _state.value = _state.value.copy(localServerPort = safe)
    }

    fun setLocalServerSyncLibrary(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_SERVER_SYNC_LIB, enabled).apply()
        _state.value = _state.value.copy(localServerSyncLibrary = enabled)
    }

    fun setLocalServerAllowProgressSync(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_SERVER_PROGRESS_SYNC, enabled).apply()
        _state.value = _state.value.copy(localServerAllowProgressSync = enabled)
    }

    fun setLocalServerAllowOffline(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_SERVER_OFFLINE, enabled).apply()
        _state.value = _state.value.copy(localServerAllowOffline = enabled)
    }

    fun setLocalServerAllowDiscover(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_SERVER_DISCOVER, enabled).apply()
        _state.value = _state.value.copy(localServerAllowDiscover = enabled)
    }

    fun setLocalServerAllowProxy(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_SERVER_PROXY, enabled).apply()
        _state.value = _state.value.copy(localServerAllowProxy = enabled)
    }

    fun setLocalServerPassword(plain: String) {
        val trimmed = plain.trim()
        if (trimmed.isEmpty()) {
            prefs.edit()
                .remove(KEY_LOCAL_SERVER_PASS_HASH)
                .remove(KEY_LOCAL_SERVER_PASS_SALT)
                .putBoolean(KEY_LOCAL_SERVER_SYNC_LIB, false)
                .apply()
            _state.value = _state.value.copy(
                localServerHasPassword = false,
                localServerSyncLibrary = false
            )
            return
        }
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val hashHex = deriveLocalServerPasswordHash(saltHex, trimmed)
        prefs.edit()
            .putString(KEY_LOCAL_SERVER_PASS_SALT, saltHex)
            .putString(KEY_LOCAL_SERVER_PASS_HASH, hashHex)
            .apply()
        _state.value = _state.value.copy(localServerHasPassword = true)
    }

    fun getLocalServerPasswordFingerprint(): String {
        val saltHex = prefs.getString(KEY_LOCAL_SERVER_PASS_SALT, null).orEmpty()
        val storedHash = prefs.getString(KEY_LOCAL_SERVER_PASS_HASH, null).orEmpty()
        if (saltHex.isEmpty() || storedHash.isEmpty()) return ""
        return "$saltHex:$storedHash"
    }

    fun verifyLocalServerPassword(candidate: String): Boolean {
        val saltHex = prefs.getString(KEY_LOCAL_SERVER_PASS_SALT, null) ?: return false
        val storedHash = prefs.getString(KEY_LOCAL_SERVER_PASS_HASH, null) ?: return false
        val trimmed = candidate.trim()
        val candidateHash = if (storedHash.startsWith(PBKDF2_PREFIX)) {
            val iterations = storedHash
                .removePrefix(PBKDF2_PREFIX)
                .substringBefore('$')
                .toIntOrNull()
                ?.takeIf { it > 0 }
                ?: return false
            deriveLocalServerPasswordHash(saltHex, trimmed, iterations)
        } else {
            // Backward compatibility with legacy single-round salted SHA-256 hashes.
            sha256Hex("$saltHex:$trimmed")
        }
        return java.security.MessageDigest.isEqual(
            storedHash.toByteArray(Charsets.UTF_8),
            candidateHash.toByteArray(Charsets.UTF_8)
        )
    }

    private fun deriveLocalServerPasswordHash(
        saltHex: String,
        password: String,
        iterations: Int = PBKDF2_ITERATIONS
    ): String {
        val saltBytes = saltHex.chunked(2).mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
        val spec = javax.crypto.spec.PBEKeySpec(
            password.toCharArray(),
            saltBytes,
            iterations,
            PBKDF2_KEY_BITS
        )
        return try {
            val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val derived = factory.generateSecret(spec).encoded
            "$PBKDF2_PREFIX$iterations\$${derived.joinToString("") { "%02x".format(it) }}"
        } finally {
            spec.clearPassword()
        }
    }

    fun setAutoCheckAppUpdates(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK_APP_UPDATES, enabled).apply()
        _state.value = _state.value.copy(autoCheckAppUpdates = enabled)
    }

    fun setIncludeBetaAppUpdates(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_INCLUDE_BETA_APP_UPDATES, enabled).apply()
        _state.value = _state.value.copy(includeBetaAppUpdates = enabled)
    }

    fun setLastAppUpdateCheckMs(timestampMs: Long) {
        val safe = timestampMs.coerceAtLeast(0L)
        prefs.edit().putLong(KEY_LAST_APP_UPDATE_CHECK_MS, safe).apply()
        _state.value = _state.value.copy(lastAppUpdateCheckMs = safe)
    }

    fun setSkippedAppVersion(versionCode: Int, versionName: String) {
        val safeCode = versionCode.coerceAtLeast(0)
        val safeName = versionName.trim()
        prefs.edit()
            .putInt(KEY_SKIPPED_APP_VERSION_CODE, safeCode)
            .putString(KEY_SKIPPED_APP_VERSION_NAME, safeName)
            .apply()
        _state.value = _state.value.copy(
            skippedAppVersionCode = safeCode,
            skippedAppVersionName = safeName
        )
    }

    fun setLastSeenAppVersionCode(versionCode: Int) {
        val safe = versionCode.coerceAtLeast(0)
        prefs.edit().putInt(KEY_LAST_SEEN_APP_VERSION_CODE, safe).apply()
        _state.value = _state.value.copy(lastSeenAppVersionCode = safe)
    }

    private fun sha256Hex(input: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun applyBackupSettings(
        adBlockDefaultEnabled: Boolean,
        desktopModeEnabled: Boolean,
        hapticsEnabled: Boolean,
        autoSaveUrlEnabled: Boolean,
        autoPinNotificationOnStart: Boolean,
        autoHideToolbarOnLaunch: Boolean,
        downloadCompressionKey: String,
        panelModeDefaultEnabled: Boolean = _state.value.panelModeDefaultEnabled,
        dnsProviderKey: String = _state.value.dnsProviderKey
    ) {
        val provider = DnsProvider.fromKey(dnsProviderKey)
        prefs.edit()
            .putBoolean(KEY_ADBLOCK_DEFAULT, adBlockDefaultEnabled)
            .putBoolean(KEY_DESKTOP_MODE, desktopModeEnabled)
            .putBoolean(KEY_HAPTICS, hapticsEnabled)
            .putBoolean(KEY_AUTO_SAVE_URL, autoSaveUrlEnabled)
            .putBoolean(KEY_AUTO_PIN_NOTIF, autoPinNotificationOnStart)
            .putBoolean(KEY_AUTO_HIDE_TOOLBAR, autoHideToolbarOnLaunch)
            .putString(KEY_DOWNLOAD_COMPRESSION, downloadCompressionKey)
            .putBoolean(KEY_PANEL_MODE_DEFAULT, panelModeDefaultEnabled)
            .putString(KEY_DNS_PROVIDER, provider.key)
            .apply()
        DohDnsResolver.setProvider(provider)
        _state.value = readState()
    }

    fun setSkipExistingOnDownload(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SKIP_EXISTING_ON_DOWNLOAD, enabled).apply()
        _state.value = _state.value.copy(skipExistingOnDownload = enabled)
    }

    companion object {
        private const val PREFS_NAME = "comic_junction_settings"
        private const val KEY_ADBLOCK_DEFAULT = "adblock_default_enabled"
        private const val KEY_DESKTOP_MODE = "desktop_mode_enabled"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_AUTO_SAVE_URL = "auto_save_url_enabled"
        private const val KEY_AUTO_PIN_NOTIF = "auto_pin_notification_on_start"
        private const val KEY_AUTO_HIDE_TOOLBAR = "auto_hide_toolbar_on_launch"
        private const val KEY_HAS_SEEN_TUTORIAL = "has_seen_tutorial"
        private const val KEY_DOWNLOAD_COMPRESSION = "download_compression_key"
        private const val KEY_PANEL_MODE_DEFAULT = "panel_mode_default_enabled"
        private const val KEY_DNS_PROVIDER = "dns_provider_key"
        private const val KEY_NIGHT_MODE = "night_mode_enabled"
        private const val KEY_NIGHT_DIM = "night_dim_level"
        private const val KEY_NIGHT_WARMTH = "night_warmth_level"
        private const val KEY_AMOLED_BLACK = "amoled_black_enabled"
        private const val KEY_NO_VOLUME_MODE = "no_volume_mode_enabled"
        private const val KEY_VOLUME_KEY_NAV = "volume_key_nav_enabled"
        private const val KEY_RESUME_SCROLL = "resume_scroll_enabled"
        private const val KEY_AUTO_SCROLL_PRESET = "auto_scroll_preset"
        private const val KEY_AUTO_SCROLL_SPEED = "auto_scroll_speed"
        private const val KEY_AUTO_SCROLL_PAUSE_MS = "auto_scroll_pause_ms"
        private const val KEY_TAP_ZONES = "tap_zones_enabled"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on_enabled"
        private const val KEY_READ_TIMER_MIN = "read_timer_minutes"
        private const val KEY_INACTIVITY_SEC = "inactivity_timeout_sec"
        private const val KEY_LIBRARY_SORT = "library_sort_key"
        private const val KEY_EXPORT_QUALITY = "export_quality_key"
        private const val KEY_FAST_DOWNLOAD = "fast_download_enabled"
        private const val KEY_FAST_DOWNLOAD_CONCURRENCY = "fast_download_concurrency"
        private const val KEY_SKIP_EXISTING_ON_DOWNLOAD = "skip_existing_on_download"
        private const val KEY_LOCAL_SERVER_PORT = "local_server_port"
        private const val KEY_LOCAL_SERVER_SYNC_LIB = "local_server_sync_library"
        private const val KEY_LOCAL_SERVER_PROGRESS_SYNC = "local_server_progress_sync"
        private const val KEY_LOCAL_SERVER_OFFLINE = "local_server_offline"
        private const val KEY_LOCAL_SERVER_DISCOVER = "local_server_discover"
        private const val KEY_LOCAL_SERVER_PROXY = "local_server_proxy"
        private const val KEY_LOCAL_SERVER_PASS_SALT = "local_server_pass_salt"
        private const val KEY_LOCAL_SERVER_PASS_HASH = "local_server_pass_hash"
        private const val PBKDF2_PREFIX = "pbkdf2\$"
        private const val PBKDF2_ITERATIONS = 120_000
        private const val PBKDF2_KEY_BITS = 256
        private const val KEY_AUTO_CHECK_APP_UPDATES = "auto_check_app_updates"
        private const val KEY_INCLUDE_BETA_APP_UPDATES = "include_beta_app_updates"
        private const val KEY_LAST_APP_UPDATE_CHECK_MS = "last_app_update_check_ms"
        private const val KEY_SKIPPED_APP_VERSION_CODE = "skipped_app_version_code"
        private const val KEY_SKIPPED_APP_VERSION_NAME = "skipped_app_version_name"
        private const val KEY_LAST_SEEN_APP_VERSION_CODE = "last_seen_app_version_code"
    }
}
