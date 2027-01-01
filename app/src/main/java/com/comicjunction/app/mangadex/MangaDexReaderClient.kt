package com.comicjunction.app.mangadex

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Official public MangaDex REST & MangaDex@Home API client (no login required).
 *
 * Strictly obeys documented API rules:
 * - Honest non-spoofed `User-Agent`
 * - Polite global & `/at-home/server` request pacing (well under 5 req/s and 40/min)
 * - Reports delivery metrics for third-party `@Home` nodes (never `mangadex.org`)
 * - English-only hosted chapters (`includeExternalUrl=0`) with clear detection for missing EN
 */
object MangaDexReaderClient {

    const val USER_AGENT = "ComicJunction/${com.comicjunction.app.BuildConfig.VERSION_NAME} (Android)"
    private const val API_BASE = "https://api.mangadex.org"
    private const val REPORT_URL = "https://api.mangadex.network/report"
    private const val FEED_PAGE_LIMIT = 500
    private const val MAX_FEED_CHAPTERS = 2000

    private const val GLOBAL_MIN_GAP_MS = 260L
    private const val AT_HOME_MIN_GAP_MS = 1_650L

    private val apiMutex = Mutex()
    private val atHomeMutex = Mutex()
    @Volatile
    private var lastApiCallMs = 0L
    @Volatile
    private var lastAtHomeCallMs = 0L

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        com.comicjunction.app.ComicJunctionApp.sharedHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    // Short in-memory feed cache (cleared on app exit; never caches private titles on disk)
    private val feedCache = LinkedHashMap<String, Pair<Long, List<MangaDexChapterInfo>>>()
    private const val FEED_CACHE_TTL_MS = 10 * 60 * 1000L

