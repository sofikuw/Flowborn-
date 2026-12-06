package com.example.data.remote

import com.example.data.local.FeedCacheDao
import com.example.data.local.FeedCacheEntity
import com.example.domain.model.MediaKind
import com.example.domain.model.SourceExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

@Serializable
private data class CachedEverythingMoePayload(
    val sources: List<SourceExtension>,
    val syncedAtMs: Long,
)

class EverythingMoeRepository(
    private val client: OkHttpClient,
    private val feedCacheDao: FeedCacheDao,
) {
    private val json = NetworkClient.json
    private val memCache = ConcurrentHashMap<String, CachedEverythingMoePayload>()
    private val cacheTtlMs = 30L * 60L * 1000L

    suspend fun getCachedSources(): List<SourceExtension> = withContext(Dispatchers.IO) {
        memCache[CACHE_KEY]?.sources
            ?: feedCacheDao.get(CACHE_KEY)?.let { entity ->
                runCatching {
                    json.decodeFromString<CachedEverythingMoePayload>(entity.jsonPayload)
                }.getOrNull()?.also { payload ->
                    memCache[CACHE_KEY] = payload
                }?.sources
            }.orEmpty()
    }

    suspend fun scrapeSources(forceRefresh: Boolean = false): List<SourceExtension> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                memCache[CACHE_KEY]?.let { cached ->
                    if ((now - cached.syncedAtMs) < cacheTtlMs && cached.sources.isNotEmpty()) {
                        return@withContext cached.sources
                    }
                }
            }

            val html = runCatching {
                val req = Request.Builder().url(ROOT_URL).get().build()
                client.executeWithRetry(req, maxAttempts = 2)
            }.getOrNull()

            val scraped = if (!html.isNullOrBlank()) {
                parseRootDirectory(html)
            } else {
                emptyList()
            }

            val finalSources = if (scraped.isNotEmpty()) {
                scraped
            } else {
                getCachedSources()
            }

            if (finalSources.isNotEmpty()) {
                val payload = CachedEverythingMoePayload(finalSources, now)
                memCache[CACHE_KEY] = payload
                runCatching {
                    feedCacheDao.upsert(
                        FeedCacheEntity(
                            cacheKey = CACHE_KEY,
                            jsonPayload = json.encodeToString(payload),
                            updatedAt = now,
                        )
                    )
                }
            }
            finalSources
        }

    internal fun parseRootDirectory(html: String): List<SourceExtension> {
        val sections = listOf(
            "sec-manga" to MediaKind.MANGA,
            "sec-manhwa" to MediaKind.MANHWA,
            "sec-manhua" to MediaKind.MANHUA,
            "sec-novel" to MediaKind.LIGHT_NOVEL,
        )

        val collected = mutableListOf<SourceExtension>()
        for ((secId, kind) in sections) {
            val slice = extractSectionSlice(html, secId)
            if (slice.isNotBlank()) {
                collected += parseSectionItems(slice, kind)
            }
        }

        // Also parse embedded JSON / JS directory entries if EverythingMoe serves dynamic data
        collected += parseEmbeddedJsonEntries(html)

        // Generic HTML directory fallback for mirror pages
        if (collected.isEmpty()) {
            collected += parseHtmlDirectory(html, MediaKind.MANGA)
        }

        return collected
            .distinctBy { normalizeHost(it.baseUrl) }
            .filterNot { isAnimeOrOfficialPaywallSite(it.name, it.baseUrl, it.subtitle) }
    }

    private fun extractSectionSlice(html: String, secId: String): String {
        val marker = "id=\"$secId\""
        val start = html.indexOf(marker)
        if (start == -1) return ""
        val nextSec = html.indexOf("id=\"sec-", start + marker.length)
            .let { if (it == -1) html.length else it }
        return html.substring(start, nextSec)
    }

    private fun parseSectionItems(sectionHtml: String, kind: MediaKind): List<SourceExtension> {
        val items = mutableListOf<SourceExtension>()
        val chunks = sectionHtml.split("class=\"section-item\"")
        for (i in 1 until chunks.size) {
            val currentTagAttrs = chunks[i - 1].substringAfterLast('<')
            val block = "$currentTagAttrs class=\"section-item\"" + chunks[i].take(900)

            val rank = RANK_REGEX.find(currentTagAttrs)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val dataFilter = FILTER_REGEX.find(currentTagAttrs)?.groupValues?.getOrNull(1).orEmpty()

            if (dataFilter.contains("Licensed", ignoreCase = true) ||
                dataFilter.contains("18+", ignoreCase = true)
            ) {
                continue
            }

            val linkMatch = DATA_LINK_REGEX.find(block) ?: continue
            val rawUrl = linkMatch.groupValues[1].trim()
            val name = stripHtmlTags(linkMatch.groupValues[2])
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(44)

            if (name.isBlank() || isIgnoredDirectoryUrl(rawUrl)) continue
            if (isAnimeOrOfficialPaywallSite(name, rawUrl, dataFilter)) continue

            val resolvedNative = resolveNativeExtractorIdForHost(rawUrl)
            val tags = buildList {
                add("EverythingMoe")
                add(kind.badge)
                if (resolvedNative != null) add("In-App Native")
                if (dataFilter.isNotBlank()) {
                    dataFilter.split(',').map { it.trim() }.filter { it.isNotBlank() }.take(2).forEach {
                        add(it)
                    }
                }
            }.distinct()

            val subtitle = buildString {
                if (dataFilter.isNotBlank()) {
                    append(dataFilter)
                } else {
                    append("${kind.label} in-app reader")
                }
                append(" • EverythingMoe #${rank ?: "top"}")
            }

            items += SourceExtension(
                id = "em_${normalizeHost(rawUrl).replace(Regex("[^a-z0-9]"), "_")}",
                name = name,
                subtitle = subtitle,
                supportedKinds = listOf(kind),
                language = "Multi / EN",
                isEnabled = true,
                baseUrl = cleanBaseUrl(rawUrl),
                rank = rank,
                tags = tags,
                fromEverythingMoe = true,
            )
        }
        return items
    }

    private fun parseEmbeddedJsonEntries(html: String): List<SourceExtension> {
        val entries = mutableListOf<SourceExtension>()
        val jsonItemRegex = Regex(
            """\{[^{}]*"name"\s*:\s*"([^"]{2,44})"[^{}]*"link"\s*:\s*"(https?://[^"]+)"[^{}]*\}""",
            RegexOption.IGNORE_CASE,
        )
        var counter = 1
        for (match in jsonItemRegex.findAll(html)) {
            val rawBlock = match.value
            val name = match.groupValues[1].trim()
            val rawUrl = match.groupValues[2].replace("\\/", "/").trim()
            if (isIgnoredDirectoryUrl(rawUrl) || isAnimeOrOfficialPaywallSite(name, rawUrl, rawBlock)) continue
            val kind = when {
                rawBlock.contains("novel", ignoreCase = true) -> MediaKind.LIGHT_NOVEL
                rawBlock.contains("manhwa", ignoreCase = true) -> MediaKind.MANHWA
                rawBlock.contains("manhua", ignoreCase = true) -> MediaKind.MANHUA
                else -> MediaKind.MANGA
            }
            entries += SourceExtension(
                id = "em_${normalizeHost(rawUrl).replace(Regex("[^a-z0-9]"), "_")}",
                name = name,
                subtitle = "${kind.label} in-app reader • EverythingMoe directory",
                supportedKinds = listOf(kind),
                language = "Multi / EN",
                isEnabled = true,
                baseUrl = cleanBaseUrl(rawUrl),
                rank = counter++,
                tags = listOf("EverythingMoe", kind.badge, "In-App"),
                fromEverythingMoe = true,
            )
        }
        return entries
    }

    internal fun parseHtmlDirectory(html: String, kind: MediaKind): List<SourceExtension> {
        val results = mutableListOf<SourceExtension>()
        val anchorRegex = Regex(
            """<a\b[^>]*href=["'](https?://[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )

        var rankCounter = 1
        for (match in anchorRegex.findAll(html)) {
            val rawUrl = match.groupValues[1].trim()
            val innerHtml = match.groupValues[2]
            if (isIgnoredDirectoryUrl(rawUrl)) continue

            val cleanTitle = stripHtmlTags(innerHtml).take(48)
            val hostLabel = runCatching { URI(rawUrl).host?.removePrefix("www.") }.getOrNull().orEmpty()
            val name = cleanTitle.takeIf { it.length in 2..40 && !it.startsWith("http", true) }
                ?: hostLabel.substringBefore('.').replaceFirstChar { it.uppercase() }

            if (name.isBlank() || isAnimeOrOfficialPaywallSite(name, rawUrl, "")) continue

            results += SourceExtension(
                id = "em_${normalizeHost(rawUrl).replace(Regex("[^a-z0-9]"), "_")}",
                name = name,
                subtitle = "${kind.label} in-app reader source",
                supportedKinds = listOf(kind),
                language = "Multi / EN",
                isEnabled = true,
                baseUrl = cleanBaseUrl(rawUrl),
                rank = rankCounter++,
                tags = listOf("EverythingMoe", kind.badge),
                fromEverythingMoe = true,
            )
        }
        return results.distinctBy { normalizeHost(it.baseUrl) }
    }

    fun resolveNativeExtractorId(source: SourceExtension): String? =
        resolveNativeExtractorIdForHost(source.baseUrl)

    fun resolveNativeExtractorIdForHost(urlOrHost: String): String? {
        val host = normalizeHost(urlOrHost)
        return when {
            host.contains("mangadex") -> MultiSourceMangaRepository.SOURCE_MANGADEX
            host.contains("weebcentral") -> MultiSourceMangaRepository.SOURCE_WEEBCENTRAL
            host.contains("mangapill") -> MultiSourceMangaRepository.SOURCE_MANGAPILL
            host.contains("asura") -> MultiSourceMangaRepository.SOURCE_ASURA
            host.contains("bato") -> MultiSourceMangaRepository.SOURCE_BATO
            host.contains("mangakatana") -> MultiSourceMangaRepository.SOURCE_MANGAKATANA
            host.contains("manhwatop") -> MultiSourceMangaRepository.SOURCE_MANHWATOP
            host.contains("dynasty") -> MultiSourceMangaRepository.SOURCE_DYNASTY
            host.contains("novelbin") -> MultiSourceMangaRepository.SOURCE_NOVELBIN
            host.contains("freewebnovel") -> MultiSourceMangaRepository.SOURCE_FREEWEBNOVEL
            host.contains("novelbuddy") -> MultiSourceMangaRepository.SOURCE_NOVELBUDDY
            host.contains("royalroad") -> MultiSourceMangaRepository.SOURCE_ROYALROAD
            host.contains("wtr-lab") -> MultiSourceMangaRepository.SOURCE_WTRLAB
            else -> null
        }
    }

    fun buildSearchUrl(source: SourceExtension, titleQuery: String): String {
        val cleanBase = source.baseUrl.trimEnd('/')
        val q = URLEncoder.encode(titleQuery.trim(), "UTF-8")
        val host = runCatching { URI(cleanBase).host.orEmpty().lowercase() }.getOrDefault("")
        return when {
            host.contains("mangadex") -> "$cleanBase/titles?q=$q"
            host.contains("comix.to") -> "$cleanBase/browser?keyword=$q"
            host.contains("weebcentral") -> "$cleanBase/search?text=$q"
            host.contains("mangafire") -> "$cleanBase/filter?keyword=$q"
            host.contains("mangapill") -> "$cleanBase/search?q=$q"
            host.contains("mangakatana") -> "$cleanBase/?search=$q&search_by=book_name"
            host.contains("mangataro") -> "$cleanBase/?s=$q"
            host.contains("mangahub") -> "$cleanBase/search?q=$q"
            host.contains("dynasty") -> "$cleanBase/search?q=$q"
            host.contains("bato") -> "$cleanBase/v3x-search?word=$q"
            host.contains("manhwatop") || host.contains("toonily") || host.contains("likemanga") ->
                "$cleanBase/?s=$q&post_type=wp-manga"
            host.contains("asura") -> "$cleanBase/series?name=$q"
            host.contains("novelbin") -> "$cleanBase/search?keyword=$q"
            host.contains("freewebnovel") -> "$cleanBase/search?searchkey=$q"
            host.contains("novelbuddy") -> "$cleanBase/search?q=$q"
            host.contains("royalroad") -> "$cleanBase/fictions/search?title=$q"
            host.contains("novelupdates") -> "$cleanBase/series-finder/?sf=1&sh=$q"
            host.contains("baka-tsuki") -> "$cleanBase/project/index.php?search=$q"
            host.contains("wtr-lab") -> "$cleanBase/en/search?keyword=$q"
            host.contains("novelcool") -> "$cleanBase/search/?name=$q"
            else -> "$cleanBase/?s=$q"
        }
    }

    private fun stripHtmlTags(input: String): String =
        input
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun cleanBaseUrl(url: String): String =
        runCatching {
            val uri = URI(url)
            "${uri.scheme ?: "https"}://${uri.host}"
        }.getOrDefault(url.trimEnd('/'))

    private fun normalizeHost(url: String): String =
        runCatching { URI(url).host?.removePrefix("www.")?.lowercase() }.getOrNull() ?: url.lowercase()

    private fun isIgnoredDirectoryUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("everythingmoe.com") ||
            lower.contains("discord.") ||
            lower.contains("reddit.com") ||
            lower.contains("twitter.com") ||
            lower.contains("x.com") ||
            lower.contains("ko-fi.com") ||
            lower.contains("patreon.com") ||
            lower.contains("cloudflare") ||
            lower.contains("googleapis") ||
            lower.contains("gstatic") ||
            lower.contains("play.google.com") ||
            lower.contains("apps.apple.com")
    }

    private fun isAnimeOrOfficialPaywallSite(name: String, url: String, meta: String): Boolean {
        val combined = "$name $url $meta".lowercase()
        val blockedKeywords = listOf(
            "anime", "aniwatch", "hianime", "gogoanime", "zoro.", "9anime", "miruro",
            "animepahe", "crunchyroll", "nyaa", "hentai", "hanime", "nhentai", "rule34",
            "jav", "eroge", "visual novel", "vndb", "streaming", "episode", "donghua",
            "yaoi.me", "toon18x", "fucknovelpia",
            "mangaplus", "shueisha", "viz.com", "shonenjump", "kmanga", "kodansha",
            "azuki", "comikey", "bookwalker", "j-novel", "yenpress", "sevenseas",
            "kobo.com", "rakuten", "webtoons.com", "tapas.io", "tappytoon", "lezhin",
            "toomics", "manta.net", "pocketcomics", "inkr", "bilibili", "kakaopage",
            "piccoma", "amazon.", "kindle", "official", "licensed", "paywall", "store",
        )
        return blockedKeywords.any { combined.contains(it) }
    }

    companion object {
        private const val CACHE_KEY = "everythingmoe_sources_v4"
        private const val ROOT_URL = "https://everythingmoe.com/"

        private val RANK_REGEX = Regex("""data-rank=["'](\d+)["']""", RegexOption.IGNORE_CASE)
        private val FILTER_REGEX = Regex("""data-filter=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        private val DATA_LINK_REGEX = Regex(
            """data-link=["'](https?://[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
    }
}
