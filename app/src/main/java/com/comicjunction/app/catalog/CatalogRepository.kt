package com.comicjunction.app.catalog

import android.content.Context
import kotlinx.coroutines.Dispatchers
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
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Lightweight, no-key public manhwa catalog client backed by MangaDex, AniList, and MangaUpdates,
 * with offline-first JSON caching strictly inside private internal app storage (RAM-only for Private Hub).
 */
class CatalogRepository(context: Context) {

    private val appContext = context.applicationContext

    private val cacheDir: File
        get() = File(appContext.filesDir, CACHE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    private val httpClient: OkHttpClient by lazy {
        com.comicjunction.app.ComicJunctionApp.sharedHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .build()
    }

    suspend fun loadCachedPage(
        source: CatalogSource = CatalogSource.MANGADEX,
        category: CatalogCategory,
        genreTagId: String?,
        query: String
    ): CatalogPageResult? = withContext(Dispatchers.IO) {
        if (query.isNotBlank()) return@withContext null
        val file = pageCacheFile(source, category, genreTagId)
        if (!file.exists()) return@withContext null
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            when (source) {
                CatalogSource.MANGADEX -> parseCatalogResponse(raw, offset = 0, fromCache = true)
                CatalogSource.ANILIST -> parseAniListResponse(raw, offset = 0, fromCache = true)
                CatalogSource.MANGAUPDATES -> parseMangaUpdatesResponse(raw, offset = 0, fromCache = true)
            }
        }.getOrNull()
    }

    suspend fun fetchCatalog(
        source: CatalogSource = CatalogSource.MANGADEX,
        category: CatalogCategory,
        genreTagId: String? = null,
        query: String = "",
        offset: Int = 0,
        limit: Int = PAGE_SIZE,
        ratingFilter: CatalogRatingFilter? = null
    ): Result<CatalogPageResult> = when (source) {
        CatalogSource.MANGADEX -> fetchMangaDexCatalog(
            category = category,
            genreTagId = genreTagId,
            query = query,
            offset = offset,
            limit = limit,
            ratingFilter = ratingFilter
        )
        CatalogSource.ANILIST -> fetchAniListCatalog(
            category = category,
            genre = genreTagId,
            query = query,
            offset = offset,
            limit = limit,
            isPrivateCatalog = ratingFilter != null
        )
        CatalogSource.MANGAUPDATES -> fetchMangaUpdatesCatalog(
            category = category,
            genre = genreTagId,
            query = query,
            offset = offset,
            isPrivateCatalog = ratingFilter != null
        )
    }

    private suspend fun fetchMangaDexCatalog(
        category: CatalogCategory,
        genreTagId: String?,
        query: String,
        offset: Int,
        limit: Int,
        ratingFilter: CatalogRatingFilter?
    ): Result<CatalogPageResult> = withContext(Dispatchers.IO) {
        runCatching {
            val isPrivateCatalog = ratingFilter != null
            val urlBuilder = "$API_BASE/manga".toHttpUrl().newBuilder()
                .addQueryParameter("limit", limit.toString())
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("originalLanguage[]", "ko")
                .addQueryParameter("availableTranslatedLanguage[]", "en")
                .addQueryParameter("includes[]", "cover_art")
                .addQueryParameter("hasAvailableChapters", "true")
                .addQueryParameter("order[${category.orderKey}]", category.orderDir)

            if (ratingFilter != null) {
                // Skip "safe" entries inside Private Hub.
                ratingFilter.apiRatings
                    .filterNot { it.equals("safe", ignoreCase = true) }
                    .forEach { rating ->
                        urlBuilder.addQueryParameter("contentRating[]", rating)
                    }
            } else {
                urlBuilder.addQueryParameter("contentRating[]", "safe")
                urlBuilder.addQueryParameter("contentRating[]", "suggestive")
            }

            val trimmedQuery = query.trim()
            if (trimmedQuery.isNotEmpty()) {
                urlBuilder.addQueryParameter("title", trimmedQuery)
            }
            if (!genreTagId.isNullOrBlank()) {
                urlBuilder.addQueryParameter("includedTags[]", genreTagId)
            }

            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            val bodyText = httpClient.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    throw IOException("Too many requests. Please wait a moment and retry.")
                }
                if (!response.isSuccessful) {
                    throw IOException("Could not load MangaDex (HTTP ${response.code})")
                }
                response.body?.string() ?: throw IOException("Empty catalog response")
            }

