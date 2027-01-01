package com.comicjunction.app.appupdate

import com.comicjunction.app.ComicJunctionApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class AppUpdateClient {

    private val httpClient by lazy {
        ComicJunctionApp.sharedHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    suspend fun fetchLatestManifest(
        manifestUrl: String = AppUpdateConstants.MANIFEST_URL
    ): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val body = fetchWithSafeRedirects(manifestUrl)
            parseManifestJson(body)
        }
    }

    private fun fetchWithSafeRedirects(initialUrl: String): String {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) { hop ->
            if (!AppUpdateRules.isValidUpdateUrl(currentUrl)) {
                throw IOException("Blocked untrusted update URL host.")
            }
            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code in 300..399) {
                    val location = response.header("Location")
                        ?: throw IOException("Update server returned redirect without location.")
                    if (hop >= MAX_REDIRECTS) {
                        throw IOException("Too many redirects while checking for updates.")
                    }
                    val resolved = response.request.url.resolve(location)?.toString()
                        ?: throw IOException("Invalid redirect URL.")
                    currentUrl = resolved
                } else {
                    if (!response.isSuccessful) {
                        throw IOException(
                            when (response.code) {
                                404 -> "Update manifest not published yet (HTTP 404)."
                                403 -> "Update server unavailable (HTTP 403)."
                                else -> "Update check failed (HTTP ${response.code})."
                            }
                        )
                    }
                    val text = response.body?.string().orEmpty()
                    if (text.length > MAX_MANIFEST_BYTES) {
                        throw IOException("Update manifest exceeded allowed size.")
                    }
                    return text
                }
            }
        }
        throw IOException("Update check aborted after too many redirects.")
    }

    private fun parseManifestJson(rawJson: String): AppUpdateInfo {
        val json = JSONObject(rawJson)
        val versionName = json.optString("versionName", "").trim()
        val versionCode = json.optInt("versionCode", 0)
        val apkUrl = json.optString("apkUrl", "").trim()
        val sha256 = json.optString("sha256", "").trim().lowercase()
        val sizeBytes = json.optLong("sizeBytes", 0L).coerceAtLeast(0L)
        val releaseUrl = json.optString("releaseUrl", AppUpdateConstants.DEFAULT_RELEASES_URL)
            .trim()
            .ifBlank { AppUpdateConstants.DEFAULT_RELEASES_URL }
        val publishedAt = json.optString("publishedAt", "").trim()
        val isPrerelease = json.optBoolean("isPrerelease", false)
        val isMandatory = json.optBoolean("isMandatory", false)
        val minSupportedVersionCode = json.optInt("minSupportedVersionCode", 0).coerceAtLeast(0)

        if (versionName.isBlank()) {
            throw IOException("Invalid update manifest: missing versionName.")
        }
        if (!AppUpdateRules.isValidUpdateUrl(apkUrl)) {
            throw IOException("Invalid update manifest: untrusted or missing apkUrl.")
        }
        if (!AppUpdateRules.isValidSha256(sha256)) {
            throw IOException("Invalid update manifest: missing or malformed SHA-256 checksum.")
        }
        val safeReleaseUrl = if (AppUpdateRules.isValidUpdateUrl(releaseUrl)) {
            releaseUrl
        } else {
            AppUpdateConstants.DEFAULT_RELEASES_URL
        }

        val notes = mutableListOf<String>()
        val changelogArray: JSONArray? = json.optJSONArray("changelog")
        if (changelogArray != null) {
            for (i in 0 until changelogArray.length()) {
                val entry = changelogArray.optString(i, "").trim()
                if (entry.isNotEmpty()) notes.add(entry)
            }
        } else {
            val single = json.optString("changelog", "").trim()
            if (single.isNotEmpty()) {
                single.lines().map { it.trim().removePrefix("- ").removePrefix("* ") }
                    .filter { it.isNotEmpty() }
                    .forEach { notes.add(it) }
            }
        }

        return AppUpdateInfo(
            versionName = versionName,
            versionCode = versionCode,
            apkUrl = apkUrl,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            changelog = notes,
            releaseUrl = safeReleaseUrl,
            publishedAt = publishedAt,
            isPrerelease = isPrerelease,
            isMandatory = isMandatory,
            minSupportedVersionCode = minSupportedVersionCode
        )
    }

    companion object {
        private const val MAX_REDIRECTS = 5
        private const val MAX_MANIFEST_BYTES = 128 * 1024
    }
}
