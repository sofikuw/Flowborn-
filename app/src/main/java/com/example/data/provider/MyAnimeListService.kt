package com.example.data.provider

import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.DiscoverSort
import com.example.domain.model.ExternalProviderIds
import com.example.domain.model.HomeFeed
import com.example.domain.model.MangaMedia
import com.example.domain.model.MangaRelation
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

@Serializable
private data class MalV2MangaDto(
    val id: Int = 0,
    val title: String = "",
    @SerialName("main_picture") val mainPicture: MalV2Picture? = null,
    @SerialName("alternative_titles") val alternativeTitles: MalV2AltTitles? = null,
    @SerialName("start_date") val startDate: String? = null,
    val synopsis: String? = null,
    val mean: Double? = null,
    val popularity: Int? = null,
    @SerialName("num_list_users") val numListUsers: Int? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val status: String? = null,
    val genres: List<MalV2Named> = emptyList(),
    @SerialName("num_volumes") val numVolumes: Int? = null,
    @SerialName("num_chapters") val numChapters: Int? = null,
    val authors: List<MalV2AuthorEdge> = emptyList(),
    @SerialName("related_manga") val relatedManga: List<MalV2RelatedManga> = emptyList(),
    val recommendations: List<MalV2RecommendationEdge> = emptyList(),
)

@Serializable
private data class MalV2Picture(val medium: String? = null, val large: String? = null)

@Serializable
private data class MalV2AltTitles(val en: String? = null, val ja: String? = null)

@Serializable
private data class MalV2Named(val name: String = "")

@Serializable
private data class MalV2AuthorEdge(val node: MalV2Person = MalV2Person(), val role: String? = null)

@Serializable
private data class MalV2Person(@SerialName("first_name") val firstName: String? = null, @SerialName("last_name") val lastName: String? = null)

@Serializable
private data class MalV2RelatedManga(
    val node: MalV2MangaDto = MalV2MangaDto(),
    @SerialName("relation_type") val relationType: String = "OTHER",
)

@Serializable
private data class MalV2RecommendationEdge(val node: MalV2MangaDto = MalV2MangaDto())

/**
 * Direct MyAnimeList website scraper (`https://myanimelist.net`) with concurrent shelf fetching.
 * Zero Jikan rate-limit bottlenecks and strictly scoped to Manga / Manhwa / Manhua / Light Novels.
 */
