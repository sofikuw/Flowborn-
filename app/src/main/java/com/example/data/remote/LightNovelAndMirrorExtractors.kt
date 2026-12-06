package com.example.data.remote

import com.example.domain.model.ChapterInfo
import com.example.domain.model.ChapterPagesResult
import com.example.domain.model.MangaMatchResult
import com.example.domain.model.ReaderContentType
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import kotlin.math.abs

/**
 * In-app HTML/JSON extractors for additional visual manga/manhwa mirrors (AsuraScans, Bato)
 * and Light Novel libraries (NovelBin, FreeWebNovel, NovelBuddy, RoyalRoad, WTR-Lab), plus
 * universal in-app prose & illustration extraction for EverythingMoe sites.
 */
class LightNovelAndMirrorExtractors(
    private val client: OkHttpClient,
) {
    // -------------------------------------------------------------------------
    // Visual Mirrors: AsuraScans & Bato
    // -------------------------------------------------------------------------

    suspend fun searchAndLoadAsura(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://asuracomic.net/series?name=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["']((?:https?://asuracomic\.net/)?series/[a-z0-9-]+-[a-f0-9]+/?)["']""",
            RegexOption.IGNORE_CASE,
        )
        val candidates = seriesRegex.findAll(html).map { m ->
            val raw = m.groupValues[1]
            val url = if (raw.startsWith("http")) raw else "https://asuracomic.net/${raw.trimStart('/')}"
            val slug = url.substringAfter("/series/").substringBeforeLast('-').replace('-', ' ')
            url to slug
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesHtml = getHtml(best.first)
        if (seriesHtml.isBlank()) return null

        val chRegex = Regex(
            """href=["']((?:https?://asuracomic\.net/)?series/[^"']+/chapter/[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(seriesHtml).mapNotNull { m ->
            val raw = m.groupValues[1]
            val fullUrl = if (raw.startsWith("http")) raw else "https://asuracomic.net/${raw.trimStart('/')}"
            val label = stripTags(m.groupValues[2]).ifBlank {
                "Chapter ${fullUrl.substringAfterLast("/chapter/").substringBefore('?')}"
            }
            val chNum = extractChapterNumber(label) ?: extractChapterNumber(fullUrl)
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = chNum,
                volumeNumber = null,
                scanlationGroup = "AsuraScans",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = MultiSourceMangaRepository.SOURCE_ASURA,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = MultiSourceMangaRepository.SOURCE_ASURA,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    suspend fun fetchAsuraPages(chapterUrl: String): List<String> {
        val html = getHtml(chapterUrl)
        val regex = Regex("""(?:src|data-src)=["'](https?://gg\.asuracomic\.net/[^"']+|https?://[^"']*asura[^"']*\.(?:webp|jpg|jpeg|png))["']""", RegexOption.IGNORE_CASE)
        val direct = regex.findAll(html).map { it.groupValues[1].trim() }.distinct().toList()
        if (direct.isNotEmpty()) return direct
        return extractGenericMangaImages(html, chapterUrl)
    }

    suspend fun searchAndLoadBato(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://bato.to/v3x-search?word=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["'](/title/\d+-[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val candidates = seriesRegex.findAll(html).mapNotNull { m ->
            val path = m.groupValues[1]
            val name = stripTags(m.groupValues[2]).ifBlank {
                path.substringAfter('-').replace('-', ' ')
            }
            if (name.length < 2) null else ("https://bato.to$path" to name)
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesHtml = getHtml(best.first)
        if (seriesHtml.isBlank()) return null

        val chRegex = Regex(
            """href=["'](/title/\d+-[^"']+/\d+-[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(seriesHtml).mapNotNull { m ->
            val path = m.groupValues[1]
            val label = stripTags(m.groupValues[2])
            if (label.isBlank()) return@mapNotNull null
            val fullUrl = "https://bato.to$path"
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = extractChapterNumber(label) ?: extractChapterNumber(path),
                volumeNumber = null,
                scanlationGroup = "Bato.to",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = MultiSourceMangaRepository.SOURCE_BATO,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = MultiSourceMangaRepository.SOURCE_BATO,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    suspend fun fetchBatoPages(chapterUrl: String): List<String> {
        val html = getHtml(chapterUrl)
        val imgHttpsBlock = Regex("""const\s+imgHttps\s*=\s*(\[[^\]]+\])""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.getOrNull(1)
        if (!imgHttpsBlock.isNullOrBlank()) {
            val urls = runCatching {
                NetworkClient.json.parseToJsonElement(imgHttpsBlock).jsonArray.mapNotNull {
                    it.jsonPrimitive.content.takeIf { s -> s.startsWith("http") }
                }
            }.getOrDefault(emptyList())
            if (urls.isNotEmpty()) return urls
        }
        return extractGenericMangaImages(html, chapterUrl)
    }

    // -------------------------------------------------------------------------
    // Light Novel Extractors: NovelBin, FreeWebNovel, NovelBuddy, RoyalRoad, WTR-Lab
    // -------------------------------------------------------------------------

    suspend fun searchAndLoadNovelBin(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://novelbin.com/search?keyword=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["'](https?://novelbin\.com/b/[^"'/#]+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val candidates = seriesRegex.findAll(html).mapNotNull { m ->
            val url = m.groupValues[1].trimEnd('/')
            val name = stripTags(m.groupValues[2]).ifBlank {
                url.substringAfterLast('/').replace('-', ' ')
            }
            if (name.length < 2) null else (url to name)
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val slug = best.first.substringAfterLast('/')
        val archiveHtml = getHtml("https://novelbin.com/ajax/chapter-archive?novelId=$slug")
            .ifBlank { getHtml(best.first) }
        if (archiveHtml.isBlank()) return null

        val chRegex = Regex(
            """href=["'](https?://novelbin\.com/b/[^"']+/chapter[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(archiveHtml).mapIndexedNotNull { idx, m ->
            val url = m.groupValues[1]
            val label = stripTags(m.groupValues[2]).ifBlank { "Chapter ${idx + 1}" }
            ChapterInfo(
                id = url,
                url = url,
                title = label,
                chapterNumber = extractChapterNumber(label) ?: (idx + 1).toString(),
                volumeNumber = null,
                scanlationGroup = "NovelBin",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = MultiSourceMangaRepository.SOURCE_NOVELBIN,
                isNovel = true,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = MultiSourceMangaRepository.SOURCE_NOVELBIN,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    suspend fun searchAndLoadFreeWebNovel(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val html = runCatching {
            val body = FormBody.Builder().add("searchkey", query).build()
            val req = Request.Builder()
                .url("https://freewebnovel.com/search/")
                .post(body)
                .header("Referer", "https://freewebnovel.com/")
                .build()
            client.executeWithRetry(req, maxAttempts = 2)
        }.getOrDefault("").ifBlank {
            getHtml("https://freewebnovel.com/search?searchkey=${URLEncoder.encode(query, "UTF-8")}")
        }
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["']((?:https?://freewebnovel\.com)?/novel/[^"'/]+/?)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val candidates = seriesRegex.findAll(html).mapNotNull { m ->
            val raw = m.groupValues[1]
            val fullUrl = if (raw.startsWith("http")) raw else "https://freewebnovel.com$raw"
            val name = stripTags(m.groupValues[2]).ifBlank {
                fullUrl.trimEnd('/').substringAfterLast('/').replace('-', ' ')
            }
            if (name.length < 2) null else (fullUrl.trimEnd('/') to name)
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesHtml = getHtml(best.first)
        val chRegex = Regex(
            """href=["']((?:https?://freewebnovel\.com)?/novel/[^"']+/chapter-\d+[^"']*)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(seriesHtml).mapIndexedNotNull { idx, m ->
            val raw = m.groupValues[1]
            val fullUrl = if (raw.startsWith("http")) raw else "https://freewebnovel.com$raw"
            val label = stripTags(m.groupValues[2]).ifBlank { "Chapter ${idx + 1}" }
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = extractChapterNumber(label) ?: extractChapterNumber(fullUrl),
                volumeNumber = null,
                scanlationGroup = "FreeWebNovel",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = MultiSourceMangaRepository.SOURCE_FREEWEBNOVEL,
                isNovel = true,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = MultiSourceMangaRepository.SOURCE_FREEWEBNOVEL,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    suspend fun searchAndLoadNovelBuddy(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://novelbuddy.com/search?q=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["']((?:https?://novelbuddy\.com)?/novel/[^"'/]+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val candidates = seriesRegex.findAll(html).mapNotNull { m ->
            val raw = m.groupValues[1]
            val url = if (raw.startsWith("http")) raw else "https://novelbuddy.com$raw"
            val name = stripTags(m.groupValues[2]).ifBlank {
                url.substringAfterLast('/').replace('-', ' ')
            }
            if (name.length < 2) null else (url to name)
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val slug = best.first.substringAfterLast('/')
        val chHtml = getHtml("https://novelbuddy.com/api/manga/$slug/chapters?source=detail")
            .ifBlank { getHtml(best.first) }

        val chRegex = Regex(
            """href=["']((?:https?://novelbuddy\.com)?/novel/$slug/[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(chHtml).mapIndexedNotNull { idx, m ->
            val raw = m.groupValues[1]
            val fullUrl = if (raw.startsWith("http")) raw else "https://novelbuddy.com$raw"
            val label = stripTags(m.groupValues[2]).ifBlank { "Chapter ${idx + 1}" }
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = extractChapterNumber(label) ?: extractChapterNumber(fullUrl),
                volumeNumber = null,
                scanlationGroup = "NovelBuddy",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = MultiSourceMangaRepository.SOURCE_NOVELBUDDY,
                isNovel = true,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = MultiSourceMangaRepository.SOURCE_NOVELBUDDY,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    suspend fun searchAndLoadRoyalRoad(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://www.royalroad.com/fictions/search?title=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["'](/fiction/\d+/[^"'/]+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val candidates = seriesRegex.findAll(html).mapNotNull { m ->
            val path = m.groupValues[1]
            val name = stripTags(m.groupValues[2]).ifBlank {
                path.substringAfterLast('/').replace('-', ' ')
            }
            if (name.length < 2) null else ("https://www.royalroad.com$path" to name)
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesHtml = getHtml(best.first)
        val chaptersJson = Regex("""window\.chapters\s*=\s*(\[.*?\]);""", RegexOption.DOT_MATCHES_ALL)
            .find(seriesHtml)?.groupValues?.getOrNull(1)

        val chapters = if (!chaptersJson.isNullOrBlank()) {
            runCatching {
                NetworkClient.json.parseToJsonElement(chaptersJson).jsonArray.mapIndexedNotNull { idx, elem ->
                    val obj = elem.jsonObject
                    val urlPath = obj["url"]?.jsonPrimitive?.content ?: return@mapIndexedNotNull null
                    val label = obj["title"]?.jsonPrimitive?.content.orEmpty().ifBlank { "Chapter ${idx + 1}" }
                    val fullUrl = if (urlPath.startsWith("http")) urlPath else "https://www.royalroad.com$urlPath"
                    ChapterInfo(
                        id = fullUrl,
                        url = fullUrl,
                        title = label,
                        chapterNumber = extractChapterNumber(label) ?: (idx + 1).toString(),
                        volumeNumber = null,
                        scanlationGroup = "RoyalRoad",
                        language = "en",
                        pagesCount = 0,
                        publishedAt = null,
                        externalUrl = null,
                        sourceId = MultiSourceMangaRepository.SOURCE_ROYALROAD,
                        isNovel = true,
                    )
                }
            }.getOrDefault(emptyList())
        } else {
            val chRegex = Regex("""href=["'](/fiction/\d+/[^"']+/chapter/\d+/[^"']+)["'][^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            chRegex.findAll(seriesHtml).mapIndexedNotNull { idx, m ->
                val fullUrl = "https://www.royalroad.com${m.groupValues[1]}"
                val label = stripTags(m.groupValues[2]).ifBlank { "Chapter ${idx + 1}" }
                ChapterInfo(
                    id = fullUrl,
                    url = fullUrl,
                    title = label,
                    chapterNumber = extractChapterNumber(label) ?: (idx + 1).toString(),
                    volumeNumber = null,
                    scanlationGroup = "RoyalRoad",
                    language = "en",
                    pagesCount = 0,
                    publishedAt = null,
                    externalUrl = null,
                    sourceId = MultiSourceMangaRepository.SOURCE_ROYALROAD,
                    isNovel = true,
                )
            }.distinctBy { it.id }.toList()
        }

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = MultiSourceMangaRepository.SOURCE_ROYALROAD,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    suspend fun searchAndLoadWtrLab(
        query: String,
        title: String,
        altTitle: String?,
    ): MangaMatchResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val html = getHtml("https://wtr-lab.com/en/search?keyword=$encoded")
        if (html.isBlank()) return null

        val seriesRegex = Regex(
            """href=["']((?:https?://wtr-lab\.com)?/en/serie-\d+/[^"'/?]+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val candidates = seriesRegex.findAll(html).mapNotNull { m ->
            val raw = m.groupValues[1]
            val fullUrl = if (raw.startsWith("http")) raw else "https://wtr-lab.com$raw"
            val name = stripTags(m.groupValues[2]).ifBlank {
                fullUrl.substringAfterLast('/').replace('-', ' ')
            }
            if (name.length < 2) null else (fullUrl to name)
        }.distinctBy { it.first }.toList()

        val targets = listOfNotNull(title, altTitle)
        val best = candidates.maxByOrNull { (_, name) -> scoreTitleMatch(name, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesHtml = getHtml(best.first)
        val chRegex = Regex(
            """href=["']((?:https?://wtr-lab\.com)?/en/serie-\d+/[^/]+/chapter-\d+[^"']*)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(seriesHtml).mapIndexedNotNull { idx, m ->
            val raw = m.groupValues[1]
            val fullUrl = if (raw.startsWith("http")) raw else "https://wtr-lab.com$raw"
            val label = stripTags(m.groupValues[2]).ifBlank { "Chapter ${idx + 1}" }
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = extractChapterNumber(label) ?: extractChapterNumber(fullUrl),
                volumeNumber = null,
                scanlationGroup = "WTR-Lab",
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = MultiSourceMangaRepository.SOURCE_WTRLAB,
                isNovel = true,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = MultiSourceMangaRepository.SOURCE_WTRLAB,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    // -------------------------------------------------------------------------
    // Universal Dynamic In-App Extractor for Any EverythingMoe Mirror Site
    // -------------------------------------------------------------------------

    suspend fun searchDynamicWebSite(
        sourceId: String,
        sourceName: String,
        searchUrl: String,
        baseUrl: String,
        title: String,
        altTitle: String?,
        isNovel: Boolean,
    ): MangaMatchResult? {
        val html = getHtml(searchUrl)
        if (html.isBlank()) return null

        val anchorRegex = Regex(
            """<a\b[^>]*href=["']([^"'#]+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val targets = listOfNotNull(title, altTitle)
        val baseHost = runCatching { URI(baseUrl).host.orEmpty().lowercase() }.getOrDefault("")

        val candidates = anchorRegex.findAll(html).mapNotNull { m ->
            val rawHref = m.groupValues[1].trim()
            val resolved = resolveAbsoluteUrl(baseUrl, rawHref) ?: return@mapNotNull null
            if (!resolved.lowercase().contains(baseHost)) return@mapNotNull null
            val lower = resolved.lowercase()
            if (!lower.contains("manga") && !lower.contains("novel") &&
                !lower.contains("series") && !lower.contains("comic") &&
                !lower.contains("book") && !lower.contains("fiction") &&
                !lower.contains("title") && !lower.contains("/b/")
            ) {
                return@mapNotNull null
            }
            val label = stripTags(m.groupValues[2]).ifBlank {
                resolved.trimEnd('/').substringAfterLast('/').replace('-', ' ')
            }
            if (label.length < 2) null else (resolved to label)
        }.distinctBy { it.first }.toList()

        val best = candidates.maxByOrNull { (_, label) -> scoreTitleMatch(label, targets) } ?: return null
        if (scoreTitleMatch(best.second, targets) < 40) return null

        val seriesHtml = getHtml(best.first)
        if (seriesHtml.isBlank()) return null

        val chRegex = Regex(
            """<a\b[^>]*href=["']([^"'#]*(?:chapter|ch-|episode|ep-|/c\d+)[^"'#]*)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val chapters = chRegex.findAll(seriesHtml).mapIndexedNotNull { idx, m ->
            val fullUrl = resolveAbsoluteUrl(baseUrl, m.groupValues[1].trim()) ?: return@mapIndexedNotNull null
            val label = stripTags(m.groupValues[2]).ifBlank { "Chapter ${idx + 1}" }
            ChapterInfo(
                id = fullUrl,
                url = fullUrl,
                title = label,
                chapterNumber = extractChapterNumber(label) ?: extractChapterNumber(fullUrl),
                volumeNumber = null,
                scanlationGroup = sourceName,
                language = "en",
                pagesCount = 0,
                publishedAt = null,
                externalUrl = null,
                sourceId = sourceId,
                isNovel = isNovel,
            )
        }.distinctBy { it.id }.toList()

        return if (chapters.isEmpty()) null else MangaMatchResult(
            sourceId = sourceId,
            sourceMangaId = best.first,
            matchedTitle = best.second,
            chapters = sortChaptersDesc(chapters),
        )
    }

    suspend fun fetchNovelChapter(chapterUrl: String): ChapterPagesResult {
        val html = getHtml(chapterUrl)
        return extractNovelChapterContent(html = html, chapterUrl = chapterUrl)
    }

    suspend fun fetchGenericVisualPages(chapterUrl: String): List<String> {
        val html = getHtml(chapterUrl)
        return extractGenericMangaImages(html, chapterUrl)
    }

    // -------------------------------------------------------------------------
    // Light Novel HTML -> Clean Prose & Inline Illustrations
    // -------------------------------------------------------------------------

    internal fun extractNovelChapterContent(
        html: String,
        chapterUrl: String,
    ): ChapterPagesResult {
        if (html.isBlank()) {
            return ChapterPagesResult(
                chapterId = chapterUrl,
                contentType = ReaderContentType.NOVEL_TEXT,
            )
        }

        val rawTitle = Regex(
            """<(?:h1|h2)[^>]*class=["'][^"']*(?:chr-title|chapter-title|entry-title|title|heading)[^"']*["'][^>]*>(.*?)</(?:h1|h2)>|<h1[^>]*>(.*?)</h1>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).find(html)?.let { m ->
            stripTags(m.groupValues[1].ifBlank { m.groupValues[2] })
        }.orEmpty()

        // Isolate main reading container when possible
        val contentBlock = listOf(
            """id=["']chr-content["'][^>]*>(.*?)<div[^>]*class=["'][^"']*(?:chr-nav|chapter-nav|comments)""",
            """id=["']article["'][^>]*>(.*?)<div[^>]*class=["'][^"']*(?:footer|nav|comment)""",
            """class=["'][^"']*chapter-content[^"']*["'][^>]*>(.*?)<div[^>]*class=["'][^"']*(?:nav|row|author-note|portlet)""",
            """class=["'][^"']*chapter__content[^"']*["'][^>]*>(.*?)<div[^>]*class=["'][^"']*(?:chapter__actions|comments)""",
            """class=["'][^"']*txt["'][^>]*>(.*?)<div[^>]*class=["'][^"']*(?:bottom|nav|page)""",
            """<article[^>]*>(.*?)</article>""",
        ).firstNotNullOfOrNull { pattern ->
            Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.getOrNull(1)
        } ?: html

        // Remove scripts/styles/hidden elements inside content block
        val sanitizedBlock = contentBlock
            .replace(Regex("""<(script|style|noscript|iframe|svg)[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), " ")

        val baseUrl = runCatching {
            val uri = URI(chapterUrl)
            "${uri.scheme ?: "https"}://${uri.host}"
        }.getOrDefault("")

        // Extract inline Light Novel illustrations
        val imgRegex = Regex("""<img[^>]+(?:data-src|src)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val illustrations = imgRegex.findAll(sanitizedBlock)
            .mapNotNull { resolveAbsoluteUrl(baseUrl, it.groupValues[1].trim()) }
            .filter { url ->
                val lower = url.lowercase()
                !lower.contains("avatar") && !lower.contains("logo") &&
                    !lower.contains("icon") && !lower.contains("/ads/") &&
                    !lower.contains("/ad/") && !lower.contains("doubleclick") &&
                    !lower.contains("googlesyndication") && !lower.contains("pixel") &&
                    !lower.contains("emoji")
            }
            .distinct()
            .toList()

        // Extract <p> paragraphs, falling back to <br>-split prose blocks
        val pMatches = Regex("""<p\b[^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(sanitizedBlock)
            .map { decodeEntities(it.groupValues[1].replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), " ")) }
            .map { it.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ").trim() }
            .filter { para -> isReadableNovelParagraph(para) }
            .toList()

        val paragraphs = if (pMatches.size >= 3) {
            pMatches
        } else {
            sanitizedBlock
                .replace(Regex("<(?:br|/p|/div|/li|/h\\d)\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), " ")
                .split('\n')
                .map { decodeEntities(it).replace(Regex("\\s+"), " ").trim() }
                .filter { isReadableNovelParagraph(it) }
        }

        val wordCount = paragraphs.sumOf { it.split(' ').size }
        val estimatedMinutes = (wordCount / 220).coerceAtLeast(if (paragraphs.isEmpty()) 0 else 1)

        return ChapterPagesResult(
            chapterId = chapterUrl,
            pageUrls = illustrations,
            contentType = ReaderContentType.NOVEL_TEXT,
            chapterTitle = rawTitle,
            novelParagraphs = paragraphs,
            novelImages = illustrations,
            estimatedMinutes = estimatedMinutes,
        )
    }

    private fun isReadableNovelParagraph(para: String): Boolean {
        if (para.length < 3) return false
        val lower = para.lowercase()
        val noise = listOf(
            "previous chapter", "next chapter", "table of contents",
            "please enable javascript", "report broken", "advertisement",
            "read latest chapters at", "visit novelbin", "support us on ko-fi",
        )
        return noise.none { lower == it || (para.length < 80 && lower.contains(it)) }
    }

    private fun extractGenericMangaImages(html: String, chapterUrl: String): List<String> {
        val baseUrl = runCatching {
            val uri = URI(chapterUrl)
            "${uri.scheme ?: "https"}://${uri.host}"
        }.getOrDefault("")
        val regex = Regex("""(?:data-src|data-lazy-src|src)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.findAll(html)
            .mapNotNull { resolveAbsoluteUrl(baseUrl, it.groupValues[1].trim()) }
            .filter { url ->
                val lower = url.lowercase().substringBefore('?')
                (lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                    lower.endsWith(".png") || lower.endsWith(".webp") ||
                    lower.endsWith(".avif")) &&
                    !lower.contains("avatar") && !lower.contains("logo") &&
                    !lower.contains("icon") && !lower.contains("spinner") &&
                    !lower.contains("loading") && !lower.contains("banner")
            }
            .distinct()
            .toList()
    }

    private fun resolveAbsoluteUrl(baseUrl: String, raw: String): String? {
        if (raw.isBlank() || raw.startsWith("data:", true) || raw.startsWith("javascript:", true)) return null
        return when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.startsWith("//") -> "https:$raw"
            baseUrl.isBlank() -> null
            raw.startsWith("/") -> "${baseUrl.trimEnd('/')}$raw"
            else -> "${baseUrl.trimEnd('/')}/$raw"
        }
    }

    private suspend fun getHtml(url: String): String = runCatching {
        val req = Request.Builder().url(url).get().build()
        client.executeWithRetry(req, maxAttempts = 2)
    }.getOrDefault("")

    private fun decodeEntities(input: String): String =
        input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lsquo;", "'")
            .replace("&rsquo;", "'")
            .replace("&ldquo;", "\"")
            .replace("&rdquo;", "\"")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")

    private fun stripTags(raw: String): String =
        decodeEntities(raw.replace(Regex("<[^>]+>"), " "))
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
                normC.startsWith(normT) || normT.startsWith(normC) -> 600 - abs(normC.length - normT.length)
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
}