            val parsed = parseCatalogResponse(bodyText, offset = offset, fromCache = false)

            // Only cache public catalog responses to disk; private catalog stays RAM-only
            if (!isPrivateCatalog && offset == 0 && trimmedQuery.isEmpty()) {
                runCatching {
                    pageCacheFile(CatalogSource.MANGADEX, category, genreTagId).writeText(bodyText, Charsets.UTF_8)
                }
            }

            parsed
        }
    }

    private suspend fun fetchAniListCatalog(
        category: CatalogCategory,
        genre: String?,
        query: String,
        offset: Int,
        limit: Int,
        isPrivateCatalog: Boolean
    ): Result<CatalogPageResult> = withContext(Dispatchers.IO) {
        runCatching {
            val page = (offset / limit.coerceAtLeast(1)) + 1
            val sortKey = when (category) {
                CatalogCategory.POPULAR -> "POPULARITY_DESC"
                CatalogCategory.TOP_RATED -> "SCORE_DESC"
                CatalogCategory.LATEST -> "UPDATED_AT_DESC"
            }
            val trimmedQuery = query.trim()
            val gql = """
                query(${'$'}page:Int,${'$'}perPage:Int,${'$'}isAdult:Boolean,${'$'}search:String,${'$'}genre:[String],${'$'}sort:[MediaSort]){
                  Page(page:${'$'}page,perPage:${'$'}perPage){
                    pageInfo{total currentPage hasNextPage}
                    media(type:MANGA,countryOfOrigin:KR,isAdult:${'$'}isAdult,search:${'$'}search,genre_in:${'$'}genre,sort:${'$'}sort){
                      id
                      title{english romaji native}
                      description(asHtml:false)
                      coverImage{large medium}
                      status
                      genres
                      chapters
                      startDate{year}
                      siteUrl
                      isAdult
                    }
                  }
                }
            """.trimIndent()

            val variables = JSONObject().apply {
                put("page", page)
                put("perPage", limit)
                // Adult-only when browsing from Private Hub.
                put("isAdult", isPrivateCatalog)
                put("sort", JSONArray().put(sortKey))
                if (trimmedQuery.isNotEmpty()) put("search", trimmedQuery)
                if (!genre.isNullOrBlank()) put("genre", JSONArray().put(genre))
            }
            val payload = JSONObject().apply {
                put("query", gql)
                put("variables", variables)
            }

            val request = Request.Builder()
                .url(ANILIST_API_URL)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val bodyText = httpClient.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    throw IOException("AniList rate limit reached. Please wait a moment and retry.")
                }
                if (!response.isSuccessful) {
                    throw IOException("Could not load AniList (HTTP ${response.code})")
                }
                response.body?.string() ?: throw IOException("Empty AniList response")
            }

            val parsed = parseAniListResponse(bodyText, offset = offset, fromCache = false)
            if (!isPrivateCatalog && offset == 0 && trimmedQuery.isEmpty()) {
                runCatching {
                    pageCacheFile(CatalogSource.ANILIST, category, genre).writeText(bodyText, Charsets.UTF_8)
                }
            }
            parsed
        }
    }

    private suspend fun fetchMangaUpdatesCatalog(
        category: CatalogCategory,
        genre: String?,
        query: String,
        offset: Int,
        isPrivateCatalog: Boolean
    ): Result<CatalogPageResult> = withContext(Dispatchers.IO) {
        runCatching {
            val page = (offset / MANGAUPDATES_PAGE_SIZE) + 1
            val orderBy = when (category) {
                CatalogCategory.POPULAR -> "list_reading"
                CatalogCategory.TOP_RATED -> "rating"
                CatalogCategory.LATEST -> "date_added"
            }
            val trimmedQuery = query.trim()

            val payload = JSONObject().apply {
                put("page", page)
                put("perpage", MANGAUPDATES_PAGE_SIZE)
                put("type", JSONArray().put("Manhwa"))
                put("orderby", orderBy)
                if (trimmedQuery.isNotEmpty()) put("search", trimmedQuery)

                if (isPrivateCatalog) {
                    // Require Adult genre when browsing from Private Hub.
                    val genreArr = JSONArray().put("Adult")
                    if (!genre.isNullOrBlank() && !genre.equals("Adult", ignoreCase = true)) {
                        genreArr.put(genre)
                    }
                    put("genre", genreArr)
                } else {
                    if (!genre.isNullOrBlank()) {
                        put("genre", JSONArray().put(genre))
                    }
                    put("exclude_genre", JSONArray().apply {
                        put("Adult")
                        put("Hentai")
                        put("Smut")
                    })
                }
            }

            val request = Request.Builder()
                .url(MANGAUPDATES_SEARCH_URL)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val bodyText = httpClient.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    throw IOException("MangaUpdates rate limit reached. Please wait a moment and retry.")
                }
                if (!response.isSuccessful) {
                    throw IOException("Could not load MangaUpdates (HTTP ${response.code})")
                }
                response.body?.string() ?: throw IOException("Empty MangaUpdates response")
            }

            val parsed = parseMangaUpdatesResponse(bodyText, offset = offset, fromCache = false)
            if (!isPrivateCatalog && offset == 0 && trimmedQuery.isEmpty()) {
                runCatching {
                    pageCacheFile(CatalogSource.MANGAUPDATES, category, genre).writeText(bodyText, Charsets.UTF_8)
                }
            }
            parsed
        }
    }

    suspend fun fetchGenreTags(
        source: CatalogSource = CatalogSource.MANGADEX,
        includePrivateTags: Boolean = false
    ): List<CatalogGenreTag> = when (source) {
        CatalogSource.ANILIST -> {
            val list = if (includePrivateTags) ANILIST_PRIVATE_GENRES else ANILIST_PUBLIC_GENRES
            list.map { CatalogGenreTag(id = it, name = it) }
        }
        CatalogSource.MANGAUPDATES -> {
            val list = if (includePrivateTags) MANGAUPDATES_PRIVATE_GENRES else MANGAUPDATES_PUBLIC_GENRES
            list.map { CatalogGenreTag(id = it, name = it) }
        }
        CatalogSource.MANGADEX -> fetchMangaDexGenreTags(includePrivateTags)
    }

    private suspend fun fetchMangaDexGenreTags(includePrivateTags: Boolean): List<CatalogGenreTag> =
        withContext(Dispatchers.IO) {
            val cacheFile = File(cacheDir, TAGS_CACHE_FILE)
            val cached = runCatching {
                if (cacheFile.exists() && (System.currentTimeMillis() - cacheFile.lastModified() < TAGS_TTL_MS)) {
                    parseGenreTags(cacheFile.readText(Charsets.UTF_8), includePrivateTags)
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())

            if (cached.isNotEmpty()) return@withContext cached

            val remote = runCatching {
                val request = Request.Builder()
                    .url("$API_BASE/manga/tag")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
                val bodyText = httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching emptyList()
                    response.body?.string().orEmpty()
                }
                if (bodyText.isNotEmpty()) {
                    runCatching { cacheFile.writeText(bodyText, Charsets.UTF_8) }
                    parseGenreTags(bodyText, includePrivateTags)
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())

            if (remote.isNotEmpty()) {
                remote
            } else {
                // Fall back to stale cache if offline
                runCatching {
                    if (cacheFile.exists()) parseGenreTags(cacheFile.readText(Charsets.UTF_8), includePrivateTags)
                    else emptyList()
                }.getOrDefault(emptyList())
            }
        }

    private fun pageCacheFile(
        source: CatalogSource,
        category: CatalogCategory,
        genreTagId: String?
    ): File {
        val tagPart = genreTagId
            ?.lowercase(Locale.ROOT)
            ?.replace(Regex("[^a-z0-9]+"), "_")
            ?.take(16)
            ?.ifBlank { "all" }
            ?: "all"
        return File(cacheDir, "cat_${source.name.lowercase(Locale.ROOT)}_${category.name.lowercase(Locale.ROOT)}_$tagPart.json")
    }

    fun getCacheSizeBytes(): Long {
        val dir = File(appContext.filesDir, CACHE_DIR_NAME)
        if (!dir.exists()) return 0L
        return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    fun clearCache(): Long {
        val dir = File(appContext.filesDir, CACHE_DIR_NAME)
        if (!dir.exists()) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val len = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    freed += len
                }
            }
        }
        return freed
    }

    private fun parseGenreTags(rawJson: String, includePrivateTags: Boolean): List<CatalogGenreTag> {
        val root = JSONObject(rawJson)
        val data = root.optJSONArray("data") ?: return emptyList()
        val found = mutableMapOf<String, CatalogGenreTag>()

        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            if (id.isBlank()) continue
            val attrs = obj.optJSONObject("attributes") ?: continue
            val group = attrs.optString("group")
            val name = attrs.optJSONObject("name")?.optString("en").orEmpty()
            if (name.isBlank()) continue

            if (includePrivateTags) {
                val allowed = (group == "genre" && name in PRIVATE_GENRES) ||
                    (group == "theme" && name in PRIVATE_THEMES)
                if (allowed) {
                    found[name] = CatalogGenreTag(id = id, name = name)
                }
            } else {
                if (group == "genre" && name in PREFERRED_GENRES) {
                    found[name] = CatalogGenreTag(id = id, name = name)
                }
            }
        }
        return if (includePrivateTags) {
            found.values.sortedBy { it.name }
        } else {
            PREFERRED_GENRES.mapNotNull { found[it] }
        }
    }

    private fun parseCatalogResponse(
        rawJson: String,
        offset: Int,
        fromCache: Boolean
    ): CatalogPageResult {
        val root = JSONObject(rawJson)
        val data = root.optJSONArray("data") ?: JSONArray()
        val total = root.optInt("total", data.length())
        val items = ArrayList<CatalogItem>(data.length())

        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            if (id.isBlank()) continue
            val attrs = obj.optJSONObject("attributes") ?: continue

            val title = pickBestEnglishTitle(
                primary = attrs.optJSONObject("title"),
                altTitles = attrs.optJSONArray("altTitles")
            )

            val rawDesc = pickLocalizedText(attrs.optJSONObject("description")).orEmpty()
            val cleanDesc = cleanMarkdown(rawDesc)

            val rawStatus = attrs.optString("status", "ongoing")
            val status = when (rawStatus.lowercase(Locale.ROOT)) {
                "completed" -> "Completed"
                "hiatus" -> "Hiatus"
                "cancelled" -> "Cancelled"
                else -> "Ongoing"
            }

            val lastChapter = attrs.optString("lastChapter")
                .takeIf { it.isNotBlank() && it != "null" }
            val year = if (attrs.has("year") && !attrs.isNull("year")) {
                attrs.optInt("year").takeIf { it > 1900 }
            } else {
                null
            }

            val tags = ArrayList<String>(4)
            val tagsArr = attrs.optJSONArray("tags")
            if (tagsArr != null) {
                for (tIdx in 0 until tagsArr.length()) {
                    if (tags.size >= 4) break
                    val tAttrs = tagsArr.optJSONObject(tIdx)?.optJSONObject("attributes") ?: continue
                    val group = tAttrs.optString("group")
                    if (group == "genre" || group == "theme") {
                        val tName = tAttrs.optJSONObject("name")?.optString("en")
                        if (!tName.isNullOrBlank()) tags.add(tName)
                    }
                }
            }

            var coverFileName: String? = null
            val rels = obj.optJSONArray("relationships")
            if (rels != null) {
                for (rIdx in 0 until rels.length()) {
                    val rel = rels.optJSONObject(rIdx) ?: continue
                    if (rel.optString("type") == "cover_art") {
                        coverFileName = rel.optJSONObject("attributes")
                            ?.optString("fileName")
                            ?.takeIf { it.isNotBlank() }
                        break
                    }
                }
            }

            val coverUrl = coverFileName?.let { "$COVER_BASE/$id/$it.256.jpg" }

            items.add(
                CatalogItem(
                    id = id,
                    title = title,
                    description = cleanDesc,
                    coverUrl = coverUrl,
                    status = status,
                    tags = tags,
                    lastChapter = lastChapter,
                    year = year,
                    mangadexUrl = "https://mangadex.org/title/$id"
                )
            )
        }

        return CatalogPageResult(
            items = items,
            total = total,
            offset = offset,
            fromCache = fromCache
        )
    }

    /**
     * Resolves the best English title:
     * 1. `title.en`
     * 2. Any `altTitles[].en` (MangaDex frequently keeps Korean/romanized in `title` and English here)
     * 3. `title.ko-ro` / `title.ja-ro`
     * 4. `altTitles[].ko-ro` / `altTitles[].ja-ro`
     * 5. First non-empty title value
     */
    private fun pickBestEnglishTitle(primary: JSONObject?, altTitles: JSONArray?): String {
        primary?.optString("en")?.takeIf { it.isNotBlank() }?.let { return it }
        pickAltTitleByLang(altTitles, "en")?.let { return it }
        primary?.optString("ko-ro")?.takeIf { it.isNotBlank() }?.let { return it }
        primary?.optString("ja-ro")?.takeIf { it.isNotBlank() }?.let { return it }
        pickAltTitleByLang(altTitles, "ko-ro")?.let { return it }
        pickAltTitleByLang(altTitles, "ja-ro")?.let { return it }
        return pickLocalizedText(primary) ?: "Untitled"
    }

    private fun pickLocalizedText(obj: JSONObject?): String? {
        if (obj == null) return null
        val en = obj.optString("en").takeIf { it.isNotBlank() }
        if (en != null) return en
        val koRo = obj.optString("ko-ro").takeIf { it.isNotBlank() }
        if (koRo != null) return koRo
        val keys = obj.keys()
        while (keys.hasNext()) {
            val value = obj.optString(keys.next())
            if (value.isNotBlank()) return value
        }
        return null
    }

    private fun pickAltTitleByLang(arr: JSONArray?, langKey: String): String? {
        if (arr == null) return null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val value = obj.optString(langKey)
            if (value.isNotBlank()) return value
        }
        return null
    }

    private fun parseAniListResponse(
        rawJson: String,
        offset: Int,
        fromCache: Boolean
    ): CatalogPageResult {
        val root = JSONObject(rawJson)
        val pageObj = root.optJSONObject("data")?.optJSONObject("Page") ?: return CatalogPageResult(
            items = emptyList(),
            total = 0,
            offset = offset,
            fromCache = fromCache
        )
        val pageInfo = pageObj.optJSONObject("pageInfo")
        val total = pageInfo?.optInt("total", 0) ?: 0
        val hasNextPage = pageInfo?.optBoolean("hasNextPage", false) ?: false
        val mediaArr = pageObj.optJSONArray("media") ?: JSONArray()
        val items = ArrayList<CatalogItem>(mediaArr.length())

        for (i in 0 until mediaArr.length()) {
            val obj = mediaArr.optJSONObject(i) ?: continue
            val numericId = obj.optLong("id", 0L)
            if (numericId <= 0L) continue

            val titleObj = obj.optJSONObject("title")
            val title = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                ?: titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
                ?: "Untitled"

            val rawDesc = obj.optString("description").takeIf { it != "null" }.orEmpty()
            val cleanDesc = cleanHtmlAndEntities(rawDesc)

            val rawStatus = obj.optString("status", "")
            val status = when (rawStatus.uppercase(Locale.ROOT)) {
                "FINISHED" -> "Completed"
                "HIATUS" -> "Hiatus"
                "CANCELLED" -> "Cancelled"
                else -> "Ongoing"
            }

            val chapters = if (obj.has("chapters") && !obj.isNull("chapters")) {
                obj.optInt("chapters").takeIf { it > 0 }?.toString()
            } else {
                null
            }
            val year = obj.optJSONObject("startDate")?.let { sd ->
                if (sd.has("year") && !sd.isNull("year")) sd.optInt("year").takeIf { it > 1900 } else null
            }

            val tags = ArrayList<String>(4)
            val genresArr = obj.optJSONArray("genres")
            if (genresArr != null) {
                for (g in 0 until genresArr.length()) {
                    if (tags.size >= 4) break
                    val gName = genresArr.optString(g).takeIf { it.isNotBlank() } ?: continue
                    tags.add(gName)
                }
            }

            val coverObj = obj.optJSONObject("coverImage")
            val coverUrl = coverObj?.optString("large")?.takeIf { it.isNotBlank() && it != "null" }
                ?: coverObj?.optString("medium")?.takeIf { it.isNotBlank() && it != "null" }
            val siteUrl = obj.optString("siteUrl")
                .takeIf { it.isNotBlank() && it != "null" }
                ?: "https://anilist.co/manga/$numericId"

            items.add(
                CatalogItem(
                    id = "al_$numericId",
                    title = title,
                    description = cleanDesc,
                    coverUrl = coverUrl,
                    status = status,
                    tags = tags,
                    lastChapter = chapters,
                    year = year,
                    mangadexUrl = siteUrl,
                    source = CatalogSource.ANILIST
                )
            )
        }

        val effectiveTotal = if (hasNextPage) maxOf(total, offset + items.size + 1) else offset + items.size
        return CatalogPageResult(
            items = items,
            total = effectiveTotal,
            offset = offset,
            fromCache = fromCache
        )
    }

    private fun parseMangaUpdatesResponse(
        rawJson: String,
        offset: Int,
        fromCache: Boolean
    ): CatalogPageResult {
        val root = JSONObject(rawJson)
        val totalHits = root.optInt("total_hits", 0)
        val results = root.optJSONArray("results") ?: JSONArray()
        val items = ArrayList<CatalogItem>(results.length())

        for (i in 0 until results.length()) {
            val rec = results.optJSONObject(i)?.optJSONObject("record") ?: continue
            val seriesId = rec.optLong("series_id", 0L)
            if (seriesId <= 0L) continue

            val title = cleanHtmlAndEntities(rec.optString("title", "Untitled")).ifBlank { "Untitled" }
            val rawDesc = rec.optString("description").takeIf { it != "null" }.orEmpty()
            val cleanDesc = cleanMarkdown(cleanHtmlAndEntities(rawDesc))

            val yearStr = rec.optString("year").takeIf { it.isNotBlank() && it != "null" }
            val year = yearStr?.take(4)?.toIntOrNull()?.takeIf { it > 1900 }

            val rating = rec.optDouble("bayesian_rating", 0.0).takeIf { !it.isNaN() && it > 0.0 }
            val statusLabel = if (rating != null) {
                String.format(Locale.US, "★ %.1f", rating)
            } else {
                "Manhwa"
            }

            val tags = ArrayList<String>(4)
            val genresArr = rec.optJSONArray("genres")
            if (genresArr != null) {
                for (g in 0 until genresArr.length()) {
                    if (tags.size >= 4) break
                    val gName = genresArr.optJSONObject(g)?.optString("genre")
                        ?.takeIf { it.isNotBlank() } ?: continue
                    tags.add(gName)
                }
            }

            val imgUrlObj = rec.optJSONObject("image")?.optJSONObject("url")
            val coverUrl = imgUrlObj?.optString("original")?.takeIf { it.isNotBlank() && it != "null" }
                ?: imgUrlObj?.optString("thumb")?.takeIf { it.isNotBlank() && it != "null" }
            val seriesUrl = rec.optString("url")
                .takeIf { it.isNotBlank() && it != "null" }
                ?: "https://www.mangaupdates.com/series/$seriesId"

            items.add(
                CatalogItem(
                    id = "mu_$seriesId",
                    title = title,
                    description = cleanDesc,
                    coverUrl = coverUrl,
                    status = statusLabel,
                    tags = tags,
                    lastChapter = null,
                    year = year,
                    mangadexUrl = seriesUrl,
                    source = CatalogSource.MANGAUPDATES
                )
            )
        }

        val effectiveTotal = if (items.size >= MANGAUPDATES_PAGE_SIZE) {
            maxOf(totalHits, offset + items.size + 1)
        } else {
            offset + items.size
        }
        return CatalogPageResult(
            items = items,
            total = effectiveTotal,
            offset = offset,
            fromCache = fromCache
        )
    }

    private fun cleanHtmlAndEntities(input: String): String {
        return input
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun cleanMarkdown(input: String): String {
        return input
            .replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1")
            .replace(Regex("""[*_~`#>]+"""), "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    companion object {
        private const val API_BASE = "https://api.mangadex.org"
        private const val COVER_BASE = "https://uploads.mangadex.org/covers"
        private const val ANILIST_API_URL = "https://graphql.anilist.co"
        private const val MANGAUPDATES_SEARCH_URL = "https://api.mangaupdates.com/v1/series/search"
        private const val MANGAUPDATES_PAGE_SIZE = 25
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val USER_AGENT = "ComicJunction/${com.comicjunction.app.BuildConfig.VERSION_NAME} (Android)"
        private const val CACHE_DIR_NAME = "catalog_cache"
        private const val TAGS_CACHE_FILE = "tags_v1.json"
        private const val TAGS_TTL_MS = 7L * 24L * 60L * 60L * 1000L // 7 days
        const val PAGE_SIZE = 24

        private val PREFERRED_GENRES = listOf(
            "Action",
            "Fantasy",
            "Romance",
            "Adventure",
            "Drama",
            "Comedy",
            "Mystery",
            "Thriller"
        )

        private val ANILIST_PUBLIC_GENRES = listOf(
            "Action",
            "Fantasy",
            "Romance",
            "Adventure",
            "Drama",
            "Comedy",
            "Mystery",
            "Thriller",
            "Supernatural",
            "Sci-Fi",
            "Slice of Life",
            "Horror",
            "Sports"
        )

        private val ANILIST_PRIVATE_GENRES = listOf(
            "Action",
            "Drama",
            "Fantasy",
            "Romance",
            "Comedy",
            "Psychological",
            "Horror",
            "Mystery",
            "Supernatural",
            "Slice of Life",
            "Ecchi",
            "Hentai"
        )

        private val MANGAUPDATES_PUBLIC_GENRES = listOf(
            "Action",
            "Adventure",
            "Comedy",
            "Drama",
            "Fantasy",
            "Mystery",
            "Psychological",
            "Romance",
            "Sci-fi",
            "Slice of Life",
            "Supernatural",
            "Thriller"
        )

        private val MANGAUPDATES_PRIVATE_GENRES = listOf(
            "Action",
            "Drama",
            "Ecchi",
            "Fantasy",
            "Harem",
            "Mature",
            "Psychological",
            "Romance",
            "Smut",
            "Supernatural",
            "Yaoi",
            "Yuri"
        )

        private val PRIVATE_GENRES = setOf(
            "Action",
            "Adventure",
            "Boys' Love",
            "Comedy",
            "Crime",
            "Drama",
            "Fantasy",
            "Girls' Love",
            "Historical",
            "Horror",
            "Isekai",
            "Medical",
            "Mystery",
            "Psychological",
            "Romance",
            "Sci-Fi",
            "Slice of Life",
            "Sports",
            "Thriller",
            "Tragedy",
            "Wuxia"
        )

        private val PRIVATE_THEMES = setOf(
            "Crossdressing",
            "Delinquents",
            "Demons",
            "Genderswap",
            "Gyaru",
            "Harem",
            "Mafia",
            "Magic",
            "Martial Arts",
            "Monster Girls",
            "Monsters",
            "Office Workers",
            "Police",
            "Reincarnation",
            "Reverse Harem",
            "School Life",
            "Supernatural",
            "Time Travel",
            "Vampires",
            "Villainess"
        )
    }
}
