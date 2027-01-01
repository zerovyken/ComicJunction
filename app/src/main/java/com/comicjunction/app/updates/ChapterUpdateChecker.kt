package com.comicjunction.app.updates

import android.content.Context
import androidx.compose.runtime.Immutable
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.mangadex.MangaDexFeedResult
import com.comicjunction.app.mangadex.MangaDexReaderClient
import com.comicjunction.app.mangadex.MangaDexUrlParser
import com.comicjunction.app.network.DohDnsResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.floor

enum class UpdateSource(val key: String, val label: String) {
    MANGADEX("mangadex", "MangaDex"),
    MANGAUPDATES("mangaupdates", "MangaUpdates");

    companion object {
        fun fromKey(key: String?): UpdateSource? =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
    }
}

enum class UpdateLookupStatus {
    HAS_UPDATE,
    UP_TO_DATE,
    NOT_FOUND,
    ERROR
}

@Immutable
data class SeriesUpdateRecord(
    val manhwaId: Long,
    val sourceKey: String? = null,
    val matchedId: String? = null,
    val matchedTitle: String? = null,
    val queryTitle: String = "",
    val latestChapter: Int? = null,
    val latestChapterRaw: String? = null,
    val lastCheckedAt: Long = 0L,
    val status: UpdateLookupStatus = UpdateLookupStatus.NOT_FOUND,
    val note: String? = null
) {
    val source: UpdateSource?
        get() = UpdateSource.fromKey(sourceKey)

    fun hasNewChapter(currentChapter: Int): Boolean =
        latestChapter != null && latestChapter > currentChapter
}

@Immutable
data class UpdateCheckSummaryRow(
    val manhwaId: Long,
    val title: String,
    val currentChapter: Int,
    val latestChapter: Int?,
    val latestChapterRaw: String?,
    val source: UpdateSource?,
    val status: UpdateLookupStatus,
    val note: String? = null
)

@Immutable
data class UpdateCheckSummary(
    val checkedAt: Long,
    val totalReading: Int,
    val updatedCount: Int,
    val upToDateCount: Int,
    val notFoundCount: Int,
    val errorCount: Int,
    val rows: List<UpdateCheckSummaryRow>,
    val bannerMessage: String? = null
)

@Immutable
data class UpdateCheckState(
    val isChecking: Boolean = false,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentTitle: String? = null,
    val lastSummary: UpdateCheckSummary? = null
)

/**
 * Local JSON persistence for public library chapter update checks ONLY.
 * Private Hub never reads from or writes to this store.
 */
class ChapterUpdateStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, FILE_NAME)
    private val mutex = Mutex()

    private val _records = MutableStateFlow<Map<Long, SeriesUpdateRecord>>(emptyMap())
    val records: StateFlow<Map<Long, SeriesUpdateRecord>> = _records.asStateFlow()

    @Volatile
    private var loaded = false

    suspend fun loadAsync() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (loaded) return@withContext
            val parsed = readFromDisk()
            _records.value = parsed
            loaded = true
        }
    }

    suspend fun putAll(updates: Map<Long, SeriesUpdateRecord>) = withContext(Dispatchers.IO) {
        if (updates.isEmpty()) return@withContext
        mutex.withLock {
            if (!loaded) {
                _records.value = readFromDisk()
                loaded = true
            }
            val merged = _records.value.toMutableMap()
            merged.putAll(updates)
            _records.value = merged
            writeToDisk(merged)
        }
    }

    suspend fun removeForManhwa(manhwaId: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                _records.value = readFromDisk()
                loaded = true
            }
            if (!_records.value.containsKey(manhwaId)) return@withContext
            val merged = _records.value.toMutableMap()
            merged.remove(manhwaId)
            _records.value = merged
            writeToDisk(merged)
        }
    }

    suspend fun pruneDeleted(existingIds: Set<Long>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                _records.value = readFromDisk()
                loaded = true
            }
            val filtered = _records.value.filterKeys { it in existingIds }
            if (filtered.size == _records.value.size) return@withContext
            _records.value = filtered
            writeToDisk(filtered)
        }
    }

    private fun readFromDisk(): Map<Long, SeriesUpdateRecord> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = LinkedHashMap<Long, SeriesUpdateRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("manhwaId", -1L)
                if (id <= 0L) continue
                val statusName = obj.optString("status", UpdateLookupStatus.NOT_FOUND.name)
                val status = runCatching { UpdateLookupStatus.valueOf(statusName) }
                    .getOrDefault(UpdateLookupStatus.NOT_FOUND)
                val latest = if (obj.has("latestChapter") && !obj.isNull("latestChapter")) {
                    obj.optInt("latestChapter")
                } else {
                    null
                }
                out[id] = SeriesUpdateRecord(
                    manhwaId = id,
                    sourceKey = obj.optString("sourceKey").takeIf { it.isNotBlank() && it != "null" },
                    matchedId = obj.optString("matchedId").takeIf { it.isNotBlank() && it != "null" },
                    matchedTitle = obj.optString("matchedTitle").takeIf { it.isNotBlank() && it != "null" },
                    queryTitle = obj.optString("queryTitle"),
                    latestChapter = latest,
                    latestChapterRaw = obj.optString("latestChapterRaw").takeIf { it.isNotBlank() && it != "null" },
                    lastCheckedAt = obj.optLong("lastCheckedAt", 0L),
                    status = status,
                    note = obj.optString("note").takeIf { it.isNotBlank() && it != "null" }
                )
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun writeToDisk(map: Map<Long, SeriesUpdateRecord>) {
        runCatching {
            val arr = JSONArray()
            map.values.forEach { rec ->
                arr.put(
                    JSONObject().apply {
                        put("manhwaId", rec.manhwaId)
                        put("sourceKey", rec.sourceKey ?: JSONObject.NULL)
                        put("matchedId", rec.matchedId ?: JSONObject.NULL)
                        put("matchedTitle", rec.matchedTitle ?: JSONObject.NULL)
                        put("queryTitle", rec.queryTitle)
                        put("latestChapter", rec.latestChapter ?: JSONObject.NULL)
                        put("latestChapterRaw", rec.latestChapterRaw ?: JSONObject.NULL)
                        put("lastCheckedAt", rec.lastCheckedAt)
                        put("status", rec.status.name)
                        put("note", rec.note ?: JSONObject.NULL)
                    }
                )
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val FILE_NAME = "chapter_updates.json"
    }
}

/**
 * Manual, public-library-only chapter update checker backed exclusively by
 * MangaDex and MangaUpdates official APIs. No scraping or unsupported site probing.
 */
object ChapterUpdateChecker {

    private const val MANGADEX_API = "https://api.mangadex.org"
    private const val MU_SEARCH_URL = "https://api.mangaupdates.com/v1/series/search"
    private const val MU_SERIES_URL = "https://api.mangaupdates.com/v1/series"

    private const val MANGADEX_MIN_GAP_MS = 280L
    private const val MU_MIN_GAP_MS = 560L
    private const val MIN_TITLE_SIMILARITY = 0.85

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val mdMutex = Mutex()
    private val muMutex = Mutex()

    @Volatile
    private var lastMdCallMs = 0L

    @Volatile
    private var lastMuCallMs = 0L

    private val httpClient: OkHttpClient by lazy {
        com.comicjunction.app.ComicJunctionApp.sharedHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkReadingSeries(
        items: List<ManhwaEntity>,
        existingRecords: Map<Long, SeriesUpdateRecord>,
        onProgress: (index: Int, total: Int, title: String) -> Unit
    ): Pair<Map<Long, SeriesUpdateRecord>, UpdateCheckSummary> = withContext(Dispatchers.IO) {
        val readingItems = items.filter { it.status == ManhwaStatus.READING }
        val updatedRecords = LinkedHashMap<Long, SeriesUpdateRecord>()
        val rows = ArrayList<UpdateCheckSummaryRow>(readingItems.size)

        var mdRateLimited = false
        var muRateLimited = false
        var updatedCount = 0
        var upToDateCount = 0
        var notFoundCount = 0
        var errorCount = 0

        val now = System.currentTimeMillis()
        readingItems.forEachIndexed { idx, manhwa ->
            onProgress(idx + 1, readingItems.size, manhwa.title)

            val prev = existingRecords[manhwa.id]
            val result = checkSingle(
                manhwa = manhwa,
                previous = prev,
                skipMangaDex = mdRateLimited,
                skipMangaUpdates = muRateLimited,
                checkedAt = now
            )

            if (result.mdRateLimited) mdRateLimited = true
            if (result.muRateLimited) muRateLimited = true

            val rec = result.record
            updatedRecords[manhwa.id] = rec

            when (rec.status) {
                UpdateLookupStatus.HAS_UPDATE -> updatedCount++
                UpdateLookupStatus.UP_TO_DATE -> upToDateCount++
                UpdateLookupStatus.NOT_FOUND -> notFoundCount++
                UpdateLookupStatus.ERROR -> errorCount++
            }

            rows.add(
                UpdateCheckSummaryRow(
                    manhwaId = manhwa.id,
                    title = manhwa.title,
                    currentChapter = manhwa.currentChapter,
                    latestChapter = rec.latestChapter,
                    latestChapterRaw = rec.latestChapterRaw,
                    source = rec.source,
                    status = rec.status,
                    note = rec.note
                )
            )
        }

        // Order: updates first, then errors, then up-to-date, then not found
        val sortedRows = rows.sortedWith(
            compareBy<UpdateCheckSummaryRow> {
                when (it.status) {
                    UpdateLookupStatus.HAS_UPDATE -> 0
                    UpdateLookupStatus.ERROR -> 1
                    UpdateLookupStatus.UP_TO_DATE -> 2
                    UpdateLookupStatus.NOT_FOUND -> 3
                }
            }.thenBy { it.title.lowercase(Locale.ROOT) }
        )

        val bannerMsg = when {
            mdRateLimited && muRateLimited -> "MangaDex and MangaUpdates rate limits reached. Try again in a minute."
            mdRateLimited -> "MangaDex rate limit reached — skipped remaining MangaDex lookups."
            muRateLimited -> "MangaUpdates rate limit reached — skipped remaining MangaUpdates lookups."
            else -> null
        }

        updatedRecords to UpdateCheckSummary(
            checkedAt = now,
            totalReading = readingItems.size,
            updatedCount = updatedCount,
            upToDateCount = upToDateCount,
            notFoundCount = notFoundCount,
            errorCount = errorCount,
            rows = sortedRows,
            bannerMessage = bannerMsg
        )
    }

    private data class SingleResult(
        val record: SeriesUpdateRecord,
        val mdRateLimited: Boolean = false,
        val muRateLimited: Boolean = false
    )

    private suspend fun checkSingle(
        manhwa: ManhwaEntity,
        previous: SeriesUpdateRecord?,
        skipMangaDex: Boolean,
        skipMangaUpdates: Boolean,
        checkedAt: Long
    ): SingleResult {
        val normTitle = normalizeTitle(manhwa.title)
        val sameCachedTitle = previous != null &&
            previous.matchedId != null &&
            previous.queryTitle == normTitle

        var mdHitRateLimit = false
        var muHitRateLimit = false
        var sawError: String? = null

        // 1. Direct MangaDex URL check
        if (MangaDexUrlParser.parse(manhwa.targetUrl) != null) {
            if (skipMangaDex) {
                return SingleResult(
                    record = keepPreviousOrError(manhwa, previous, normTitle, checkedAt, "MangaDex rate limited"),
                    mdRateLimited = true
                )
            }
            val resolved = MangaDexReaderClient.resolveMangaId(manhwa.targetUrl).getOrNull()
            if (resolved != null) {
                when (val feed = fetchMangaDexLatest(resolved)) {
                    is LatestResult.Found -> {
                        return SingleResult(
                            record = buildFoundRecord(
                                manhwa = manhwa,
                                source = UpdateSource.MANGADEX,
                                matchedId = resolved,
                                matchedTitle = manhwa.title,
                                normTitle = normTitle,
                                latestChapter = feed.chapter,
                                latestChapterRaw = feed.chapterRaw,
                                checkedAt = checkedAt
                            )
                        )
                    }
                    is LatestResult.RateLimited -> {
                        mdHitRateLimit = true
                        sawError = "MangaDex rate limited"
                    }
                    is LatestResult.NotFound -> {
                        // Fall through to MangaUpdates for external-only / missing EN series
                    }
                    is LatestResult.Failure -> {
                        sawError = feed.message
                    }
                }
            }
        } else if (sameCachedTitle && previous != null) {
            // 2. Reuse cached match when title hasn't changed
            when (previous.source) {
                UpdateSource.MANGADEX -> if (!skipMangaDex) {
                    val cachedId = previous.matchedId
                    if (!cachedId.isNullOrBlank()) {
                        when (val feed = fetchMangaDexLatest(cachedId)) {
                            is LatestResult.Found -> {
                                return SingleResult(
                                    record = buildFoundRecord(
                                        manhwa = manhwa,
                                        source = UpdateSource.MANGADEX,
                                        matchedId = cachedId,
                                        matchedTitle = previous.matchedTitle ?: manhwa.title,
                                        normTitle = normTitle,
                                        latestChapter = feed.chapter,
                                        latestChapterRaw = feed.chapterRaw,
                                        checkedAt = checkedAt
                                    )
                                )
                            }
                            is LatestResult.RateLimited -> {
                                mdHitRateLimit = true
                                sawError = "MangaDex rate limited"
                            }
                            is LatestResult.NotFound -> Unit
                            is LatestResult.Failure -> sawError = feed.message
                        }
                    }
                } else {
                    mdHitRateLimit = true
                }

                UpdateSource.MANGAUPDATES -> if (!skipMangaUpdates) {
                    val cachedId = previous.matchedId?.toLongOrNull()
                    if (cachedId != null && cachedId > 0L) {
                        when (val mu = fetchMangaUpdatesLatest(cachedId)) {
                            is LatestResult.Found -> {
                                return SingleResult(
                                    record = buildFoundRecord(
                                        manhwa = manhwa,
                                        source = UpdateSource.MANGAUPDATES,
                                        matchedId = cachedId.toString(),
                                        matchedTitle = mu.matchedTitle ?: previous.matchedTitle ?: manhwa.title,
                                        normTitle = normTitle,
                                        latestChapter = mu.chapter,
                                        latestChapterRaw = mu.chapterRaw,
                                        checkedAt = checkedAt
                                    )
                                )
                            }
                            is LatestResult.RateLimited -> {
                                muHitRateLimit = true
                                sawError = "MangaUpdates rate limited"
                            }
                            is LatestResult.NotFound -> Unit
                            is LatestResult.Failure -> sawError = mu.message
                        }
                    }
                } else {
                    muHitRateLimit = true
                }

                null -> Unit
            }
        }

        // 3. Title search on MangaDex (only if not already a MangaDex URL and not rate-limited)
        if (!skipMangaDex && !mdHitRateLimit && MangaDexUrlParser.parse(manhwa.targetUrl) == null &&
            !(sameCachedTitle && previous?.source == UpdateSource.MANGADEX)
        ) {
            when (val match = searchMangaDexBestMatch(manhwa.title, normTitle)) {
                is SearchResult.Matched -> {
                    when (val feed = fetchMangaDexLatest(match.id)) {
                        is LatestResult.Found -> {
                            return SingleResult(
                                record = buildFoundRecord(
                                    manhwa = manhwa,
                                    source = UpdateSource.MANGADEX,
                                    matchedId = match.id,
                                    matchedTitle = match.title,
                                    normTitle = normTitle,
                                    latestChapter = feed.chapter,
                                    latestChapterRaw = feed.chapterRaw,
                                    checkedAt = checkedAt
                                )
                            )
                        }
                        is LatestResult.RateLimited -> {
                            mdHitRateLimit = true
                            sawError = "MangaDex rate limited"
                        }
                        is LatestResult.NotFound -> Unit
                        is LatestResult.Failure -> sawError = feed.message
                    }
                }
                is SearchResult.RateLimited -> {
                    mdHitRateLimit = true
                    sawError = "MangaDex rate limited"
                }
                is SearchResult.NotFound -> Unit
                is SearchResult.Failure -> {
                    if (sawError == null) sawError = match.message
                }
            }
        }

        // 4. Title search on MangaUpdates
        if (!skipMangaUpdates && !muHitRateLimit &&
            !(sameCachedTitle && previous?.source == UpdateSource.MANGAUPDATES)
        ) {
            when (val match = searchMangaUpdatesBestMatch(manhwa.title, normTitle)) {
                is SearchResult.Matched -> {
                    val seriesId = match.id.toLongOrNull()
                    if (seriesId != null && seriesId > 0L) {
                        when (val mu = fetchMangaUpdatesLatest(seriesId)) {
                            is LatestResult.Found -> {
                                return SingleResult(
                                    record = buildFoundRecord(
                                        manhwa = manhwa,
                                        source = UpdateSource.MANGAUPDATES,
                                        matchedId = seriesId.toString(),
                                        matchedTitle = mu.matchedTitle ?: match.title,
                                        normTitle = normTitle,
                                        latestChapter = mu.chapter,
                                        latestChapterRaw = mu.chapterRaw,
                                        checkedAt = checkedAt
                                    ),
                                    mdRateLimited = mdHitRateLimit
                                )
                            }
                            is LatestResult.RateLimited -> {
                                muHitRateLimit = true
                                sawError = "MangaUpdates rate limited"
                            }
                            is LatestResult.NotFound -> {
                                if (sawError == null) sawError = null
                            }
                            is LatestResult.Failure -> {
                                sawError = mu.message
                            }
                        }
                    }
                }
                is SearchResult.RateLimited -> {
                    muHitRateLimit = true
                    sawError = "MangaUpdates rate limited"
                }
                is SearchResult.NotFound -> Unit
                is SearchResult.Failure -> {
                    if (sawError == null) sawError = match.message
                }
            }
        }

        val finalRecord = if (sawError != null) {
            keepPreviousOrError(manhwa, previous, normTitle, checkedAt, sawError)
        } else {
            SeriesUpdateRecord(
                manhwaId = manhwa.id,
                sourceKey = null,
                matchedId = null,
                matchedTitle = null,
                queryTitle = normTitle,
                latestChapter = null,
                latestChapterRaw = null,
                lastCheckedAt = checkedAt,
                status = UpdateLookupStatus.NOT_FOUND,
                note = "Not found on MangaDex or MangaUpdates"
            )
        }
        return SingleResult(
            record = finalRecord,
            mdRateLimited = mdHitRateLimit,
            muRateLimited = muHitRateLimit
        )
    }

    private fun keepPreviousOrError(
        manhwa: ManhwaEntity,
        previous: SeriesUpdateRecord?,
        normTitle: String,
        checkedAt: Long,
        message: String
    ): SeriesUpdateRecord = SeriesUpdateRecord(
        manhwaId = manhwa.id,
        sourceKey = previous?.sourceKey,
        matchedId = previous?.matchedId,
        matchedTitle = previous?.matchedTitle,
        queryTitle = normTitle,
        latestChapter = previous?.latestChapter,
        latestChapterRaw = previous?.latestChapterRaw,
        lastCheckedAt = checkedAt,
        status = UpdateLookupStatus.ERROR,
        note = message
    )

    private fun buildFoundRecord(
        manhwa: ManhwaEntity,
        source: UpdateSource,
        matchedId: String,
        matchedTitle: String,
        normTitle: String,
        latestChapter: Int,
        latestChapterRaw: String,
        checkedAt: Long
    ): SeriesUpdateRecord {
        val status = if (latestChapter > manhwa.currentChapter) {
            UpdateLookupStatus.HAS_UPDATE
        } else {
            UpdateLookupStatus.UP_TO_DATE
        }
        return SeriesUpdateRecord(
            manhwaId = manhwa.id,
            sourceKey = source.key,
            matchedId = matchedId,
            matchedTitle = matchedTitle,
            queryTitle = normTitle,
            latestChapter = latestChapter,
            latestChapterRaw = latestChapterRaw,
            lastCheckedAt = checkedAt,
            status = status,
            note = null
        )
    }

    private sealed class SearchResult {
        data class Matched(val id: String, val title: String) : SearchResult()
        data object NotFound : SearchResult()
        data object RateLimited : SearchResult()
        data class Failure(val message: String) : SearchResult()
    }

    private sealed class LatestResult {
        data class Found(val chapter: Int, val chapterRaw: String, val matchedTitle: String? = null) : LatestResult()
        data object NotFound : LatestResult()
        data object RateLimited : LatestResult()
        data class Failure(val message: String) : LatestResult()
    }

    private suspend fun fetchMangaDexLatest(mangaId: String): LatestResult {
        return when (val feed = MangaDexReaderClient.fetchEnglishFeed(mangaId, useCache = false)) {
            is MangaDexFeedResult.Success -> {
                val highest = feed.chapters.maxByOrNull {
                    it.chapterRaw.toDoubleOrNull() ?: it.chapterNumber.toDouble()
                } ?: return LatestResult.NotFound
                val rawDouble = highest.chapterRaw.toDoubleOrNull()
                val latestInt = if (rawDouble != null && rawDouble >= 0.0) {
                    floor(rawDouble).toInt()
                } else {
                    highest.chapterNumber
                }
                if (latestInt <= 0) LatestResult.NotFound
                else LatestResult.Found(latestInt, highest.chapterRaw.ifBlank { latestInt.toString() })
            }
            is MangaDexFeedResult.NoEnglishChapters -> LatestResult.NotFound
            is MangaDexFeedResult.Failure -> {
                if (feed.isRateLimited) LatestResult.RateLimited
                else LatestResult.Failure(feed.message)
            }
        }
    }

    private suspend fun searchMangaDexBestMatch(rawTitle: String, normTarget: String): SearchResult {
        if (normTarget.isBlank()) return SearchResult.NotFound
        return try {
            throttleMangaDex()
            val url = "$MANGADEX_API/manga".toHttpUrl().newBuilder()
                .addQueryParameter("title", rawTitle.trim())
                .addQueryParameter("limit", "8")
                .addQueryParameter("availableTranslatedLanguage[]", "en")
                .addQueryParameter("contentRating[]", "safe")
                .addQueryParameter("contentRating[]", "suggestive")
                .addQueryParameter("contentRating[]", "erotica")
                .addQueryParameter("order[relevance]", "desc")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", MangaDexReaderClient.USER_AGENT)
                .header("Accept", "application/json")
                .build()

            val body = httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 429) return SearchResult.RateLimited
                if (!resp.isSuccessful) return SearchResult.Failure("MangaDex HTTP ${resp.code}")
                resp.body?.string() ?: return SearchResult.NotFound
            }

            val data = JSONObject(body).optJSONArray("data") ?: return SearchResult.NotFound
            var bestScore = 0.0
            var bestId: String? = null
            var bestTitle: String? = null
            var bestIsKorean = false

            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val attrs = item.optJSONObject("attributes") ?: continue
                val titlesObj = attrs.optJSONObject("title")
                val candidateTitles = mutableListOf<String>()
                if (titlesObj != null) {
                    val keys = titlesObj.keys()
                    while (keys.hasNext()) {
                        val v = titlesObj.optString(keys.next())
                        if (v.isNotBlank()) candidateTitles.add(v)
                    }
                }
                val altArr = attrs.optJSONArray("altTitles")
                if (altArr != null) {
                    for (j in 0 until altArr.length()) {
                        val alt = altArr.optJSONObject(j) ?: continue
                        val keys = alt.keys()
                        while (keys.hasNext()) {
                            val v = alt.optString(keys.next())
                            if (v.isNotBlank()) candidateTitles.add(v)
                        }
                    }
                }

                val displayTitle = titlesObj?.optString("en")?.takeIf { it.isNotBlank() }
                    ?: candidateTitles.firstOrNull()
                    ?: continue
                val isKorean = attrs.optString("originalLanguage").equals("ko", ignoreCase = true)

                val score = candidateTitles.maxOfOrNull { similarity(normTarget, normalizeTitle(it)) } ?: 0.0
                if (score > bestScore || (score == bestScore && isKorean && !bestIsKorean)) {
                    bestScore = score
                    bestId = id
                    bestTitle = displayTitle
                    bestIsKorean = isKorean
                }
            }

            if (bestId != null && bestTitle != null && bestScore >= MIN_TITLE_SIMILARITY) {
                SearchResult.Matched(bestId, bestTitle)
            } else {
                SearchResult.NotFound
            }
        } catch (e: IOException) {
            SearchResult.Failure(e.message ?: "MangaDex lookup failed")
        } catch (e: Exception) {
            SearchResult.Failure(e.message ?: "MangaDex lookup failed")
        }
    }

    private suspend fun searchMangaUpdatesBestMatch(rawTitle: String, normTarget: String): SearchResult {
        if (normTarget.isBlank()) return SearchResult.NotFound
        return try {
            throttleMangaUpdates()
            val payload = JSONObject().apply {
                put("search", rawTitle.trim())
                put("page", 1)
                put("perpage", 10)
            }
            val req = Request.Builder()
                .url(MU_SEARCH_URL)
                .header("User-Agent", MangaDexReaderClient.USER_AGENT)
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            val body = httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 429 || resp.code == 503) return SearchResult.RateLimited
                if (!resp.isSuccessful) return SearchResult.Failure("MangaUpdates HTTP ${resp.code}")
                resp.body?.string() ?: return SearchResult.NotFound
            }

            val results = JSONObject(body).optJSONArray("results") ?: return SearchResult.NotFound
            var bestScore = 0.0
            var bestId: String? = null
            var bestTitle: String? = null
            var bestIsManhwa = false

            for (i in 0 until results.length()) {
                val rec = results.optJSONObject(i)?.optJSONObject("record") ?: continue
                val seriesId = rec.optLong("series_id", 0L)
                if (seriesId <= 0L) continue
                val title = cleanEntities(rec.optString("title"))
                if (title.isBlank()) continue
                val type = rec.optString("type").lowercase(Locale.ROOT)
                val isManhwa = type.contains("manhwa") || type.contains("webtoon")

                val score = similarity(normTarget, normalizeTitle(title))
                if (score > bestScore || (score == bestScore && isManhwa && !bestIsManhwa)) {
                    bestScore = score
                    bestId = seriesId.toString()
                    bestTitle = title
                    bestIsManhwa = isManhwa
                }
            }

            if (bestId != null && bestTitle != null && bestScore >= MIN_TITLE_SIMILARITY) {
                SearchResult.Matched(bestId, bestTitle)
            } else {
                SearchResult.NotFound
            }
        } catch (e: IOException) {
            SearchResult.Failure(e.message ?: "MangaUpdates lookup failed")
        } catch (e: Exception) {
            SearchResult.Failure(e.message ?: "MangaUpdates lookup failed")
        }
    }

    private suspend fun fetchMangaUpdatesLatest(seriesId: Long): LatestResult {
        return try {
            throttleMangaUpdates()
            val req = Request.Builder()
                .url("$MU_SERIES_URL/$seriesId")
                .header("User-Agent", MangaDexReaderClient.USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            val body = httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 429 || resp.code == 503) return LatestResult.RateLimited
                if (resp.code == 404) return LatestResult.NotFound
                if (!resp.isSuccessful) return LatestResult.Failure("MangaUpdates HTTP ${resp.code}")
                resp.body?.string() ?: return LatestResult.NotFound
            }

            val obj = JSONObject(body)
            val title = cleanEntities(obj.optString("title")).takeIf { it.isNotBlank() }
            val latest = obj.optInt("latest_chapter", 0)
            if (latest <= 0) {
                LatestResult.NotFound
            } else {
                LatestResult.Found(latest, latest.toString(), matchedTitle = title)
            }
        } catch (e: IOException) {
            LatestResult.Failure(e.message ?: "MangaUpdates lookup failed")
        } catch (e: Exception) {
            LatestResult.Failure(e.message ?: "MangaUpdates lookup failed")
        }
    }

    private suspend fun throttleMangaDex() {
        mdMutex.withLock {
            val elapsed = System.currentTimeMillis() - lastMdCallMs
            if (elapsed < MANGADEX_MIN_GAP_MS) delay(MANGADEX_MIN_GAP_MS - elapsed)
            lastMdCallMs = System.currentTimeMillis()
        }
    }

    private suspend fun throttleMangaUpdates() {
        muMutex.withLock {
            val elapsed = System.currentTimeMillis() - lastMuCallMs
            if (elapsed < MU_MIN_GAP_MS) delay(MU_MIN_GAP_MS - elapsed)
            lastMuCallMs = System.currentTimeMillis()
        }
    }

    internal fun normalizeTitle(raw: String): String {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        val noDiacritics = decomposed.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
        return noDiacritics
            .replace(Regex("""\s*[\(\[]\s*(official|webtoon|manhwa|manga|uncensored|colored|colour)\s*[\)\]]""", RegexOption.IGNORE_CASE), " ")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }

    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val maxLen = maxOf(a.length, b.length)
        val dist = levenshtein(a, b)
        return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    private fun cleanEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .trim()
    }
}