class MyAnimeListService(
    private val client: OkHttpClient,
    private val accessTokenProvider: () -> String? = { null },
) : MetadataProviderService {

    override val provider: ApiProvider = ApiProvider.MAL
    private val json = NetworkClient.json

    override suspend fun checkHealth(): ProviderHealthInfo = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        runCatching {
            val (_, latency) = fetchHtml("$MAL_BASE/topmanga.php?type=bypopularity", retries = 0)
            ProviderHealthInfo(
                provider = ApiProvider.MAL,
                status = if (latency >= 1800L) ProviderConnectionStatus.SLOW else ProviderConnectionStatus.ONLINE,
                latencyMs = latency,
                lastConnectedMs = System.currentTimeMillis(),
                lastCheckedMs = System.currentTimeMillis(),
            )
        }.getOrElse { err ->
            ProviderHealthInfo(
                provider = ApiProvider.MAL,
                status = ProviderConnectionStatus.OFFLINE,
                latencyMs = null,
                lastCheckedMs = now,
                lastError = err.message ?: "MyAnimeList unreachable",
            )
        }
    }

    override suspend fun getHomeFeed(): HomeFeed = withContext(Dispatchers.IO) {
        coroutineScope {
            val popularDef = async { runCatching { parseTopMangaHtml(fetchHtml("$MAL_BASE/topmanga.php?type=bypopularity").first, null).take(16) } }
            val manhwaDef = async { runCatching { parseTopMangaHtml(fetchHtml("$MAL_BASE/topmanga.php?type=manhwa").first, "KR").take(14) } }
            val novelsDef = async { runCatching { parseTopMangaHtml(fetchHtml("$MAL_BASE/topmanga.php?type=novels").first, "JP").take(14) } }
            val topRatedDef = async { runCatching { parseTopMangaHtml(fetchHtml("$MAL_BASE/topmanga.php").first, null).take(14) } }

            val popularRes = popularDef.await()
            val manhwa = manhwaDef.await().getOrDefault(emptyList())
            val novels = novelsDef.await().getOrDefault(emptyList())
            val topRated = topRatedDef.await().getOrDefault(emptyList())

            val popular = popularRes.getOrElse {
                topRated.ifEmpty { manhwa.ifEmpty { throw it } }
            }

            if (popular.isEmpty() && manhwa.isEmpty() && novels.isEmpty() && topRated.isEmpty()) {
                throw ProviderException.NetworkFailure("MyAnimeList scrape returned empty catalog")
            }

            val hero = popular.take(5).ifEmpty { topRated.take(5) }
            val newlyAdded = popular.drop(5).ifEmpty { topRated.reversed() }

            HomeFeed(
                heroItems = hero,
                trending = popular,
                manhwa = manhwa.ifEmpty { popular.filter { it.kind == MediaKind.MANHWA } },
                lightNovels = novels.ifEmpty { popular.filter { it.kind == MediaKind.LIGHT_NOVEL } },
                topRated = topRated.ifEmpty { popular.sortedByDescending { it.averageScore ?: 0 } },
                newlyAdded = newlyAdded,
                isFromCache = false,
                provider = ApiProvider.MAL,
            )
        }
    }

    override suspend fun discoverManga(
        query: String,
        kind: MediaKind,
        genre: String?,
        sort: DiscoverSort,
        page: Int,
    ): List<MangaMedia> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val genreId = genre?.takeIf { it != "All" }?.let { GENRE_ID_MAP[it] }
        val offset = ((page - 1) * 50).coerceAtLeast(0)

        // Genre browse without text query -> fast desktop seasonal-style genre scrape
        if (cleanQuery.isBlank() && genreId != null) {
            val (html, _) = fetchHtml("$MAL_BASE/manga/genre/$genreId?page=$page")
            var items = parseGenreHtml(html)
            if (kind != MediaKind.ALL) {
                items = items.filter { it.kind == kind }
            }
            return@withContext when (sort) {
                DiscoverSort.TOP_RATED -> items.sortedByDescending { it.averageScore ?: 0 }
                DiscoverSort.POPULAR, DiscoverSort.TRENDING -> items.sortedByDescending { it.favourites }
                DiscoverSort.NEWEST -> items.sortedByDescending { it.startYear ?: 0 }
            }.take(24)
        }

        // Top ranking endpoints (fastest HTML responses on MAL)
        if (cleanQuery.isBlank() && genreId == null && kind != MediaKind.MANHUA && sort != DiscoverSort.NEWEST) {
            val typeParam = when (kind) {
                MediaKind.ALL -> if (sort == DiscoverSort.TOP_RATED) "" else "type=bypopularity"
                MediaKind.MANGA -> "type=manga"
                MediaKind.MANHWA -> "type=manhwa"
                MediaKind.LIGHT_NOVEL -> "type=novels"
                MediaKind.MANHUA -> ""
            }
            val limitParam = if (offset > 0) "limit=$offset" else ""
            val queryStr = listOf(typeParam, limitParam).filter { it.isNotBlank() }.joinToString("&")
            val url = if (queryStr.isNotBlank()) "$MAL_BASE/topmanga.php?$queryStr" else "$MAL_BASE/topmanga.php"
            val countryHint = when (kind) {
                MediaKind.MANHWA -> "KR"
                MediaKind.MANHUA -> "CN"
                else -> null
            }
            val (html, _) = fetchHtml(url)
            val parsed = parseTopMangaHtml(html, countryHint)
            return@withContext if (sort == DiscoverSort.TOP_RATED && typeParam.isNotBlank()) {
                parsed.sortedByDescending { it.averageScore ?: 0 }.take(24)
            } else {
                parsed.take(24)
            }
        }

        // Direct MAL search / advanced filter HTML scrape
        val params = mutableListOf("cat=manga")
        if (cleanQuery.isNotBlank()) {
            params += "q=${URLEncoder.encode(cleanQuery, "UTF-8")}"
        }
        when (kind) {
            MediaKind.ALL -> Unit
            MediaKind.MANGA -> params += "type=1"
            MediaKind.LIGHT_NOVEL -> params += "type=2"
            MediaKind.MANHWA -> params += "type=5"
            MediaKind.MANHUA -> params += "type=6"
        }
        if (genreId != null) {
            params += "genre[]=$genreId"
        }
        params += when (sort) {
            DiscoverSort.TOP_RATED -> "o=3&w=1"
            DiscoverSort.TRENDING, DiscoverSort.POPULAR -> "o=7&w=1"
            DiscoverSort.NEWEST -> "o=2&w=1"
        }
        if (offset > 0) {
            params += "show=$offset"
        }

        val (html, _) = fetchHtml("$MAL_BASE/manga.php?${params.joinToString("&")}")
        val items = parseSearchHtml(html)
        if (kind == MediaKind.ALL) items.take(24) else items.filter { it.kind == kind }.take(24)
    }

    override suspend fun searchByTitle(query: String, limit: Int): List<MangaMedia> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(clean, "UTF-8")
        val (html, _) = fetchHtml("$MAL_BASE/manga.php?q=$enc&cat=manga")
        parseSearchHtml(html).take(limit)
    }

    override suspend fun getDetails(originalId: String): MangaMedia = withContext(Dispatchers.IO) {
        val malId = originalId.toIntOrNull() ?: error("Invalid MAL ID: $originalId")
        val token = accessTokenProvider()?.takeIf { it.isNotBlank() }
        if (token != null) {
            val oauthAttempt = runCatching {
                val url = "https://api.myanimelist.net/v2/manga/$malId?fields=$MAL_V2_DETAIL_FIELDS"
                val req = Request.Builder().url(url).get()
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer $token")
                    .build()
                val (raw, _) = ProviderHttpHelper.executeProviderRequest(client, req, maxRetries = 1)
                json.decodeFromString<MalV2MangaDto>(raw).toDomain()
            }.getOrNull()
            if (oauthAttempt != null) return@withContext oauthAttempt
        }

        val (html, _) = fetchHtml("$MAL_BASE/manga/$malId")
        parseDetailsHtml(malId, html)
    }

    private suspend fun fetchHtml(url: String, retries: Int = 1): Pair<String, Long> {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return ProviderHttpHelper.executeProviderRequest(client, req, maxRetries = retries)
    }

    internal fun parseTopMangaHtml(html: String, countryHint: String?): List<MangaMedia> {
        val rows = html.split("""<tr class="ranking-list">""").drop(1)
        if (rows.isEmpty()) return emptyList()

        return rows.mapIndexedNotNull { idx, rawRow ->
            val row = rawRow.substringBefore("</tr>")
            val linkMatch = TOP_LINK_REGEX.find(row) ?: return@mapIndexedNotNull null
            val malId = linkMatch.groupValues[1].toIntOrNull() ?: return@mapIndexedNotNull null
            val title = decodeHtml(linkMatch.groupValues[2]).trim()
            if (title.isBlank()) return@mapIndexedNotNull null

            val rawImg = DATA_SRC_REGEX.find(row)?.groupValues?.getOrNull(1)
                ?: SRC_IMG_REGEX.find(row)?.groupValues?.getOrNull(1).orEmpty()
            val fullImg = upgradeMalImageUrl(rawImg)

            val infoBlock = INFO_BLOCK_REGEX.find(row)?.groupValues?.getOrNull(1).orEmpty()
            val cleanInfo = decodeHtml(TAG_REGEX.replace(infoBlock, "\n"))
            val typeLine = cleanInfo.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            val (fmt, origin) = inferFormatAndOrigin(typeLine, countryHint)
            val volCount = Regex("""\((\d+)\s*vols?\)""", RegexOption.IGNORE_CASE)
                .find(typeLine)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val chapCount = Regex("""\((\d+)\s*chs?\)""", RegexOption.IGNORE_CASE)
                .find(typeLine)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val startYear = Regex("""\b(19|20)\d{2}\b""").find(cleanInfo)?.value?.toIntOrNull()
            val members = Regex("""([\d,]+)\s+members""", RegexOption.IGNORE_CASE)
                .find(cleanInfo)?.groupValues?.getOrNull(1)?.replace(",", "")?.toIntOrNull() ?: 0
            val scoreVal = SCORE_LABEL_REGEX.find(row)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

            MediaDataNormalizer.normalize(
                MangaMedia(
                    id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, malId.toString()),
                    titleRomaji = title,
                    titleEnglish = title,
                    coverLarge = fullImg,
                    coverExtraLarge = fullImg,
                    format = fmt,
                    countryOfOrigin = origin,
                    status = if (cleanInfo.contains("- \n") || cleanInfo.contains(" - ")) "RELEASING" else "FINISHED",
                    chapters = chapCount,
                    volumes = volCount,
                    averageScore = scoreVal?.times(10)?.toInt(),
                    popularity = idx + 1,
                    favourites = members,
                    startYear = startYear,
                    siteUrl = "$MAL_BASE/manga/$malId",
                    provider = ApiProvider.MAL,
                    originalId = malId.toString(),
                    externalIds = ExternalProviderIds(malId = malId),
                )
            )
        }
    }

    internal fun parseSearchHtml(html: String): List<MangaMedia> {
        val listSection = html.substringAfter("js-categories-seasonal", html)
            .substringBefore("""<div class="spaceit ac">""")
        val rows = listSection.split("<tr>").drop(1)
        val out = mutableListOf<MangaMedia>()

        for (rawRow in rows) {
            val row = rawRow.substringBefore("</tr>")
            if (!row.contains("/manga/")) continue
            val linkMatch = SEARCH_TITLE_LINK_REGEX.find(row) ?: TOP_LINK_REGEX.find(row) ?: continue
            val malId = linkMatch.groupValues[1].toIntOrNull() ?: continue
            val title = decodeHtml(TAG_REGEX.replace(linkMatch.groupValues[2], "")).trim()
            if (title.isBlank()) continue

            val rawImg = DATA_SRC_REGEX.find(row)?.groupValues?.getOrNull(1)
                ?: SRC_IMG_REGEX.find(row)?.groupValues?.getOrNull(1).orEmpty()
            val fullImg = upgradeMalImageUrl(rawImg)

            val snippetRaw = SEARCH_SNIPPET_REGEX.find(row)?.groupValues?.getOrNull(1).orEmpty()
            val synopsis = decodeHtml(TAG_REGEX.replace(snippetRaw, " "))
                .replace("read more.", "", ignoreCase = true)
                .replace(Regex("""\s+"""), " ")
                .trim()

            // Trailing <td> cells inside search row hold: [type, vols, score, (optional members)]
            val cells = TD_CELL_REGEX.findAll(row).map {
                decodeHtml(TAG_REGEX.replace(it.groupValues[1], "")).trim()
            }.toList()
            val typeCell = cells.firstOrNull {
                it.equals("Manga", true) || it.equals("Manhwa", true) ||
                    it.equals("Manhua", true) || it.equals("Light Novel", true) ||
                    it.equals("Novel", true) || it.equals("One-shot", true) ||
                    it.equals("Doujinshi", true)
            }.orEmpty()
            val (fmt, origin) = inferFormatAndOrigin(typeCell, null)

            val typeIdx = cells.indexOf(typeCell)
            val volText = if (typeIdx >= 0) cells.getOrNull(typeIdx + 1).orEmpty() else ""
            val scoreText = if (typeIdx >= 0) cells.getOrNull(typeIdx + 2).orEmpty() else ""
            val volumes = volText.toIntOrNull()?.takeIf { it > 0 }
            val scoreVal = scoreText.toDoubleOrNull()

            out += MediaDataNormalizer.normalize(
                MangaMedia(
                    id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, malId.toString()),
                    titleRomaji = title,
                    titleEnglish = title,
                    coverLarge = fullImg,
                    coverExtraLarge = fullImg,
                    description = synopsis,
                    format = fmt,
                    countryOfOrigin = origin,
                    volumes = volumes,
                    averageScore = scoreVal?.times(10)?.toInt(),
                    siteUrl = "$MAL_BASE/manga/$malId",
                    provider = ApiProvider.MAL,
                    originalId = malId.toString(),
                    externalIds = ExternalProviderIds(malId = malId),
                )
            )
        }
        return out
    }

    internal fun parseGenreHtml(html: String): List<MangaMedia> {
        val blocks = html.split("""<div class="seasonal-anime js-seasonal-anime"""").drop(1)
        if (blocks.isEmpty()) return parseSearchHtml(html)

        return blocks.mapIndexedNotNull { idx, rawBlock ->
            val linkMatch = GENRE_TITLE_LINK_REGEX.find(rawBlock) ?: return@mapIndexedNotNull null
            val malId = linkMatch.groupValues[1].toIntOrNull() ?: return@mapIndexedNotNull null
            val title = decodeHtml(TAG_REGEX.replace(linkMatch.groupValues[2], "")).trim()
            if (title.isBlank()) return@mapIndexedNotNull null

            val rawImg = DATA_SRC_REGEX.find(rawBlock)?.groupValues?.getOrNull(1)
                ?: SRC_IMG_REGEX.find(rawBlock)?.groupValues?.getOrNull(1).orEmpty()
            val fullImg = upgradeMalImageUrl(rawImg)

            val infoSpan = Regex("""<span class="item">([^<]*(?:Manga|Manhwa|Manhua|Light Novel|Novel|One-shot)[^<]*)</span>""", RegexOption.IGNORE_CASE)
                .find(rawBlock)?.groupValues?.getOrNull(1).orEmpty()
            val (fmt, origin) = inferFormatAndOrigin(infoSpan, null)
            val startYear = Regex("""\b(19|20)\d{2}\b""").find(infoSpan)?.value?.toIntOrNull()

            val genres = Regex("""<span class="genre">\s*<a [^>]*>([^<]+)</a>""", RegexOption.IGNORE_CASE)
                .findAll(rawBlock).map { decodeHtml(it.groupValues[1]).trim() }.toList()
            val synopsis = Regex("""<p class="preline">([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
                .find(rawBlock)?.groupValues?.getOrNull(1)
                ?.let { decodeHtml(TAG_REGEX.replace(it, " ")).trim() }
                .orEmpty()
            val scoreVal = Regex("""<div class="score[^"]*"[^>]*title="Score">\s*([0-9.]+)""", RegexOption.IGNORE_CASE)
                .find(rawBlock)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val volCount = Regex("""class="volume[^"]*">(\d+)<""", RegexOption.IGNORE_CASE)
                .find(rawBlock)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val chapCount = Regex("""class="chapter[^"]*">(\d+)<""", RegexOption.IGNORE_CASE)
                .find(rawBlock)?.groupValues?.getOrNull(1)?.toIntOrNull()

            val statusText = Regex("""class="item\s+(?:publishing|finished)"[^>]*>([^<]+)<""", RegexOption.IGNORE_CASE)
                .find(rawBlock)?.groupValues?.getOrNull(1).orEmpty()

            MediaDataNormalizer.normalize(
                MangaMedia(
                    id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, malId.toString()),
                    titleRomaji = title,
                    titleEnglish = title,
                    coverLarge = fullImg,
                    coverExtraLarge = fullImg,
                    description = synopsis,
                    format = fmt,
                    countryOfOrigin = origin,
                    status = when {
                        statusText.contains("Publishing", true) -> "RELEASING"
                        statusText.contains("Hiatus", true) -> "HIATUS"
                        else -> "FINISHED"
                    },
                    chapters = chapCount,
                    volumes = volCount,
                    averageScore = scoreVal?.times(10)?.toInt(),
                    popularity = idx + 1,
                    startYear = startYear,
                    genres = genres,
                    siteUrl = "$MAL_BASE/manga/$malId",
                    provider = ApiProvider.MAL,
                    originalId = malId.toString(),
                    externalIds = ExternalProviderIds(malId = malId),
                )
            )
        }
    }

    internal fun parseDetailsHtml(malId: Int, html: String): MangaMedia {
        val rawTitle = DETAIL_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let { decodeHtml(TAG_REGEX.replace(it, "")).trim() }
            ?: Regex("""<meta property="og:title" content="([^"]+)"""").find(html)?.groupValues?.getOrNull(1)
                ?.let { decodeHtml(it).substringBefore(" | ").trim() }
            ?: error("MAL manga not found")

        val englishTitle = extractSidebarLabel(html, "English:") ?: rawTitle
        val nativeTitle = extractSidebarLabel(html, "Japanese:").orEmpty()

        val rawCover = DETAIL_IMG_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: Regex("""<meta property="og:image" content="([^"]+)"""").find(html)?.groupValues?.getOrNull(1).orEmpty()
        val fullCover = upgradeMalImageUrl(rawCover)

        val synopsisRaw = Regex("""<span itemprop="description">([\s\S]*?)</span>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1).orEmpty()
        val synopsis = decodeHtml(
            TAG_REGEX.replace(synopsisRaw.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n"), "")
        ).replace(Regex("""\n{3,}"""), "\n\n").trim()

        val typeText = extractSidebarLabel(html, "Type:").orEmpty()
        val (fmt, origin) = inferFormatAndOrigin(typeText, null)

        val vols = extractSidebarLabel(html, "Volumes:")?.replace(",", "")?.toIntOrNull()
        val chaps = extractSidebarLabel(html, "Chapters:")?.replace(",", "")?.toIntOrNull()
        val statusText = extractSidebarLabel(html, "Status:").orEmpty()
        val publishedText = extractSidebarLabel(html, "Published:").orEmpty()
        val startYear = Regex("""\b(19|20)\d{2}\b""").find(publishedText)?.value?.toIntOrNull()

        val scoreVal = Regex("""itemprop="ratingValue"[^>]*>([0-9.]+)<""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val popularity = extractSidebarLabel(html, "Popularity:")?.removePrefix("#")?.replace(",", "")?.toIntOrNull() ?: 0
        val members = extractSidebarLabel(html, "Members:")?.replace(",", "")?.toIntOrNull() ?: 0

        val genres = Regex("""<span itemprop="genre"[^>]*>([^<]+)</span>""", RegexOption.IGNORE_CASE)
            .findAll(html).map { decodeHtml(it.groupValues[1]).trim() }.distinct().toList()

        val authorsRaw = extractSidebarBlock(html, "Authors:")
        val parsedAuthors = if (authorsRaw != null) {
            Regex("""<a href="[^"]*/people/[^"]*">([^<]+)</a>(?:\s*\(([^)]+)\))?""")
                .findAll(authorsRaw)
                .map { m ->
                    val name = decodeHtml(m.groupValues[1]).trim()
                    val role = decodeHtml(m.groupValues[2]).trim()
                    if (role.isNotBlank()) "$name ($role)" else name
                }.toList()
        } else emptyList()

        // Related Entries: STRICTLY `/manga/` URLs — zero anime entries ever!
        val relSection = html.substringAfter("""<div class="related-entries">""", "")
            .substringBefore("""<h2""", "")
        val mappedRelations = if (relSection.isNotBlank()) {
            relSection.split("""<div class="entry borderClass""").drop(1).mapNotNull { entryHtml ->
                // Explicitly exclude any /anime/ links
                val mangaHref = Regex("""href="https://myanimelist\.net/manga/(\d+)/[^"]*"""")
                    .find(entryHtml) ?: return@mapNotNull null
                val relId = mangaHref.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val relTitle = Regex("""<div class="title">[\s\S]*?<a[^>]*>([\s\S]*?)</a>""")
                    .find(entryHtml)?.groupValues?.getOrNull(1)
                    ?.let { decodeHtml(TAG_REGEX.replace(it, "")).trim() }
                    .orEmpty()
                    .ifBlank { "Related Manga" }
                val relLabel = Regex("""<div class="relation">([\s\S]*?)</div>""")
                    .find(entryHtml)?.groupValues?.getOrNull(1)
                    ?.let { decodeHtml(TAG_REGEX.replace(it, "")).trim() }
                    .orEmpty()
                val relImg = upgradeMalImageUrl(
                    DATA_SRC_REGEX.find(entryHtml)?.groupValues?.getOrNull(1)
                        ?: SRC_IMG_REGEX.find(entryHtml)?.groupValues?.getOrNull(1).orEmpty()
                )
                val relType = when {
                    relLabel.contains("Sequel", true) -> "SEQUEL"
                    relLabel.contains("Prequel", true) -> "PREQUEL"
                    relLabel.contains("Spin-Off", true) -> "SPIN_OFF"
                    relLabel.contains("Side Story", true) -> "SIDE_STORY"
                    relLabel.contains("Alternative", true) -> "ALTERNATIVE"
                    relLabel.contains("Adaptation", true) -> "ADAPTATION"
                    else -> "OTHER"
                }
                MangaRelation(
                    id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, relId.toString()),
                    title = relTitle,
                    coverUrl = relImg,
                    kind = MediaKind.fromApi(
                        if (relLabel.contains("Novel", true)) "NOVEL" else "MANGA",
                        "JP",
                    ),
                    relationType = relType,
                )
            }
        } else emptyList()

        // Recommendations slider
        val recsSection = html.substringAfter("""id="manga_recommendations"""", "")
            .substringBefore("""<div class="clearfix""", "")
        val mappedRecs = if (recsSection.isNotBlank()) {
            Regex("""<a href="https://myanimelist\.net/manga/(\d+)/[^"]*"[\s\S]*?<img[^>]*data-src="([^"]+)"[\s\S]*?<span class="title[^"]*">([^<]+)</span>""")
                .findAll(recsSection)
                .mapNotNull { m ->
                    val recId = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                    val recImg = upgradeMalImageUrl(m.groupValues[2])
                    val recTitle = decodeHtml(m.groupValues[3]).trim()
                    if (recTitle.isBlank()) return@mapNotNull null
                    MediaDataNormalizer.normalize(
                        MangaMedia(
                            id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, recId.toString()),
                            titleRomaji = recTitle,
                            titleEnglish = recTitle,
                            coverLarge = recImg,
                            coverExtraLarge = recImg,
                            format = "MANGA",
                            countryOfOrigin = "JP",
                            siteUrl = "$MAL_BASE/manga/$recId",
                            provider = ApiProvider.MAL,
                            originalId = recId.toString(),
                            externalIds = ExternalProviderIds(malId = recId),
                        )
                    )
                }.toList()
        } else emptyList()

        return MediaDataNormalizer.normalize(
            MangaMedia(
                id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, malId.toString()),
                titleRomaji = rawTitle,
                titleEnglish = englishTitle,
                titleNative = nativeTitle,
                coverLarge = fullCover,
                coverExtraLarge = fullCover,
                description = synopsis,
                format = fmt,
                countryOfOrigin = origin,
                status = when {
                    statusText.contains("Publishing", true) -> "RELEASING"
                    statusText.contains("Hiatus", true) -> "HIATUS"
                    statusText.contains("Not yet", true) -> "NOT_YET_RELEASED"
                    else -> "FINISHED"
                },
                chapters = chaps,
                volumes = vols,
                averageScore = scoreVal?.times(10)?.toInt(),
                popularity = popularity,
                favourites = members,
                startYear = startYear,
                genres = genres,
                authors = parsedAuthors,
                artists = parsedAuthors.filter { it.contains("Art", true) }.ifEmpty { parsedAuthors },
                relations = mappedRelations,
                recommendations = mappedRecs,
                siteUrl = "$MAL_BASE/manga/$malId",
                provider = ApiProvider.MAL,
                originalId = malId.toString(),
                externalIds = ExternalProviderIds(malId = malId),
            )
        )
    }

    private fun extractSidebarBlock(html: String, label: String): String? {
        val regex = Regex("""<span class="dark_text">${Regex.escape(label)}</span>([\s\S]*?)</div>""")
        return regex.find(html)?.groupValues?.getOrNull(1)
    }

    private fun extractSidebarLabel(html: String, label: String): String? {
        val block = extractSidebarBlock(html, label) ?: return null
        return decodeHtml(TAG_REGEX.replace(block, " ")).replace(Regex("""\s+"""), " ").trim().takeIf { it.isNotBlank() }
    }

    private fun inferFormatAndOrigin(typeText: String, countryHint: String?): Pair<String, String> {
        val lower = typeText.lowercase()
        val fmt = when {
            lower.contains("light novel") || lower.contains("novel") -> "NOVEL"
            lower.contains("one-shot") || lower.contains("oneshot") -> "ONE_SHOT"
            else -> "MANGA"
        }
        val origin = countryHint ?: when {
            lower.contains("manhwa") -> "KR"
            lower.contains("manhua") -> "CN"
            else -> "JP"
        }
        return fmt to origin
    }

    private fun MalV2MangaDto.toDomain(): MangaMedia? {
        if (id <= 0) return null
        val fmt = when (mediaType?.lowercase()) {
            "light_novel", "novel" -> "NOVEL"
            "one_shot" -> "ONE_SHOT"
            else -> "MANGA"
        }
        val origin = when (mediaType?.lowercase()) {
            "manhwa" -> "KR"
            "manhua" -> "CN"
            else -> "JP"
        }
        val mappedAuthors = authors.mapNotNull { edge ->
            val fullName = listOfNotNull(edge.node.firstName, edge.node.lastName)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            if (fullName.isBlank()) return@mapNotNull null
            val role = edge.role.orEmpty()
            if (role.isNotBlank()) "$fullName ($role)" else fullName
        }
        val mappedRelations = relatedManga.mapNotNull { rel ->
            val targetId = rel.node.id
            if (targetId <= 0) return@mapNotNull null
            MangaRelation(
                id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, targetId.toString()),
                title = rel.node.title.ifBlank { "Related Entry" },
                coverUrl = rel.node.mainPicture?.large ?: rel.node.mainPicture?.medium.orEmpty(),
                kind = MediaKind.fromApi(fmt, origin),
                relationType = rel.relationType.uppercase(),
            )
        }
        return MediaDataNormalizer.normalize(
            MangaMedia(
                id = MediaDataNormalizer.computeAppMediaId(ApiProvider.MAL, id.toString()),
                titleRomaji = title,
                titleEnglish = alternativeTitles?.en.orEmpty(),
                titleNative = alternativeTitles?.ja.orEmpty(),
                coverLarge = mainPicture?.medium.orEmpty(),
                coverExtraLarge = mainPicture?.large ?: mainPicture?.medium.orEmpty(),
                description = synopsis.orEmpty(),
                format = fmt,
                countryOfOrigin = origin,
                status = when (status?.lowercase()) {
                    "currently_publishing" -> "RELEASING"
                    "finished" -> "FINISHED"
                    "on_hiatus" -> "HIATUS"
                    "not_yet_published" -> "NOT_YET_RELEASED"
                    else -> "FINISHED"
                },
                chapters = numChapters?.takeIf { it > 0 },
                volumes = numVolumes?.takeIf { it > 0 },
                averageScore = mean?.times(10)?.toInt(),
                popularity = popularity ?: 0,
                favourites = numListUsers ?: 0,
                startYear = startDate?.take(4)?.toIntOrNull(),
                genres = genres.map { it.name },
                authors = mappedAuthors,
                artists = mappedAuthors,
                relations = mappedRelations,
                recommendations = recommendations.mapNotNull { it.node.toDomain() },
                siteUrl = "$MAL_BASE/manga/$id",
                provider = ApiProvider.MAL,
                originalId = id.toString(),
                externalIds = ExternalProviderIds(malId = id),
            )
        )
    }

    internal fun upgradeMalImageUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.contains("spacer.gif")) return ""
        val upgraded = trimmed
            .replace(Regex("""/r/\d+x\d+"""), "")
            .replace(Regex("""\?s=[^"'\s]+$"""), "")
        return if (upgraded.contains("/images/")) upgraded else trimmed
    }

    private fun decodeHtml(input: String): String {
        var text = input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        text = Regex("""&#(\d+);""").replace(text) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
        }
        text = Regex("""&#x([0-9a-fA-F]+);""").replace(text) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: ""
        }
        return text
    }

    companion object {
        private const val MAL_BASE = "https://myanimelist.net"
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val MAL_V2_DETAIL_FIELDS =
            "id,title,main_picture,alternative_titles,start_date,synopsis,mean,popularity,num_list_users,media_type,status,genres,num_volumes,num_chapters,authors{first_name,last_name},related_manga,recommendations"

        private val TAG_REGEX = Regex("""<[^>]+>""")
        private val DATA_SRC_REGEX = Regex("""data-src="([^"]+)"""")
        private val SRC_IMG_REGEX = Regex("""<img[^>]*\ssrc="([^"]+)"""")
        private val DETAIL_TITLE_REGEX = Regex("""<span[^>]*itemprop="name"[^>]*>([\s\S]*?)</span>|<h1[^>]*class="title-name[^"]*"[^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE)
        private val DETAIL_IMG_REGEX = Regex("""<img[^>]*itemprop="image"[^>]*(?:data-src|src)="([^"]+)"|<img[^>]*(?:data-src|src)="([^"]+)"[^>]*itemprop="image"""", RegexOption.IGNORE_CASE)
        private val TOP_LINK_REGEX = Regex("""<h3 class="manga_h3"[^>]*>\s*<a[^>]*href="https://myanimelist\.net/manga/(\d+)/[^"]*"[^>]*>([^<]+)</a>""", RegexOption.IGNORE_CASE)
        private val SEARCH_TITLE_LINK_REGEX = Regex("""<a\s+[^>]*class="[^"]*hoverinfo_trigger\s+fw-b[^"]*"[^>]*href="https://myanimelist\.net/manga/(\d+)/[^"]*"[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        private val GENRE_TITLE_LINK_REGEX = Regex("""<h2 class="h2_manga_title"[^>]*>\s*<a[^>]*href="https://myanimelist\.net/manga/(\d+)/[^"]*"[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        private val INFO_BLOCK_REGEX = Regex("""<div class="information[^"]*">([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
        private val SCORE_LABEL_REGEX = Regex("""<span class="text on score-label[^"]*">([0-9.]+)</span>""", RegexOption.IGNORE_CASE)
        private val SEARCH_SNIPPET_REGEX = Regex("""<div class="pt4">([\s\S]*?)(?:<a|</div>)""", RegexOption.IGNORE_CASE)
        private val TD_CELL_REGEX = Regex("""<td[^>]*>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)

        private val GENRE_ID_MAP = mapOf(
            "Action" to 1,
            "Adventure" to 2,
            "Comedy" to 4,
            "Drama" to 8,
            "Fantasy" to 10,
            "Horror" to 14,
            "Mystery" to 7,
            "Psychological" to 40,
            "Romance" to 22,
            "Sci-Fi" to 24,
            "Slice of Life" to 36,
            "Supernatural" to 37,
            "Thriller" to 45,
        )
    }
}
