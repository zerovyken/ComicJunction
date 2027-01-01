package com.comicjunction.app.appupdate

import androidx.compose.runtime.Immutable
import java.io.File
import java.net.URI
import java.util.Locale

@Immutable
data class AppUpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long = 0L,
    val changelog: List<String> = emptyList(),
    val releaseUrl: String = AppUpdateConstants.DEFAULT_RELEASES_URL,
    val publishedAt: String = "",
    val isPrerelease: Boolean = false,
    val isMandatory: Boolean = false,
    val minSupportedVersionCode: Int = 0
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val currentVersionName: String, val isManual: Boolean) : AppUpdateState
    data class Available(
        val info: AppUpdateInfo,
        val isMandatory: Boolean,
        val fromManualCheck: Boolean = false
    ) : AppUpdateState
    data class WhatsNewPostUpdate(
        val versionName: String,
        val versionCode: Int,
        val notes: List<String>
    ) : AppUpdateState
    data class Downloading(
        val info: AppUpdateInfo,
        val bytesRead: Long,
        val totalBytes: Long
    ) : AppUpdateState
    data class Verifying(val info: AppUpdateInfo) : AppUpdateState
    data class NeedsInstallPermission(val apkFile: File, val info: AppUpdateInfo) : AppUpdateState
    data class ReadyToInstall(val apkFile: File, val info: AppUpdateInfo) : AppUpdateState
    data class Error(
        val message: String,
        val info: AppUpdateInfo? = null,
        val canRetryDownload: Boolean = false,
        val isManual: Boolean = true
    ) : AppUpdateState
}

enum class UpdateDecision {
    SHOW_UPDATE,
    UP_TO_DATE,
    SKIPPED_BY_USER,
    SKIPPED_PRERELEASE
}

data class UpdateEvaluation(
    val decision: UpdateDecision,
    val isMandatory: Boolean
)

object AppUpdateConstants {
    const val GITHUB_OWNER = "zerovyken"
    const val GITHUB_REPO = "ComicJunction"
    const val MANIFEST_URL = "https://raw.githubusercontent.com/$GITHUB_OWNER/$GITHUB_REPO/main/version.json"
    const val DEFAULT_RELEASES_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val CHECK_COOLDOWN_MS = 24L * 60L * 60L * 1000L
    const val MIN_FREE_SPACE_BUFFER_BYTES = 10L * 1024L * 1024L

    val ALLOWED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com"
    )

    val CURRENT_RELEASE_NOTES: List<String> = listOf(
        "Ad-free reading in native Panel Mode and WebView with AdBlock, Night Mode, AMOLED Black, Auto-Scroll, and Volume Key Navigation.",
        "Offline downloads with a background chapter queue, Download Manager, quality presets, and saved chapter library.",
        "Comic Lists (CLists) to group series with your own tags.",
        "Wi-Fi web reader for your library and saved chapters on a PC or tablet.",
        "Encrypted Private Hub with RAM-only downloads that clear on lock, plus built-in updates with SHA-256 verification."
    )
}

object AppUpdateRules {

    fun isValidUpdateUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            scheme == "https" && host in AppUpdateConstants.ALLOWED_HOSTS
        } catch (_: Exception) {
            false
        }
    }

    fun isValidSha256(rawHash: String): Boolean {
        val clean = rawHash.trim().lowercase(Locale.ROOT)
        if (clean.length != 64) return false
        return clean.all { it in '0'..'9' || it in 'a'..'f' }
    }

    fun isPrereleaseVersion(versionName: String, explicitFlag: Boolean): Boolean {
        if (explicitFlag) return true
        val lower = versionName.trim().lowercase(Locale.ROOT)
        return lower.contains("-alpha") ||
            lower.contains("-beta") ||
            lower.contains("-rc") ||
            lower.contains("-dev") ||
            lower.contains("-preview")
    }

    fun isCooldownElapsed(
        lastCheckMs: Long,
        nowMs: Long,
        cooldownMs: Long = AppUpdateConstants.CHECK_COOLDOWN_MS
    ): Boolean {
        if (lastCheckMs <= 0L) return true
        if (nowMs < lastCheckMs) return true
        return (nowMs - lastCheckMs) >= cooldownMs
    }

    /**
     * Compares version strings like "2.7.3-beta", "v3.0.0", "3.0.10".
     * Returns > 0 if [remote] > [current], < 0 if [remote] < [current], 0 if equal.
     */
    fun compareSemVer(remote: String, current: String): Int {
        val r = parseSemVer(remote)
        val c = parseSemVer(current)
        val maxLen = maxOf(r.numbers.size, c.numbers.size)
        for (i in 0 until maxLen) {
            val rv = r.numbers.getOrElse(i) { 0 }
            val cv = c.numbers.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        // Stable (no prerelease label) is strictly newer than a prerelease of the same numeric version.
        if (r.prerelease.isEmpty() && c.prerelease.isNotEmpty()) return 1
        if (r.prerelease.isNotEmpty() && c.prerelease.isEmpty()) return -1
        return r.prerelease.compareTo(c.prerelease)
    }

    fun isNewerVersion(remote: AppUpdateInfo, currentVersionCode: Int, currentVersionName: String): Boolean {
        if (remote.versionCode > 0 && currentVersionCode > 0) {
            return remote.versionCode > currentVersionCode
        }
        return compareSemVer(remote.versionName, currentVersionName) > 0
    }

    fun evaluate(
        remote: AppUpdateInfo,
        currentVersionCode: Int,
        currentVersionName: String,
        includeBeta: Boolean,
        skippedVersionCode: Int,
        skippedVersionName: String,
        manual: Boolean
    ): UpdateEvaluation {
        if (!isNewerVersion(remote, currentVersionCode, currentVersionName)) {
            return UpdateEvaluation(UpdateDecision.UP_TO_DATE, isMandatory = false)
        }

        val mandatory = remote.isMandatory ||
            (remote.minSupportedVersionCode > 0 && currentVersionCode < remote.minSupportedVersionCode)

        if (!mandatory && !includeBeta && isPrereleaseVersion(remote.versionName, remote.isPrerelease)) {
            return UpdateEvaluation(UpdateDecision.SKIPPED_PRERELEASE, isMandatory = false)
        }

        val matchesSkipped = (remote.versionCode > 0 && skippedVersionCode == remote.versionCode) ||
            (skippedVersionName.isNotBlank() && skippedVersionName.equals(remote.versionName, ignoreCase = true))

        if (!mandatory && !manual && matchesSkipped) {
            return UpdateEvaluation(UpdateDecision.SKIPPED_BY_USER, isMandatory = false)
        }

        return UpdateEvaluation(UpdateDecision.SHOW_UPDATE, isMandatory = mandatory)
    }

    fun sanitizeFileVersion(versionName: String): String {
        val cleaned = versionName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
        return cleaned.ifBlank { "update" }
    }

    private data class ParsedSemVer(val numbers: List<Int>, val prerelease: String)

    private fun parseSemVer(raw: String): ParsedSemVer {
        val normalized = raw.trim().removePrefix("v").removePrefix("V")
        val parts = normalized.split("-", limit = 2)
        val nums = parts[0].split(".").map { segment ->
            segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
        val pre = parts.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
        return ParsedSemVer(nums, pre)
    }
}
