package com.example.data.remote

import com.example.domain.model.ChapterInfo
import com.example.domain.model.ChapterPagesResult
import com.example.domain.model.MangaMatchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

@Serializable
private data class MdMangaListResponse(
    val data: List<MdMangaDto> = emptyList(),
)

@Serializable
private data class MdMangaDto(
    val id: String = "",
    val attributes: MdMangaAttributes? = null,
)

@Serializable
private data class MdMangaAttributes(
    val title: Map<String, String> = emptyMap(),
    val altTitles: List<Map<String, String>> = emptyList(),
)

@Serializable
private data class MdFeedResponse(
    val data: List<MdChapterDto> = emptyList(),
)

@Serializable
private data class MdChapterDto(
    val id: String = "",
    val attributes: MdChapterAttributes? = null,
    val relationships: List<MdRelationshipDto> = emptyList(),
)

@Serializable
private data class MdChapterAttributes(
    val volume: String? = null,
    val chapter: String? = null,
    val title: String? = null,
    val translatedLanguage: String? = null,
    val externalUrl: String? = null,
    val publishAt: String? = null,
    val pages: Int = 0,
)

@Serializable
private data class MdRelationshipDto(
    val id: String = "",
    val type: String = "",
    val attributes: MdRelationshipAttributes? = null,
)

@Serializable
private data class MdRelationshipAttributes(
    val name: String? = null,
)

@Serializable
private data class MdAtHomeResponse(
    val baseUrl: String = "",
    val chapter: MdAtHomeChapter? = null,
)

@Serializable
private data class MdAtHomeChapter(
    val hash: String = "",
    val data: List<String> = emptyList(),
    @SerialName("dataSaver") val dataSaver: List<String> = emptyList(),
)

class MangaDexRepository(private val client: OkHttpClient) {
    private val json = NetworkClient.json
    private val matchCache = ConcurrentHashMap<String, MangaMatchResult>()
    private val pagesCache = ConcurrentHashMap<String, Pair<List<String>, Long>>()
    private val atHomeTtlMs = 8L * 60L * 1000L

    suspend fun findMangaAndChapters(
        title: String,
        altTitle: String? = null,
        language: String = "en",
        forceRefresh: Boolean = false,
    ): MangaMatchResult? = withContext(Dispatchers.IO) {
        val cacheKey = "${title.lowercase()}_${altTitle.orEmpty().lowercase()}_$language"
        if (!forceRefresh) {
            matchCache[cacheKey]?.let { return@withContext it }
        }

        val candidates = buildList {
            if (title.isNotBlank()) add(title.trim())
            if (!altTitle.isNullOrBlank() && !altTitle.equals(title, ignoreCase = true)) {
                add(altTitle.trim())
            }
            val sanitized = title
                .replace(Regex("[:;!?()\\[\\]]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (sanitized.isNotBlank() && !sanitized.equals(title, ignoreCase = true)) {
                add(sanitized)
            }
        }

        for (candidate in candidates) {
            val mangaMatches = runCatching {
                searchBestMangaCandidates(candidate, listOfNotNull(title, altTitle))
            }.getOrDefault(emptyList())

            for ((mangaId, matchedName) in mangaMatches) {
                val chapters = runCatching {
                    fetchReadableChapters(mangaId, language)
                }.getOrDefault(emptyList())
                if (chapters.isNotEmpty()) {
                    val result = MangaMatchResult(
                        sourceId = "mangadex",
                        sourceMangaId = mangaId,
                        matchedTitle = matchedName,
                        chapters = chapters,
                    )
                    matchCache[cacheKey] = result
                    return@withContext result
                }
            }
        }
        null
    }

    suspend fun getChapterPages(
        chapterId: String,
        dataSaver: Boolean = true,
    ): ChapterPagesResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cacheKey = "${chapterId}_$dataSaver"
        pagesCache[cacheKey]?.let { (urls, ts) ->
            if ((now - ts) < atHomeTtlMs && urls.isNotEmpty()) {
                return@withContext ChapterPagesResult(chapterId = chapterId, pageUrls = urls)
            }
        }

        val urls = runCatching {
            fetchAtHomePages(chapterId, dataSaver, forcePort443 = false)
        }.getOrElse {
            // Fallback with forcePort443=true if default node failed
            fetchAtHomePages(chapterId, dataSaver = false, forcePort443 = true)
        }

        if (urls.isNotEmpty()) {
            pagesCache[cacheKey] = urls to now
        }
        ChapterPagesResult(chapterId = chapterId, pageUrls = urls)
    }

