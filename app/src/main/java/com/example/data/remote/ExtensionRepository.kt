package com.example.data.remote

import com.example.data.local.SettingsPreferences
import com.example.domain.model.MediaKind
import com.example.domain.model.SourceExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.system.measureTimeMillis

data class SourceHealth(
    val sourceId: String,
    val isReachable: Boolean,
    val latencyMs: Long,
)

class ExtensionRepository(
    private val client: OkHttpClient,
    private val settingsPreferences: SettingsPreferences,
    private val everythingMoeRepository: EverythingMoeRepository,
    private val multiSourceMangaRepository: MultiSourceMangaRepository,
) {
    private val catalogMetadataProviders = listOf(
        SourceExtension(
            id = "anilist_catalog",
            name = "AniList Manga & LN Index",
            subtitle = "Primary metadata, trailers, continuations & story relations",
            supportedKinds = listOf(MediaKind.MANGA, MediaKind.MANHWA, MediaKind.MANHUA, MediaKind.LIGHT_NOVEL),
            language = "Global",
            isEnabled = true,
            baseUrl = "https://graphql.anilist.co",
            tags = listOf("Built-in", "Catalog"),
            fromEverythingMoe = false,
        ),
        SourceExtension(
            id = "jikan_manga",
            name = "MyAnimeList / Jikan Index",
            subtitle = "Resilient metadata mirror for Manga, Manhwa & Light Novels",
            supportedKinds = listOf(MediaKind.MANGA, MediaKind.MANHWA, MediaKind.MANHUA, MediaKind.LIGHT_NOVEL),
            language = "Global",
            isEnabled = true,
            baseUrl = "https://api.jikan.moe/v4/top/manga?limit=1",
            tags = listOf("Built-in", "Fallback"),
            fromEverythingMoe = false,
        ),
    )

    private val scrapedState = MutableStateFlow<List<SourceExtension>>(emptyList())

    val sourcesFlow: Flow<List<SourceExtension>> = combine(
        settingsPreferences.settingsFlow,
        scrapedState,
    ) { settings, scraped ->
        val nativeDomains = multiSourceMangaRepository.nativeSources.mapNotNull { src ->
            src.baseUrl.substringAfter("://").substringBefore('/').removePrefix("www.").removePrefix("api.").lowercase()
                .takeIf { it.isNotBlank() }
        }
        val filteredScraped = scraped.filterNot { src ->
            nativeDomains.any { d -> src.baseUrl.contains(d, ignoreCase = true) }
        }
        val merged = (multiSourceMangaRepository.nativeSources + catalogMetadataProviders + filteredScraped)
            .distinctBy { it.id }
        merged.map { src ->
            src.copy(isEnabled = src.id !in settings.disabledSources)
        }
    }

    suspend fun loadEverythingMoeSources(forceRefresh: Boolean = false): List<SourceExtension> {
        if (!forceRefresh && scrapedState.value.isEmpty()) {
            val cached = everythingMoeRepository.getCachedSources()
            if (cached.isNotEmpty()) {
                scrapedState.value = cached
            }
        }
        val fresh = everythingMoeRepository.scrapeSources(forceRefresh = forceRefresh)
        if (fresh.isNotEmpty()) {
            scrapedState.value = fresh
        }
        return scrapedState.value
    }

    fun resolveExtractorId(source: SourceExtension): String? =
        everythingMoeRepository.resolveNativeExtractorId(source)

    suspend fun toggleSource(sourceId: String, enabled: Boolean) {
        settingsPreferences.toggleSource(sourceId, enabled)
    }

    suspend fun checkHealth(source: SourceExtension): SourceHealth = withContext(Dispatchers.IO) {
        var reachable = false
        val latency = measureTimeMillis {
            reachable = runCatching {
                val req = Request.Builder().url(source.baseUrl).get().build()
                client.newCall(req).execute().use { it.code < 500 }
            }.getOrDefault(false)
        }
        SourceHealth(sourceId = source.id, isReachable = reachable, latencyMs = latency)
    }
}
