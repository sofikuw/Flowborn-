package com.example.data.remote

import com.example.domain.model.ChapterInfo
import com.example.domain.model.ChapterPagesResult
import com.example.domain.model.MangaMatchResult
import com.example.domain.model.MediaKind
import com.example.domain.model.ReaderContentType
import com.example.domain.model.SourceExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

class MultiSourceMangaRepository(
    private val client: OkHttpClient,
    private val mangaDexRepository: MangaDexRepository,
) {
    private val extractors = LightNovelAndMirrorExtractors(client)
    private val matchCache = ConcurrentHashMap<String, MangaMatchResult>()
    private val pagesCache = ConcurrentHashMap<String, Pair<ChapterPagesResult, Long>>()
    private val pagesTtlMs = 15L * 60L * 1000L

    val nativeSources: List<SourceExtension> = listOf(
        SourceExtension(
            id = SOURCE_MANGADEX,
            name = "MangaDex",
            subtitle = "Primary visual reader • High-res & Data Saver pages",
            supportedKinds = listOf(MediaKind.MANGA, MediaKind.MANHWA, MediaKind.MANHUA),
            language = "Multi (EN)",
            isEnabled = true,
            baseUrl = "https://api.mangadex.org/ping",
            rank = 1,
            tags = listOf("Native Reader", "API"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_WEEBCENTRAL,
            name = "WeebCentral",
            subtitle = "High-speed mirror • Manga, Manhwa & Manhua pages",
            supportedKinds = listOf(MediaKind.MANGA, MediaKind.MANHWA, MediaKind.MANHUA),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://weebcentral.com",
            rank = 2,
            tags = listOf("Native Reader", "HQ", "Fast"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_MANGAPILL,
            name = "MangaPill",
            subtitle = "Fast visual mirror • Wide Manga & Manhwa archive",
            supportedKinds = listOf(MediaKind.MANGA, MediaKind.MANHWA, MediaKind.MANHUA),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://mangapill.com",
            rank = 3,
            tags = listOf("Native Reader", "Fast"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_ASURA,
            name = "AsuraScans",
            subtitle = "Action Manhwa & Manhua specialist • Clean long-strip pages",
            supportedKinds = listOf(MediaKind.MANHWA, MediaKind.MANHUA, MediaKind.MANGA),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://asuracomic.net",
            rank = 4,
            tags = listOf("Native Reader", "Manhwa"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_BATO,
            name = "Bato.to",
            subtitle = "Multi-language & English Manga / Manhwa mirror",
            supportedKinds = listOf(MediaKind.MANGA, MediaKind.MANHWA, MediaKind.MANHUA),
            language = "Multi (EN)",
            isEnabled = true,
            baseUrl = "https://bato.to",
            rank = 5,
            tags = listOf("Native Reader", "Mirror"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_MANGAKATANA,
            name = "MangaKatana",
            subtitle = "Clean scans & long-running series",
            supportedKinds = listOf(MediaKind.MANGA, MediaKind.MANHWA, MediaKind.MANHUA),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://mangakatana.com",
            rank = 6,
            tags = listOf("Native Reader", "Mirror"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_MANHWATOP,
            name = "Manhwatop",
            subtitle = "Vertical Manhwa & Manhua webtoon strips",
            supportedKinds = listOf(MediaKind.MANHWA, MediaKind.MANHUA, MediaKind.MANGA),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://manhwatop.com",
            rank = 7,
            tags = listOf("Native Reader", "Manhwa"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_DYNASTY,
            name = "Dynasty Reader",
            subtitle = "High-quality Manga scanlations",
            supportedKinds = listOf(MediaKind.MANGA),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://dynasty-scans.com",
            rank = 8,
            tags = listOf("Native Reader", "Scanlation"),
            fromEverythingMoe = false,
        ),
        // Light Novel In-App Extractors
        SourceExtension(
            id = SOURCE_NOVELBIN,
            name = "NovelBin",
            subtitle = "Primary Light Novel & Web Novel prose reader",
            supportedKinds = listOf(MediaKind.LIGHT_NOVEL),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://novelbin.com",
            rank = 9,
            tags = listOf("Native Novel", "LN", "Fast"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_FREEWEBNOVEL,
            name = "FreeWebNovel",
            subtitle = "Full Light Novel & Web Novel chapters in-app",
            supportedKinds = listOf(MediaKind.LIGHT_NOVEL),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://freewebnovel.com",
            rank = 10,
            tags = listOf("Native Novel", "LN"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_NOVELBUDDY,
            name = "NovelBuddy",
            subtitle = "Light Novel & Eastern fantasy archive",
            supportedKinds = listOf(MediaKind.LIGHT_NOVEL),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://novelbuddy.com",
            rank = 11,
            tags = listOf("Native Novel", "LN"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_ROYALROAD,
            name = "RoyalRoad",
            subtitle = "Web fiction & Light Novel chapters with illustrations",
            supportedKinds = listOf(MediaKind.LIGHT_NOVEL),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://www.royalroad.com",
            rank = 12,
            tags = listOf("Native Novel", "LN"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = SOURCE_WTRLAB,
            name = "WTR-Lab",
            subtitle = "Translated Japanese, Korean & Chinese Light Novels",
            supportedKinds = listOf(MediaKind.LIGHT_NOVEL),
            language = "EN",
            isEnabled = true,
            baseUrl = "https://wtr-lab.com",
            rank = 13,
            tags = listOf("Native Novel", "LN"),
            fromEverythingMoe = false,
        ),
    )

    fun isNativeSource(sourceId: String?): Boolean =
        nativeSources.any { it.id == sourceId }

    fun isNovelSource(sourceId: String?): Boolean =
        sourceId in NOVEL_SOURCE_IDS

    fun nativeSourcesForKind(kind: MediaKind): List<SourceExtension> = when (kind) {
        MediaKind.LIGHT_NOVEL -> nativeSources.filter { MediaKind.LIGHT_NOVEL in it.supportedKinds }
        MediaKind.ALL -> nativeSources
        else -> nativeSources.filter { MediaKind.LIGHT_NOVEL !in it.supportedKinds }
    }

    fun displayNameFor(sourceId: String?): String =
        nativeSources.firstOrNull { it.id == sourceId }?.name ?: (sourceId?.removePrefix("em_") ?: "Auto")

    suspend fun findChapters(
        sourceId: String?,
        title: String,
        altTitle: String? = null,
        kind: MediaKind = MediaKind.MANGA,
        language: String = "en",
        disabledSources: Set<String> = emptySet(),
        forceRefresh: Boolean = false,
    ): MangaMatchResult? = withContext(Dispatchers.IO) {
        if (!sourceId.isNullOrBlank() && isNativeSource(sourceId)) {
            return@withContext querySingleNativeSource(
                sourceId = sourceId,
                title = title,
                altTitle = altTitle,
                language = language,
                forceRefresh = forceRefresh,
            )
        }

        val preferredOrder = when (kind) {
            MediaKind.LIGHT_NOVEL -> listOf(
                SOURCE_NOVELBIN,
                SOURCE_FREEWEBNOVEL,
                SOURCE_NOVELBUDDY,
                SOURCE_WTRLAB,
                SOURCE_ROYALROAD,
            )
            MediaKind.MANHWA, MediaKind.MANHUA -> listOf(
                SOURCE_MANGADEX,
                SOURCE_WEEBCENTRAL,
                SOURCE_ASURA,
                SOURCE_MANGAPILL,
                SOURCE_MANHWATOP,
                SOURCE_BATO,
                SOURCE_MANGAKATANA,
                SOURCE_DYNASTY,
            )
            else -> listOf(
                SOURCE_MANGADEX,
                SOURCE_WEEBCENTRAL,
                SOURCE_MANGAPILL,
                SOURCE_MANGAKATANA,
                SOURCE_BATO,
                SOURCE_ASURA,
                SOURCE_MANHWATOP,
                SOURCE_DYNASTY,
            )
        }.filter { it !in disabledSources }

        for (candidateSource in preferredOrder) {
            val match = runCatching {
                querySingleNativeSource(
                    sourceId = candidateSource,
                    title = title,
                    altTitle = altTitle,
                    language = language,
                    forceRefresh = forceRefresh,
                )
            }.getOrNull()
            if (match != null && match.chapters.isNotEmpty()) {
                return@withContext match
            }
        }
        null
    }

    suspend fun findChaptersForEverythingMoeSource(
        source: SourceExtension,
        everythingMoeRepository: EverythingMoeRepository,
        title: String,
        altTitle: String? = null,
        kind: MediaKind = MediaKind.MANGA,
        language: String = "en",
        forceRefresh: Boolean = false,
    ): MangaMatchResult? = withContext(Dispatchers.IO) {
        val mappedId = everythingMoeRepository.resolveNativeExtractorId(source)
        if (mappedId != null) {
            return@withContext querySingleNativeSource(
                sourceId = mappedId,
                title = title,
                altTitle = altTitle,
                language = language,
                forceRefresh = forceRefresh,
            )
        }

        val isNovel = kind == MediaKind.LIGHT_NOVEL || MediaKind.LIGHT_NOVEL in source.supportedKinds
        val cacheKey = "${source.id}_${title.lowercase()}"
        if (!forceRefresh) {
            matchCache[cacheKey]?.let { return@withContext it }
        }
        val queries = buildQueryVariants(title, altTitle)
        for (q in queries) {
            val searchUrl = everythingMoeRepository.buildSearchUrl(source, q)
            val match = runCatching {
                extractors.searchDynamicWebSite(
                    sourceId = source.id,
                    sourceName = source.name,
                    searchUrl = searchUrl,
                    baseUrl = source.baseUrl,
                    title = title,
                    altTitle = altTitle,
                    isNovel = isNovel,
                )
            }.getOrNull()
            if (match != null && match.chapters.isNotEmpty()) {
                matchCache[cacheKey] = match
                return@withContext match
            }
        }
        null
    }

    suspend fun getChapterPages(
        sourceId: String,
        chapterIdOrUrl: String,
        dataSaver: Boolean = true,
        isNovel: Boolean = false,
    ): ChapterPagesResult = withContext(Dispatchers.IO) {
        val inferredSource = when {
            sourceId.isNotBlank() && isNativeSource(sourceId) -> sourceId
            chapterIdOrUrl.contains("weebcentral.com", ignoreCase = true) -> SOURCE_WEEBCENTRAL
            chapterIdOrUrl.contains("mangapill.com", ignoreCase = true) -> SOURCE_MANGAPILL
            chapterIdOrUrl.contains("asuracomic.net", ignoreCase = true) -> SOURCE_ASURA
            chapterIdOrUrl.contains("bato.to", ignoreCase = true) -> SOURCE_BATO
            chapterIdOrUrl.contains("mangakatana.com", ignoreCase = true) -> SOURCE_MANGAKATANA
            chapterIdOrUrl.contains("manhwatop.com", ignoreCase = true) -> SOURCE_MANHWATOP
            chapterIdOrUrl.contains("dynasty-scans.com", ignoreCase = true) -> SOURCE_DYNASTY
            chapterIdOrUrl.contains("novelbin.com", ignoreCase = true) -> SOURCE_NOVELBIN
            chapterIdOrUrl.contains("freewebnovel.com", ignoreCase = true) -> SOURCE_FREEWEBNOVEL
            chapterIdOrUrl.contains("novelbuddy.com", ignoreCase = true) -> SOURCE_NOVELBUDDY
            chapterIdOrUrl.contains("royalroad.com", ignoreCase = true) -> SOURCE_ROYALROAD
            chapterIdOrUrl.contains("wtr-lab.com", ignoreCase = true) -> SOURCE_WTRLAB
            sourceId.startsWith("em_") && chapterIdOrUrl.startsWith("http") -> sourceId
            else -> SOURCE_MANGADEX
        }

        if (inferredSource == SOURCE_MANGADEX && !chapterIdOrUrl.startsWith("http")) {
            return@withContext mangaDexRepository.getChapterPages(chapterIdOrUrl, dataSaver)
        }

        val now = System.currentTimeMillis()
        val cacheKey = "${inferredSource}_$chapterIdOrUrl"
        pagesCache[cacheKey]?.let { (cached, ts) ->
            if ((now - ts) < pagesTtlMs && (cached.pageUrls.isNotEmpty() || cached.novelParagraphs.isNotEmpty())) {
                return@withContext cached
            }
        }

        val novelChapter = isNovel || isNovelSource(inferredSource)
        val result = if (novelChapter) {
            extractors.fetchNovelChapter(chapterIdOrUrl)
        } else {
            val urls = when (inferredSource) {
                SOURCE_WEEBCENTRAL -> fetchWeebCentralPages(chapterIdOrUrl)
                SOURCE_MANGAPILL -> fetchMangaPillPages(chapterIdOrUrl)
                SOURCE_ASURA -> extractors.fetchAsuraPages(chapterIdOrUrl)
                SOURCE_BATO -> extractors.fetchBatoPages(chapterIdOrUrl)
                SOURCE_MANGAKATANA -> fetchMangaKatanaPages(chapterIdOrUrl)
                SOURCE_MANHWATOP -> fetchManhwatopPages(chapterIdOrUrl)
                SOURCE_DYNASTY -> fetchDynastyPages(chapterIdOrUrl)
                else -> extractors.fetchGenericVisualPages(chapterIdOrUrl)
            }.distinct()
            ChapterPagesResult(
                chapterId = chapterIdOrUrl,
                pageUrls = urls,
                contentType = ReaderContentType.IMAGES,
            )
        }

        if (result.pageUrls.isNotEmpty() || result.novelParagraphs.isNotEmpty()) {
            pagesCache[cacheKey] = result to now
        }
        result
    }

    private suspend fun querySingleNativeSource(
        sourceId: String,
        title: String,
        altTitle: String?,
        language: String,
        forceRefresh: Boolean,
    ): MangaMatchResult? {
        if (sourceId == SOURCE_MANGADEX) {
            return mangaDexRepository.findMangaAndChapters(
                title = title,
                altTitle = altTitle,
                language = language,
                forceRefresh = forceRefresh,
            )
        }

        val cacheKey = "${sourceId}_${title.lowercase()}_${altTitle.orEmpty().lowercase()}"
        if (!forceRefresh) {
            matchCache[cacheKey]?.let { return it }
        }

        val queries = buildQueryVariants(title, altTitle)
        for (q in queries) {
            val match = runCatching {
                when (sourceId) {
                    SOURCE_WEEBCENTRAL -> searchAndLoadWeebCentral(q, title, altTitle)
                    SOURCE_MANGAPILL -> searchAndLoadMangaPill(q, title, altTitle)
                    SOURCE_ASURA -> extractors.searchAndLoadAsura(q, title, altTitle)
                    SOURCE_BATO -> extractors.searchAndLoadBato(q, title, altTitle)
                    SOURCE_MANGAKATANA -> searchAndLoadMangaKatana(q, title, altTitle)
                    SOURCE_MANHWATOP -> searchAndLoadManhwatop(q, title, altTitle)
                    SOURCE_DYNASTY -> searchAndLoadDynasty(q, title, altTitle)
                    SOURCE_NOVELBIN -> extractors.searchAndLoadNovelBin(q, title, altTitle)
                    SOURCE_FREEWEBNOVEL -> extractors.searchAndLoadFreeWebNovel(q, title, altTitle)
                    SOURCE_NOVELBUDDY -> extractors.searchAndLoadNovelBuddy(q, title, altTitle)
                    SOURCE_ROYALROAD -> extractors.searchAndLoadRoyalRoad(q, title, altTitle)
                    SOURCE_WTRLAB -> extractors.searchAndLoadWtrLab(q, title, altTitle)
                    else -> null
                }
            }.getOrNull()
            if (match != null && match.chapters.isNotEmpty()) {
                matchCache[cacheKey] = match
                return match
            }
        }
        return null
    }

    private fun buildQueryVariants(title: String, altTitle: String?): List<String> = buildList {
        fun addNorm(v: String?) {
            val s = v?.trim().orEmpty()
            if (s.isBlank()) return
            add(s)
            val noParen = s.replace(Regex("\\([^)]*\\)"), " ").replace(Regex("\\[[^]]*\\]"), " ")
                .replace(Regex("[:;!?]"), " ").replace(Regex("\\s+"), " ").trim()
            if (noParen.isNotBlank()) add(noParen)
            val noNovel = noParen.replace(Regex("(?i)\\b(light novel|web novel|novel)\\b"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (noNovel.isNotBlank()) add(noNovel)
        }
        addNorm(title)
        addNorm(altTitle)
    }.distinct().take(6)

    // -------------------------------------------------------------------------
    // 0. WeebCentral Extractor
    // -------------------------------------------------------------------------
    private suspend fun searchAndLoadWeebCentral(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://weebcentral.com/search/data?text=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["'](https?://weebcentral\.com/series/([A-Z0-9]+)/([^"']+))["']""",
            RegexOption.IGNORE_CASE,
        )
        val candidates = seriesRegex.findAll(html).map { m ->
            val url = m.groupValues[1]
            val id = m.groupValues[2]
            val slugName = m.groupValues[3].replace('-', ' ')
            Triple(url, id, slugName)
        }.distinctBy { it.second }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, _, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.third, targets) < 40) return null

        val chaptersHtml = getHtml("https://weebcentral.com/series/${best.second}/full-chapter-list")
        if (chaptersHtml.isBlank()) return null

        val chRegex = Regex(
            """href=["'](/chapters/[A-Z0-9]+|https?://weebcentral\.com/chapters/[A-Z0-9]+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(chaptersHtml).mapNotNull { m ->
            val rawPath = m.groupValues[1]
            val label = stripTags(m.groupValues[2]).replace("Last Read", "").trim()
            if (label.isBlank()) return@mapNotNull null
            val fullUrl = if (rawPath.startsWith("http")) rawPath else "https://weebcentral.com$rawPath"
            val chNum = extractChapterNumber(label)
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = chNum,
                volumeNumber = null,
                scanlationGroup = "WeebCentral",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = SOURCE_WEEBCENTRAL,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = SOURCE_WEEBCENTRAL,
            sourceMangaId = best.first,
            matchedTitle = best.third,
            chapters = sortChaptersDesc(chapters),
        )
    }

    private suspend fun fetchWeebCentralPages(chapterUrl: String): List<String> {
        val base = chapterUrl.trimEnd('/')
        val html = getHtml("$base/images?is_prev=False&current_page=1&reading_style=long_strip")
        val regex = Regex("""(?:src|data-src)=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.findAll(html)
            .map { it.groupValues[1].trim() }
            .filter { url -> isValidMangaPageImageUrl(url) }
            .distinct()
            .toList()
    }

    // -------------------------------------------------------------------------
    // 1. MangaPill Extractor
    // -------------------------------------------------------------------------
    private suspend fun searchAndLoadMangaPill(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://mangapill.com/search?q=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["'](/manga/\d+/[^"']+)["'][^>]*>.*?<div[^>]*class=["'][^"']*font-black[^"']*["'][^>]*>(.*?)</div>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val fallbackLinkRegex = Regex("""href=["'](/manga/\d+/[^"']+)["']""")

        val candidates = seriesRegex.findAll(html).map { m ->
            val path = m.groupValues[1]
            val name = stripTags(m.groupValues[2]).ifBlank { path.substringAfterLast('/').replace('-', ' ') }
            path to name
        }.toList().ifEmpty {
            fallbackLinkRegex.findAll(html).map { m ->
                val path = m.groupValues[1]
                path to path.substringAfterLast('/').replace('-', ' ')
            }.distinctBy { it.first }.toList()
        }

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) ->
            val baseScore = scoreTitleMatch(name, targets)
            val novelPenalty = if (name.endsWith("Novel", ignoreCase = true) && !title.endsWith("Novel", ignoreCase = true)) 400 else 0
            baseScore - novelPenalty
        } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesUrl = "https://mangapill.com${best.first}"
        val seriesHtml = getHtml(seriesUrl)
        val chRegex = Regex("""href=["'](/chapters/\d+-[^"']+)["'][^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val chapters = chRegex.findAll(seriesHtml).mapNotNull { m ->
            val path = m.groupValues[1]
            val label = stripTags(m.groupValues[2])
            if (label.isBlank()) return@mapNotNull null
            val chNum = extractChapterNumber(label) ?: extractChapterNumber(path)
            val fullUrl = "https://mangapill.com$path"
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = chNum,
                volumeNumber = null,
                scanlationGroup = "MangaPill",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = SOURCE_MANGAPILL,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = SOURCE_MANGAPILL,
            sourceMangaId = seriesUrl,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    private suspend fun fetchMangaPillPages(chapterUrl: String): List<String> {
        val html = getHtml(chapterUrl)
        val regex = Regex("""(?:data-src|src)=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.findAll(html)
            .map { it.groupValues[1].trim() }
            .filter { url -> isValidMangaPageImageUrl(url) }
            .distinct()
            .toList()
    }

    // -------------------------------------------------------------------------
    // 2. MangaKatana Extractor
    // -------------------------------------------------------------------------
    private suspend fun searchAndLoadMangaKatana(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val searchUrl = "https://mangakatana.com/?search=$encoded&search_by=book_name"
        val (finalUrl, html) = getHtmlWithFinalUrl(searchUrl)
        if (html.isBlank()) return null

        val seriesUrl: String
        val matchedName: String
        val seriesHtml: String

        if (finalUrl.contains("/manga/", ignoreCase = true) && !finalUrl.contains("search=", ignoreCase = true)) {
            seriesUrl = finalUrl
            matchedName = Regex("""<h1[^>]*class=["']heading["'][^>]*>(.*?)</h1>""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.getOrNull(1)?.let(::stripTags)?.ifBlank { title } ?: title
            seriesHtml = html
        } else {
            val itemRegex = Regex(
                """<h3[^>]*class=["']title["'][^>]*>\s*<a[^>]+href=["'](https?://mangakatana\.com/manga/[^"']+)["'][^>]*>(.*?)</a>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
            val fallbackRegex = Regex("""href=["'](https?://mangakatana\.com/manga/[^"'/]+)["'][^>]*>([^<]+)</a>""")
            val candidates = itemRegex.findAll(html).map {
                it.groupValues[1] to stripTags(it.groupValues[2])
            }.toList().ifEmpty {
                fallbackRegex.findAll(html).map {
                    it.groupValues[1] to stripTags(it.groupValues[2])
                }.distinctBy { it.first }.toList()
            }
            val targets = listOfNotNull(title, altTitle)
            val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
            if (scoreTitleMatch(best.second, targets) < 40) return null
            seriesUrl = best.first
            matchedName = best.second
            seriesHtml = getHtml(seriesUrl)
        }

        val chRegex = Regex(
            """href=["'](https?://mangakatana\.com/manga/[^"']+/c[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(seriesHtml).mapNotNull { m ->
            val url = m.groupValues[1]
            val label = stripTags(m.groupValues[2])
            if (label.isBlank()) return@mapNotNull null
            val chNum = extractChapterNumber(label) ?: extractChapterNumber(url.substringAfterLast('/'))
            ChapterInfo(
                id = url,
                url = url,
                title = label,
                chapterNumber = chNum,
                volumeNumber = null,
                scanlationGroup = "MangaKatana",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = SOURCE_MANGAKATANA,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = SOURCE_MANGAKATANA,
            sourceMangaId = seriesUrl,
            matchedTitle = matchedName,
            chapters = sortChaptersDesc(chapters),
        )
    }

    private suspend fun fetchMangaKatanaPages(chapterUrl: String): List<String> {
        val html = getHtml(chapterUrl)
        val thzq = Regex("""var\s+thzq\s*=\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.getOrNull(1).orEmpty()
        val arrayUrls = Regex("""['"](https?://[^'"]+)['"]""").findAll(thzq)
            .map { it.groupValues[1] }
            .filter { !it.contains("about:blank", true) }
            .toList()
        if (arrayUrls.isNotEmpty()) return arrayUrls

        return Regex("""(?:data-src|src)=["'](https?://[^"']*mangakatana\.com/[^"']+)["']""")
            .findAll(html)
            .map { it.groupValues[1] }
            .filter { it.endsWith(".jpg", true) || it.endsWith(".jpeg", true) || it.endsWith(".webp", true) || it.endsWith(".png", true) }
            .distinct()
            .toList()
    }

    // -------------------------------------------------------------------------
    // 3. Manhwatop Extractor
    // -------------------------------------------------------------------------
    private suspend fun searchAndLoadManhwatop(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://manhwatop.com/?s=$encoded&post_type=wp-manga")
        if (html.isBlank()) return null

        val itemRegex = Regex(
            """<h3[^>]*class=["']h4["'][^>]*>\s*<a[^>]+href=["'](https?://manhwatop\.com/manga/[^"'/]+/?)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val fallbackRegex = Regex("""href=["'](https?://manhwatop\.com/manga/[^"'/]+/?)["'][^>]*title=["']([^"']+)["']""")
        val candidates = itemRegex.findAll(html).map {
            it.groupValues[1] to stripTags(it.groupValues[2])
        }.toList().ifEmpty {
            fallbackRegex.findAll(html).map {
                it.groupValues[1] to stripTags(it.groupValues[2])
            }.distinctBy { it.first }.toList()
        }

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesUrl = best.first.trimEnd('/')
        val ajaxHtml = runCatching {
            val req = Request.Builder()
                .url("$seriesUrl/ajax/chapters/")
                .post("".toRequestBody(null))
                .header("Referer", "$seriesUrl/")
                .header("X-Requested-With", "XMLHttpRequest")
                .build()
            client.executeWithRetry(req, maxAttempts = 2)
        }.getOrDefault("").ifBlank { getHtml("$seriesUrl/") }

        val chRegex = Regex(
            """href=["'](https?://manhwatop\.com/manga/[^"']+/chapter[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(ajaxHtml).mapNotNull { m ->
            val url = m.groupValues[1]
            val label = stripTags(m.groupValues[2])
            if (label.isBlank()) return@mapNotNull null
            val chNum = extractChapterNumber(label) ?: extractChapterNumber(url)
            ChapterInfo(
                id = url,
                url = url,
                title = label,
                chapterNumber = chNum,
                volumeNumber = null,
                scanlationGroup = "Manhwatop",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = SOURCE_MANHWATOP,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = SOURCE_MANHWATOP,
            sourceMangaId = seriesUrl,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    private suspend fun fetchManhwatopPages(chapterUrl: String): List<String> {
        val html = getHtml(chapterUrl)
        val section = html.substringAfter("class=\"reading-content\"", html)
            .substringBefore("class=\"entry-header", html)
        val regex = Regex("""(?:data-src|data-lazy-src|src)=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.findAll(section)
            .map { it.groupValues[1].trim() }
            .filter { url ->
                isValidMangaPageImageUrl(url) &&
                    (url.contains("WP-manga", true) ||
                        url.contains("manhwatop", true) ||
                        url.endsWith(".jpg", true) ||
                        url.endsWith(".jpeg", true) ||
                        url.endsWith(".webp", true) ||
                        url.endsWith(".png", true))
            }
            .distinct()
            .toList()
    }

    // -------------------------------------------------------------------------
    // 4. Dynasty Reader Extractor
    // -------------------------------------------------------------------------
    private suspend fun searchAndLoadDynasty(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://dynasty-scans.com/search?q=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex("""href=["'](/series/[^"']+)["'][^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val candidates = seriesRegex.findAll(html).map {
            it.groupValues[1] to stripTags(it.groupValues[2])
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesUrl = "https://dynasty-scans.com${best.first}"
        val seriesHtml = getHtml(seriesUrl)
        val chRegex = Regex("""href=["'](/chapters/[^"']+)["'][^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val chapters = chRegex.findAll(seriesHtml).mapNotNull { m ->
            val path = m.groupValues[1]
            val label = stripTags(m.groupValues[2])
            if (label.isBlank() || path.contains("/chapters/added")) return@mapNotNull null
            val fullUrl = "https://dynasty-scans.com$path"
            val chNum = extractChapterNumber(label) ?: extractChapterNumber(path)
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = chNum,
                volumeNumber = null,
                scanlationGroup = "Dynasty Scans",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = SOURCE_DYNASTY,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = SOURCE_DYNASTY,
            sourceMangaId = seriesUrl,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    private suspend fun fetchDynastyPages(chapterUrl: String): List<String> {
        val html = getHtml(chapterUrl)
        val jsonArrayText = Regex("""var\s+pages\s*=\s*(\[.*?\]);""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.getOrNull(1) ?: return emptyList()
        return runCatching {
            val arr = NetworkClient.json.parseToJsonElement(jsonArrayText).jsonArray
            arr.mapNotNull { elem ->
                val imgPath = elem.jsonObject["image"]?.jsonPrimitive?.content ?: return@mapNotNull null
                if (imgPath.startsWith("http")) imgPath else "https://dynasty-scans.com$imgPath"
            }
        }.getOrDefault(emptyList())
    }

    // -------------------------------------------------------------------------
    // Shared helpers
    // -------------------------------------------------------------------------
    private fun isValidMangaPageImageUrl(url: String): Boolean {
        val lower = url.lowercase().substringBefore('?')
        if (lower.endsWith(".js") || lower.endsWith(".css") || lower.endsWith(".svg") ||
            lower.endsWith(".html") || lower.endsWith(".json")
        ) return false
        if (lower.contains("loading") || lower.contains("spinner") ||
            lower.contains("placeholder") || lower.contains("logo") ||
            lower.contains("avatar") || lower.contains("icon") ||
            lower.contains("banner") || lower.contains("ads") ||
            lower.contains("comentario")
        ) return false
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".webp") ||
            lower.endsWith(".avif") || lower.contains("cdn") ||
            lower.contains("mangapill") || lower.contains("readdetectiveconan")
    }

    private suspend fun getHtml(url: String): String = runCatching {
        val req = Request.Builder().url(url).get().build()
        client.executeWithRetry(req, maxAttempts = 2)
    }.getOrDefault("")

    private suspend fun getHtmlWithFinalUrl(url: String): Pair<String, String> = runCatching {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { res ->
            val finalUrl = res.request.url.toString()
            val body = if (res.isSuccessful) res.body?.string().orEmpty() else ""
            finalUrl to body
        }
    }.getOrDefault(url to "")

    private fun stripTags(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun extractChapterNumber(text: String): String? =
        Regex("""(?:ch(?:apter)?\.?\s*|c)(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)
            ?: Regex("""\b(\d+(?:\.\d+)?)\b""").find(text)?.groupValues?.getOrNull(1)

    private fun sortChaptersDesc(list: List<ChapterInfo>): List<ChapterInfo> =
        list.sortedByDescending { it.chapterNumber?.toFloatOrNull() ?: -1f }

    private fun scoreTitleMatch(candidate: String, targets: List<String>): Int {
        val normC = candidate.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        if (normC.isBlank()) return 0
        var best = 0
        for (rawTarget in targets) {
            val normT = rawTarget.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            if (normT.isBlank()) continue
            val score = when {
                normC == normT -> 1000
                normC.startsWith(normT) || normT.startsWith(normC) -> 600 - kotlin.math.abs(normC.length - normT.length)
                else -> {
                    val tWords = normT.split(' ').filter { it.length > 1 }.toSet()
                    val cWords = normC.split(' ').filter { it.length > 1 }.toSet()
                    val overlap = tWords.intersect(cWords).size
                    val extra = (cWords - tWords).size
                    if (overlap == 0) 0 else overlap * 100 - extra * 20
                }
            }
            if (score > best) best = score
        }
        return best
    }

    companion object {
        const val SOURCE_MANGADEX = "mangadex"
        const val SOURCE_WEEBCENTRAL = "weebcentral"
        const val SOURCE_MANGAPILL = "mangapill"
        const val SOURCE_ASURA = "asura"
        const val SOURCE_BATO = "bato"
        const val SOURCE_MANGAKATANA = "mangakatana"
        const val SOURCE_MANHWATOP = "manhwatop"
        const val SOURCE_DYNASTY = "dynasty"

        const val SOURCE_NOVELBIN = "novelbin"
        const val SOURCE_FREEWEBNOVEL = "freewebnovel"
        const val SOURCE_NOVELBUDDY = "novelbuddy"
        const val SOURCE_ROYALROAD = "royalroad"
        const val SOURCE_WTRLAB = "wtrlab"

        val NOVEL_SOURCE_IDS = setOf(
            SOURCE_NOVELBIN,
            SOURCE_FREEWEBNOVEL,
            SOURCE_NOVELBUDDY,
            SOURCE_ROYALROAD,
            SOURCE_WTRLAB,
        )
    }
}
