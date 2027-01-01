package com.comicjunction.app.server

import android.net.Uri
import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.catalog.CatalogCategory
import com.comicjunction.app.catalog.CatalogSource
import com.comicjunction.app.panel.HtmlPanelFetcher
import com.comicjunction.app.panel.PanelExtractor
import com.comicjunction.app.search.HiddenSeriesChapterExtractor
import com.comicjunction.app.search.WebSearchClient
import com.comicjunction.app.search.LiteSearchOutcome
import com.comicjunction.app.search.SearchResultKind
import com.comicjunction.app.search.SeriesChaptersOutcome
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.Locale

internal class LocalServerRoutes(
    private val app: ComicJunctionApp,
    private val auth: LocalServerAuth,
    private val httpClient: () -> OkHttpClient
) {
    private val imageProxySemaphore = Semaphore(6)
    private val webViewMutex = Mutex()

    fun serveIndexHtml(out: OutputStream) {
        val bytes = runCatching {
            app.assets.open("web/index.html").use { it.readBytes() }
        }.getOrElse {
            "<h1>ComicJunction Local Server</h1><p>Web UI asset missing.</p>".toByteArray(Charsets.UTF_8)
        }
        HttpWireCodec.sendBinary(out, 200, "OK", "text/html; charset=utf-8", bytes)
    }

    suspend fun handleGetLibrary(out: OutputStream, allowOffline: Boolean) {
        val items = app.repository.getAllOnce()
        val offlineCounts = if (allowOffline) app.offlineStore.publicChapterCounts.value else emptyMap()
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("currentChapter", item.currentChapter)
                    put("status", item.status)
                    put("targetUrl", item.targetUrl)
                    put("hasCover", !item.coverImagePath.isNullOrBlank())
                    put("coverUrl", if (!item.coverImagePath.isNullOrBlank()) "/api/cover?id=${item.id}" else JSONObject.NULL)
                    put("offlineCount", offlineCounts[item.id] ?: 0)
                    put("lastUpdated", item.lastUpdated)
                }
            )
        }
        HttpWireCodec.sendJson(out, 200, "OK", JSONObject().put("items", arr))
    }

    suspend fun handleGetCover(req: HttpRequest, out: OutputStream) {
        val id = req.query["id"]?.toLongOrNull() ?: run {
            HttpWireCodec.sendJsonError(out, 400, "Missing id")
            return
        }
        val item = app.repository.getById(id) ?: run {
            HttpWireCodec.sendJsonError(out, 404, "Not found")
            return
        }
        val bytes = app.repository.readCoverBytes(item.coverImagePath) ?: run {
            HttpWireCodec.sendJsonError(out, 404, "No cover")
            return
        }
        HttpWireCodec.sendBinary(out, 200, "OK", HttpWireCodec.sniffImageMime(bytes), bytes)
    }

    suspend fun handleUpdateProgress(req: HttpRequest, out: OutputStream) {
        val obj = runCatching { JSONObject(String(req.body, Charsets.UTF_8)) }.getOrNull() ?: run {
            HttpWireCodec.sendJsonError(out, 400, "Invalid JSON")
            return
        }
        val id = obj.optLong("id", -1L)
        val chapter = obj.optInt("chapter", -1)
        if (id <= 0L || chapter < 0) {
            HttpWireCodec.sendJsonError(out, 400, "Invalid id or chapter")
            return
        }
        val existing = app.repository.getById(id) ?: run {
            HttpWireCodec.sendJsonError(out, 404, "Series not found")
            return
        }
        val newUrl = obj.optString("targetUrl").trim().takeIf { UrlUtils.isHttpOrHttps(it) }
            ?: existing.targetUrl
        val updated = existing.copy(
            currentChapter = chapter,
            targetUrl = newUrl,
            lastUpdated = System.currentTimeMillis()
        )
        app.repository.update(updated)
        HttpWireCodec.sendJson(
            out,
            200,
            "OK",
            JSONObject()
                .put("ok", true)
                .put("id", id)
                .put("currentChapter", chapter)
        )
    }

    suspend fun handleListOffline(req: HttpRequest, out: OutputStream) {
        val id = req.query["id"]?.toLongOrNull() ?: run {
            HttpWireCodec.sendJsonError(out, 400, "Missing id")
            return
        }
        val chapters = app.offlineStore.listChapters(manhwaId = id, isPrivate = false)
        val arr = JSONArray()
        for (ch in chapters) {
            arr.put(
                JSONObject().apply {
                    put("chapter", ch.chapter)
                    put("pageCount", ch.pageCount)
                    put("totalBytes", ch.totalBytes)
                }
            )
        }
        HttpWireCodec.sendJson(out, 200, "OK", JSONObject().put("chapters", arr))
    }

    fun handleListOfflinePages(req: HttpRequest, out: OutputStream) {
        val id = req.query["id"]?.toLongOrNull()
        val ch = req.query["ch"]?.toIntOrNull()
        if (id == null || ch == null) {
            HttpWireCodec.sendJsonError(out, 400, "Missing id or ch")
            return
        }
        val files = app.offlineStore.getPublicPageFiles(id, ch)
        val arr = JSONArray()
        files.indices.forEach { idx ->
            arr.put("/api/offline/page?id=$id&ch=$ch&i=$idx")
        }
        HttpWireCodec.sendJson(out, 200, "OK", JSONObject().put("pages", arr))
    }

    fun handleGetOfflinePage(req: HttpRequest, out: OutputStream) {
        val id = req.query["id"]?.toLongOrNull()
        val ch = req.query["ch"]?.toIntOrNull()
        val idx = req.query["i"]?.toIntOrNull()
        if (id == null || ch == null || idx == null || idx < 0) {
            HttpWireCodec.sendJsonError(out, 400, "Invalid params")
            return
        }
        val files = app.offlineStore.getPublicPageFiles(id, ch)
        val file = files.getOrNull(idx) ?: run {
            HttpWireCodec.sendJsonError(out, 404, "Page not found")
            return
        }
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: run {
            HttpWireCodec.sendJsonError(out, 500, "Could not read page")
            return
        }
        HttpWireCodec.sendBinary(out, 200, "OK", HttpWireCodec.sniffImageMime(bytes), bytes)
    }

    suspend fun handleDiscover(req: HttpRequest, out: OutputStream) {
        val source = when (req.query["source"]?.lowercase(Locale.ROOT)) {
            "anilist" -> CatalogSource.ANILIST
            "mangaupdates", "mu" -> CatalogSource.MANGAUPDATES
            else -> CatalogSource.MANGADEX
        }
        val category = when (req.query["category"]?.lowercase(Locale.ROOT)) {
            "top_rated", "top" -> CatalogCategory.TOP_RATED
            "latest", "new" -> CatalogCategory.LATEST
            else -> CatalogCategory.POPULAR
        }
        val query = req.query["q"].orEmpty().trim()
        val offset = req.query["offset"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0

        // Strictly ratingFilter = null -> safe public catalog only
        val result = app.catalogRepository.fetchCatalog(
            source = source,
            category = category,
            query = query,
            offset = offset,
            limit = 20,
            ratingFilter = null
        )

        result.onSuccess { page ->
            val arr = JSONArray()
            for (item in page.items) {
                val proxyCover = item.coverUrl?.takeIf { UrlUtils.isHttpOrHttps(it) }?.let {
                    "/api/image?url=${Uri.encode(it)}&ref=${Uri.encode(source.baseReferer)}"
                }
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("description", item.description.take(280))
                        put("coverUrl", proxyCover ?: JSONObject.NULL)
                        put("status", item.status)
                        put("year", item.year ?: JSONObject.NULL)
                        put("lastChapter", item.lastChapter ?: JSONObject.NULL)
                        put("source", source.shortLabel)
                        put("url", item.mangadexUrl)
                    }
                )
            }
            HttpWireCodec.sendJson(
                out,
                200,
                "OK",
                JSONObject()
                    .put("items", arr)
                    .put("total", page.total)
                    .put("offset", page.offset)
            )
        }.onFailure { err ->
            HttpWireCodec.sendJsonError(out, 502, err.message ?: "Discover fetch failed")
        }
    }

    suspend fun handleSearch(req: HttpRequest, out: OutputStream) {
        val rawTitle = req.query["q"].orEmpty().trim()
        val ch = req.query["ch"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (rawTitle.isEmpty()) {
            HttpWireCodec.sendJsonError(out, 400, "Missing query")
            return
        }
        val query = WebSearchClient.buildQuery(rawTitle, ch)
        when (val outcome = WebSearchClient.search(query, isPrivate = false)) {
            is LiteSearchOutcome.Success -> {
                val arr = JSONArray()
                for (r in outcome.results) {
                    arr.put(
                        JSONObject().apply {
                            put("title", r.title)
                            put("url", r.url)
                            put("domain", r.domain)
                            put("snippet", r.snippet)
                            put("kind", if (r.kind == SearchResultKind.CHAPTER) "chapter" else "series")
                            put("detectedChapter", r.detectedChapter ?: JSONObject.NULL)
                        }
                    )
                }
                HttpWireCodec.sendJson(
                    out,
                    200,
                    "OK",
                    JSONObject()
                        .put("query", outcome.query)
                        .put("fromCache", outcome.fromCache)
                        .put("results", arr)
                )
            }

            is LiteSearchOutcome.FallbackToGoogle -> {
                HttpWireCodec.sendJson(
                    out,
                    503,
                    "Service Unavailable",
                    JSONObject()
                        .put("error", "Source search unavailable (${outcome.reason})")
                        .put("fallbackUrl", outcome.googleUrl)
                )
            }
        }
    }

    suspend fun handleChapters(req: HttpRequest, out: OutputStream) {
        val rawUrl = req.query["url"].orEmpty().trim()
        val normalized = UrlUtils.normalizeUrl(rawUrl)
        if (!UrlUtils.isHttpOrHttps(normalized) || auth.isBlockedTargetHost(normalized)) {
            HttpWireCodec.sendJsonError(out, 400, "Invalid URL")
            return
        }

        val tier1 = WebSearchClient.fetchSeriesChapters(normalized, isPrivate = false)
        val outcome = when (tier1) {
            is SeriesChaptersOutcome.Success -> tier1
            is SeriesChaptersOutcome.FallbackToWebView -> {
                webViewMutex.withLock {
                    HiddenSeriesChapterExtractor.extract(
                        context = app,
                        seriesUrl = tier1.url,
                        adBlocker = app.adBlocker,
                        isPrivate = false
                    )
                }
            }
        }

        when (outcome) {
            is SeriesChaptersOutcome.Success -> {
                val arr = JSONArray()
                for (c in outcome.chapters) {
                    arr.put(
                        JSONObject().apply {
                            put("label", c.label)
                            put("url", c.url)
                            put("chapterNumber", c.chapterNumber ?: JSONObject.NULL)
                        }
                    )
                }
                HttpWireCodec.sendJson(
                    out,
                    200,
                    "OK",
                    JSONObject()
                        .put("seriesUrl", outcome.seriesUrl)
                        .put("chapters", arr)
                )
            }

            is SeriesChaptersOutcome.FallbackToWebView -> {
                HttpWireCodec.sendJsonError(out, 502, "Could not extract chapters (${outcome.reason})")
            }
        }
    }

    suspend fun handlePanels(req: HttpRequest, out: OutputStream) {
        val rawUrl = req.query["url"].orEmpty().trim()
        val chFallback = req.query["ch"]?.toIntOrNull()?.coerceAtLeast(0) ?: 1
        val normalized = UrlUtils.normalizeUrl(rawUrl)
        if (!UrlUtils.isHttpOrHttps(normalized) || auth.isBlockedTargetHost(normalized)) {
            HttpWireCodec.sendJsonError(out, 400, "Invalid URL")
            return
        }

        val allowedRoot = UrlUtils.extractRootDomain(normalized)
        val fast = HtmlPanelFetcher.tryFetch(
            url = normalized,
            chapterFallback = chFallback,
            adBlocker = app.adBlocker,
            userAgent = null,
            desktopMode = false,
            allowedRoot = allowedRoot
        )

        val data = fast ?: webViewMutex.withLock {
            PanelExtractor.extractFromUrl(
                context = app,
                url = normalized,
                chapterFallback = chFallback,
                adBlocker = app.adBlocker,
                userAgent = null,
                desktopMode = false,
                learnedNextPacked = null,
                learnedPrevPacked = null,
                allowedRoot = allowedRoot
            )
        }

        if (data == null || data.imageUrls.isEmpty()) {
            HttpWireCodec.sendJsonError(
                out,
                502,
                if (data?.isCloudflare == true) "Site blocked with challenge" else "No panels found on page"
            )
            return
        }

        val panelsArr = JSONArray()
        for (imgUrl in data.imageUrls) {
            val proxy = "/api/image?url=${Uri.encode(imgUrl)}&ref=${Uri.encode(data.sourceUrl)}"
            panelsArr.put(proxy)
        }
        HttpWireCodec.sendJson(
            out,
            200,
            "OK",
            JSONObject()
                .put("sourceUrl", data.sourceUrl)
                .put("chapterNumber", data.chapterNumber)
                .put("nextUrl", data.nextUrl ?: JSONObject.NULL)
                .put("prevUrl", data.prevUrl ?: JSONObject.NULL)
                .put("panels", panelsArr)
        )
    }

    suspend fun handleImageProxy(req: HttpRequest, out: OutputStream) {
        val rawUrl = req.query["url"].orEmpty().trim()
        val referer = req.query["ref"]?.trim()?.takeIf { UrlUtils.isHttpOrHttps(it) }
        val normalized = UrlUtils.normalizeUrl(rawUrl)
        if (!UrlUtils.isHttpOrHttps(normalized) || auth.isBlockedTargetHost(normalized)) {
            HttpWireCodec.sendJsonError(out, 400, "Invalid image URL")
            return
        }

        val result: Pair<String, ByteArray>? = imageProxySemaphore.withPermit {
            val origin = referer?.let { ref ->
                runCatching {
                    val u = Uri.parse(ref)
                    if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) "${u.scheme}://${u.host}" else null
                }.getOrNull()
            }
            var currentUrl: HttpUrl? = normalized.toHttpUrlOrNull()
            var fetched: Pair<String, ByteArray>? = null
            var redirects = 0
            val client = httpClient()

            while (currentUrl != null && redirects <= LocalServerAuth.MAX_REDIRECTS) {
                if (auth.isBlockedTargetHost(currentUrl.host)) {
                    break
                }
                val request = Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", MOBILE_CHROME_UA)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .apply {
                        if (!referer.isNullOrBlank()) header("Referer", referer)
                        if (!origin.isNullOrBlank()) header("Origin", origin)
                    }
                    .get()
                    .build()

                val nextHop: HttpUrl? = runCatching {
                    client.newCall(request).execute().use { resp ->
                        if (resp.code in REDIRECT_CODES) {
                            val location = resp.header("Location") ?: return@use null
                            return@use LocalServerAuth.resolveSafeRedirectUrl(currentUrl, location) { host ->
                                LocalServerState.isPrivateOrLocalIp(host)
                            }
                        }
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body ?: return@use null
                        val source = body.source()
                        source.request(MAX_IMAGE_BYTES.toLong())
                        val bytes = source.buffer.readByteArray(minOf(source.buffer.size, MAX_IMAGE_BYTES.toLong()))
                        if (bytes.isEmpty()) return@use null
                        val mime = resp.header("Content-Type")
                            ?.substringBefore(';')
                            ?.takeIf { it.startsWith("image/") }
                            ?: HttpWireCodec.sniffImageMime(bytes)
                        fetched = mime to bytes
                        null
                    }
                }.getOrNull()

                if (fetched != null || nextHop == null) break
                currentUrl = nextHop
                redirects++
            }
            fetched
        }

        if (result == null) {
            HttpWireCodec.sendJsonError(out, 502, "Image fetch failed")
            return
        }
        HttpWireCodec.sendBinary(
            out,
            200,
            "OK",
            result.first,
            result.second,
            extraHeaders = listOf("Cache-Control: private, max-age=300")
        )
    }

    companion object {
        private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private const val MOBILE_CHROME_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