    suspend fun resolveMangaId(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            when (val parsed = MangaDexUrlParser.parse(url)) {
                is ParsedMangaDexUrl.Title -> parsed.mangaId
                is ParsedMangaDexUrl.Chapter -> fetchChapterMangaId(parsed.chapterId)
                null -> throw IOException("Not a MangaDex title or chapter link")
            }
        }
    }

    suspend fun fetchChapterMangaId(chapterId: String): String = withContext(Dispatchers.IO) {
        throttleGlobal()
        val req = Request.Builder()
            .url("$API_BASE/chapter/$chapterId")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        val body = executeJson(req)
        val data = JSONObject(body).optJSONObject("data")
            ?: throw IOException("Chapter not found on MangaDex")
        val rels = data.optJSONArray("relationships")
            ?: throw IOException("Series reference missing for this chapter")
        for (i in 0 until rels.length()) {
            val rel = rels.optJSONObject(i) ?: continue
            if (rel.optString("type") == "manga") {
                val id = rel.optString("id")
                if (id.isNotBlank()) return@withContext id
            }
        }
        throw IOException("Series reference missing for this chapter")
    }

    suspend fun fetchEnglishFeed(
        mangaId: String,
        useCache: Boolean = true
    ): MangaDexFeedResult = withContext(Dispatchers.IO) {
        if (useCache) {
            synchronized(feedCache) {
                val hit = feedCache[mangaId]
                if (hit != null && (System.currentTimeMillis() - hit.first) < FEED_CACHE_TTL_MS) {
                    return@withContext MangaDexFeedResult.Success(mangaId, hit.second)
                }
            }
        }

        try {
            val rawChapters = mutableListOf<MangaDexChapterInfo>()
            var offset = 0
            var total = Int.MAX_VALUE

            while (offset < total && offset < MAX_FEED_CHAPTERS) {
                throttleGlobal()
                val url = "$API_BASE/manga/$mangaId/feed".toHttpUrl().newBuilder()
                    .addQueryParameter("translatedLanguage[]", "en")
                    .addQueryParameter("contentRating[]", "safe")
                    .addQueryParameter("contentRating[]", "suggestive")
                    .addQueryParameter("contentRating[]", "erotica")
                    .addQueryParameter("contentRating[]", "pornographic")
                    .addQueryParameter("includeExternalUrl", "0")
                    .addQueryParameter("includeFuturePublishAt", "0")
                    .addQueryParameter("limit", FEED_PAGE_LIMIT.toString())
                    .addQueryParameter("offset", offset.toString())
                    .addQueryParameter("order[chapter]", "asc")
                    .build()

                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()

                val body = executeJson(req)
                val root = JSONObject(body)
                total = root.optInt("total", 0)
                val data = root.optJSONArray("data") ?: break
                if (data.length() == 0) break

                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val attrs = item.optJSONObject("attributes") ?: continue
                    if (id.isBlank()) continue
                    val ext = attrs.optString("externalUrl")
                    if (ext.isNotBlank() && ext != "null") continue
                    val pages = attrs.optInt("pages", 0)
                    if (pages <= 0) continue

                    val chRaw = attrs.optString("chapter").takeIf { it != "null" }.orEmpty()
                    val chNum = MangaDexUrlParser.parseChapterNumber(chRaw) ?: (rawChapters.size + 1)
                    val title = attrs.optString("title").takeIf { it != "null" }.orEmpty()
                    rawChapters.add(
                        MangaDexChapterInfo(
                            id = id,
                            chapterRaw = chRaw.ifBlank { chNum.toString() },
                            chapterNumber = chNum,
                            title = title,
                            pages = pages,
                            mangaId = mangaId
                        )
                    )
                }

                offset += data.length()
            }

            // Deduplicate identical chapter labels, keeping the hosted version with the most pages
            val deduped = LinkedHashMap<String, MangaDexChapterInfo>()
            rawChapters.forEach { info ->
                val key = info.chapterRaw.ifBlank { info.chapterNumber.toString() }
                val existing = deduped[key]
                if (existing == null || info.pages > existing.pages) {
                    deduped[key] = info
                }
            }
            val finalChapters = deduped.values.sortedWith(
                compareBy<MangaDexChapterInfo> {
                    it.chapterRaw.toDoubleOrNull() ?: it.chapterNumber.toDouble()
                }.thenBy { it.id }
            )

            if (finalChapters.isEmpty()) {
                val hasExternalEn = checkHasChapters(mangaId, englishOnly = true)
                val hasOtherLang = if (hasExternalEn) false else checkHasChapters(mangaId, englishOnly = false)
                return@withContext MangaDexFeedResult.NoEnglishChapters(
                    mangaId = mangaId,
                    hasExternalEnglish = hasExternalEn,
                    hasOtherLanguages = hasOtherLang
                )
            }

            if (useCache) {
                synchronized(feedCache) {
                    feedCache[mangaId] = System.currentTimeMillis() to finalChapters
                    while (feedCache.size > 16) {
                        val oldestKey = feedCache.keys.firstOrNull() ?: break
                        feedCache.remove(oldestKey)
                    }
                }
            }
            MangaDexFeedResult.Success(mangaId, finalChapters)
        } catch (e: RateLimitException) {
            MangaDexFeedResult.Failure(
                message = "MangaDex is busy (rate limit). Wait a moment and retry.",
                isRateLimited = true
            )
        } catch (e: Exception) {
            MangaDexFeedResult.Failure(e.message ?: "Could not load MangaDex chapter list")
        }
    }

    suspend fun fetchAtHomePages(
        chapterId: String,
        useDataSaver: Boolean
    ): Result<MangaDexAtHomePayload> = withContext(Dispatchers.IO) {
        runCatching {
            throttleAtHome()
            val atHomeUrl = "$API_BASE/at-home/server/$chapterId".toHttpUrl().newBuilder()
                .addQueryParameter("forcePort443", "true")
                .build()
            val req = Request.Builder()
                .url(atHomeUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            val body = executeJson(req)
            val root = JSONObject(body)
            val baseUrl = root.optString("baseUrl").trimEnd('/')
            val chObj = root.optJSONObject("chapter")
                ?: throw IOException("Missing chapter payload from MangaDex")
            val hash = chObj.optString("hash")
            if (baseUrl.isBlank() || hash.isBlank()) {
                throw IOException("Incomplete image server response")
            }

            val saverArr = chObj.optJSONArray("dataSaver")
            val dataArr = chObj.optJSONArray("data")
            val chosenSaver = useDataSaver && saverArr != null && saverArr.length() > 0
            val filesArr = (if (chosenSaver) saverArr else (dataArr ?: saverArr))
                ?: throw IOException("No images returned for this chapter")
            val qualitySegment = if (chosenSaver) "data-saver" else "data"

            val urls = ArrayList<String>(filesArr.length())
            for (i in 0 until filesArr.length()) {
                val fileName = filesArr.optString(i).trim()
                if (fileName.isNotBlank()) {
                    urls.add("$baseUrl/$qualitySegment/$hash/$fileName")
                }
            }
            if (urls.isEmpty()) {
                throw IOException("Chapter contains no pages")
            }
            MangaDexAtHomePayload(
                chapterId = chapterId,
                baseUrl = baseUrl,
                hash = hash,
                imageUrls = urls,
                isDataSaver = chosenSaver
            )
        }
    }

    /**
     * Best-effort delivery metric report for non-`mangadex.org` `@Home` nodes,
     * as requested by MangaDex's official API documentation.
     */
    suspend fun reportAtHomeDelivery(
        imageUrl: String,
        success: Boolean,
        bytes: Int,
        durationMs: Long,
        cached: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (imageUrl.contains("mangadex.org", ignoreCase = true)) return@withContext
        runCatching {
            val payload = JSONObject().apply {
                put("url", imageUrl)
                put("success", success)
                put("cached", cached)
                put("bytes", bytes.coerceAtLeast(0))
                put("duration", durationMs.coerceAtLeast(0L))
            }.toString()
            val req = Request.Builder()
                .url(REPORT_URL)
                .header("User-Agent", USER_AGENT)
                .post(payload.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { /* fire and forget */ }
        }
    }

    fun clearMemoryCache() {
        synchronized(feedCache) { feedCache.clear() }
    }

    fun findChapterIndex(
        chapters: List<MangaDexChapterInfo>,
        url: String,
        chapterNumberHint: Int
    ): Int {
        if (chapters.isEmpty()) return -1
        val parsed = MangaDexUrlParser.parse(url)
        if (parsed is ParsedMangaDexUrl.Chapter) {
            val byId = chapters.indexOfFirst { it.id == parsed.chapterId }
            if (byId >= 0) return byId
        }
        if (chapterNumberHint > 0) {
            val exact = chapters.indexOfFirst { it.chapterNumber == chapterNumberHint }
            if (exact >= 0) return exact
            val nearestAfter = chapters.indexOfFirst { it.chapterNumber > chapterNumberHint }
            if (nearestAfter >= 0) return nearestAfter
        }
        return 0
    }

    private suspend fun checkHasChapters(mangaId: String, englishOnly: Boolean): Boolean {
        return runCatching {
            throttleGlobal()
            val builder = "$API_BASE/manga/$mangaId/feed".toHttpUrl().newBuilder()
                .addQueryParameter("contentRating[]", "safe")
                .addQueryParameter("contentRating[]", "suggestive")
                .addQueryParameter("contentRating[]", "erotica")
                .addQueryParameter("contentRating[]", "pornographic")
                .addQueryParameter("limit", "1")
            if (englishOnly) {
                builder.addQueryParameter("translatedLanguage[]", "en")
            }
            val req = Request.Builder()
                .url(builder.build())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            val root = JSONObject(executeJson(req))
            root.optInt("total", 0) > 0
        }.getOrDefault(false)
    }

    private fun executeJson(request: Request): String {
        httpClient.newCall(request).execute().use { response ->
            if (response.code == 429) {
                throw RateLimitException()
            }
            if (!response.isSuccessful) {
                throw IOException("MangaDex error (HTTP ${response.code})")
            }
            return response.body?.string() ?: throw IOException("Empty response from MangaDex")
        }
    }

    private suspend fun throttleGlobal() {
        apiMutex.withLock {
            val elapsed = System.currentTimeMillis() - lastApiCallMs
            if (elapsed < GLOBAL_MIN_GAP_MS) {
                delay(GLOBAL_MIN_GAP_MS - elapsed)
            }
            lastApiCallMs = System.currentTimeMillis()
        }
    }

    private suspend fun throttleAtHome() {
        atHomeMutex.withLock {
            val elapsed = System.currentTimeMillis() - lastAtHomeCallMs
            if (elapsed < AT_HOME_MIN_GAP_MS) {
                delay(AT_HOME_MIN_GAP_MS - elapsed)
            }
            lastAtHomeCallMs = System.currentTimeMillis()
        }
    }

    private class RateLimitException : IOException("Rate limited by MangaDex")
}
