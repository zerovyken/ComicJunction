package com.comicjunction.app.appupdate

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.comicjunction.app.BuildConfig
import com.comicjunction.app.ComicJunctionApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

object AppUpdateDownloader {

    private const val UPDATES_DIR_NAME = "app_updates"
    private const val MAX_REDIRECTS = 5
    private const val BUFFER_SIZE = 8 * 1024
    private const val PROGRESS_INTERVAL_MS = 100L
    private const val PROGRESS_BYTE_STEP = 64L * 1024L

    private val httpClient by lazy {
        ComicJunctionApp.sharedHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun updatesDir(context: Context): File =
        File(context.applicationContext.cacheDir, UPDATES_DIR_NAME)

    fun cleanOldApks(context: Context) {
        val dir = updatesDir(context)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".apk") || file.name.endsWith(".part"))) {
                runCatching { file.delete() }
            }
        }
    }

    suspend fun downloadAndVerify(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = updatesDir(context)
        var partFile: File? = null
        try {
            if (!AppUpdateRules.isValidUpdateUrl(info.apkUrl)) {
                return@withContext Result.failure(IOException("Blocked untrusted download URL."))
            }
            if (!AppUpdateRules.isValidSha256(info.sha256)) {
                return@withContext Result.failure(IOException("Missing valid SHA-256 checksum for this release."))
            }

            if (!dir.exists() && !dir.mkdirs()) {
                return@withContext Result.failure(IOException("Could not create update cache directory."))
            }
            cleanOldApks(context)

            val expectedMin = (if (info.sizeBytes > 0L) info.sizeBytes else 3L * 1024L * 1024L) +
                AppUpdateConstants.MIN_FREE_SPACE_BUFFER_BYTES
            if (dir.usableSpace in 1 until expectedMin) {
                return@withContext Result.failure(IOException("Not enough free storage space to download update."))
            }

            val safeVer = AppUpdateRules.sanitizeFileVersion(info.versionName)
            val targetApk = File(dir, "ComicJunction-v$safeVer.apk")
            partFile = File(dir, "ComicJunction-v$safeVer.apk.part")
            if (partFile.exists()) partFile.delete()

            streamWithSafeRedirects(
                initialUrl = info.apkUrl,
                destFile = partFile,
                expectedSize = info.sizeBytes,
                onProgress = onProgress
            )

            currentCoroutineContext().ensureActive()
            onVerifying()

            val actualHash = computeSha256Hex(partFile)
            val expectedHash = info.sha256.trim().lowercase(Locale.ROOT)
            if (actualHash != expectedHash) {
                partFile.delete()
                return@withContext Result.failure(
                    IOException("Security check failed: downloaded file checksum didn't match. Please try again.")
                )
            }

            if (targetApk.exists()) targetApk.delete()
            if (!partFile.renameTo(targetApk)) {
                partFile.copyTo(targetApk, overwrite = true)
                partFile.delete()
            }

            val archiveFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    targetApk.absolutePath,
                    PackageManager.PackageInfoFlags.of(archiveFlags.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(targetApk.absolutePath, archiveFlags)
            }
            if (packageInfo == null || packageInfo.packageName != BuildConfig.APPLICATION_ID) {
                targetApk.delete()
                return@withContext Result.failure(
                    IOException("Downloaded file is not a valid ComicJunction package.")
                )
            }
            val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            if (info.versionCode > 0 && archiveVersionCode != info.versionCode.toLong()) {
                targetApk.delete()
                return@withContext Result.failure(
                    IOException("Downloaded update version did not match the release manifest.")
                )
            }
            val installedInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    BuildConfig.APPLICATION_ID,
                    PackageManager.PackageInfoFlags.of(archiveFlags.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(BuildConfig.APPLICATION_ID, archiveFlags)
            }
            val installedSigners = extractSignerDigests(installedInfo)
            val archiveSigners = extractSignerDigests(packageInfo)
            if (installedSigners.isNotEmpty() &&
                (archiveSigners.isEmpty() || archiveSigners != installedSigners)
            ) {
                targetApk.delete()
                return@withContext Result.failure(
                    IOException("Security check failed: update signing certificate does not match the installed app.")
                )
            }

            Result.success(targetApk)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            partFile?.let { runCatching { it.delete() } }
            throw ce
        } catch (t: Throwable) {
            partFile?.let { runCatching { it.delete() } }
            Result.failure(t)
        }
    }

    private suspend fun streamWithSafeRedirects(
        initialUrl: String,
        destFile: File,
        expectedSize: Long,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ) {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) { hop ->
            currentCoroutineContext().ensureActive()
            if (!AppUpdateRules.isValidUpdateUrl(currentUrl)) {
                throw IOException("Blocked untrusted download redirect.")
            }

            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code in 300..399) {
                    val location = response.header("Location")
                        ?: throw IOException("Download redirect missing location.")
                    if (hop >= MAX_REDIRECTS) {
                        throw IOException("Too many redirects while downloading update.")
                    }
                    val resolved = response.request.url.resolve(location)?.toString()
                        ?: throw IOException("Invalid download redirect URL.")
                    currentUrl = resolved
                } else {
                    if (!response.isSuccessful) {
                        throw IOException("Download failed (HTTP ${response.code}).")
                    }
                    val body = response.body ?: throw IOException("Empty download response.")
                    val total = body.contentLength().takeIf { it > 0L } ?: expectedSize
                    var totalRead = 0L
                    var lastReportTime = 0L
                    var lastReportBytes = 0L
                    val buffer = ByteArray(BUFFER_SIZE)

                    body.byteStream().use { input ->
                        FileOutputStream(destFile).use { output ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                totalRead += read
                                val now = System.currentTimeMillis()
                                if (now - lastReportTime >= PROGRESS_INTERVAL_MS ||
                                    totalRead - lastReportBytes >= PROGRESS_BYTE_STEP
                                ) {
                                    lastReportTime = now
                                    lastReportBytes = totalRead
                                    onProgress(totalRead, total)
                                }
                            }
                            output.flush()
                        }
                    }
                    onProgress(totalRead, total.takeIf { it > 0L } ?: totalRead)
                    return
                }
            }
        }
        throw IOException("Download aborted after too many redirects.")
    }

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extractSignerDigests(info: android.content.pm.PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