    private suspend fun fetchAtHomePages(
        chapterId: String,
        dataSaver: Boolean,
        forcePort443: Boolean,
    ): List<String> {
        val portParam = if (forcePort443) "?forcePort443=true" else ""
        val req = Request.Builder()
            .url("https://api.mangadex.org/at-home/server/$chapterId$portParam")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()

        val raw = client.executeWithRetry(req, maxAttempts = 3)
        val res = json.decodeFromString<MdAtHomeResponse>(raw)
        val ch = res.chapter ?: return emptyList()
        if (res.baseUrl.isBlank() || ch.hash.isBlank()) return emptyList()

        val useSaver = dataSaver && ch.dataSaver.isNotEmpty()
        val files = if (useSaver) ch.dataSaver else ch.data
        val qualityPath = if (useSaver) "data-saver" else "data"
        return files.map { file -> "${res.baseUrl.trimEnd('/')}/$qualityPath/${ch.hash}/$file" }
    }

    private suspend fun searchBestMangaCandidates(
        query: String,
        targetTitles: List<String>,
    ): List<Pair<String, String>> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.mangadex.org/manga?title=$encoded&limit=12" +
            "&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica" +
            "&order[relevance]=desc"
        val req = Request.Builder().url(url).get().build()
        val raw = client.executeWithRetry(req, maxAttempts = 2)
        val res = json.decodeFromString<MdMangaListResponse>(raw)

        val normalizedTargets = targetTitles.map { normalizeTitle(it) }.filter { it.isNotBlank() }

        return res.data.mapNotNull { dto ->
            if (dto.id.isBlank()) return@mapNotNull null
            val primaryTitles = dto.attributes?.title?.values.orEmpty()
            val altTitles = dto.attributes?.altTitles.orEmpty().flatMap { it.values }
            val allCandidateTitles = (primaryTitles + altTitles).filter { it.isNotBlank() }

            val displayTitle = dto.attributes?.title?.get("en")
                ?: dto.attributes?.title?.values?.firstOrNull()
                ?: query

            val score = scoreMatch(allCandidateTitles, normalizedTargets)
            Triple(dto.id, displayTitle, score)
        }
            .sortedByDescending { it.third }
            .take(5)
            .map { it.first to it.second }
    }

    private fun scoreMatch(candidateTitles: List<String>, targets: List<String>): Int {
        var best = 0
        for (raw in candidateTitles) {
            val norm = normalizeTitle(raw)
            if (norm.isBlank()) continue
            for (target in targets) {
                val score = when {
                    norm == target -> 1000
                    norm.startsWith(target) || target.startsWith(norm) -> 600 - kotlin.math.abs(norm.length - target.length)
                    else -> {
                        val tWords = target.split(' ').filter { it.length > 1 }.toSet()
                        val cWords = norm.split(' ').filter { it.length > 1 }.toSet()
                        val overlap = tWords.intersect(cWords).size
                        val extra = (cWords - tWords).size
                        overlap * 100 - extra * 20
                    }
                }
                if (score > best) best = score
            }
        }
        return best
    }

    private fun normalizeTitle(s: String): String =
        s.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private suspend fun fetchReadableChapters(mangaId: String, language: String): List<ChapterInfo> {
        val url = "https://api.mangadex.org/manga/$mangaId/feed" +
            "?translatedLanguage[]=$language" +
            "&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica" +
            "&includes[]=scanlation_group" +
            "&includeExternalUrl=0" +
            "&order[chapter]=desc&limit=500"
        val req = Request.Builder().url(url).get().build()
        val raw = client.executeWithRetry(req, maxAttempts = 2)
        val res = json.decodeFromString<MdFeedResponse>(raw)

        val mapped = res.data.mapNotNull { dto ->
            val attr = dto.attributes ?: return@mapNotNull null
            if (!attr.externalUrl.isNullOrBlank() || attr.pages <= 0) return@mapNotNull null

            val group = dto.relationships.firstOrNull { it.type == "scanlation_group" }?.attributes?.name
            ChapterInfo(
                id = dto.id,
                url = dto.id,
                title = attr.title.orEmpty().trim(),
                chapterNumber = attr.chapter,
                volumeNumber = attr.volume,
                scanlationGroup = group,
                language = attr.translatedLanguage ?: language,
                pagesCount = attr.pages,
                publishedAt = attr.publishAt?.take(10),
                externalUrl = null,
                sourceId = "mangadex",
            )
        }

        return mapped
            .groupBy { it.chapterNumber ?: it.id }
            .values
            .map { group -> group.maxByOrNull { it.pagesCount } ?: group.first() }
            .sortedByDescending { it.chapterNumber?.toFloatOrNull() ?: -1f }
    }
}
