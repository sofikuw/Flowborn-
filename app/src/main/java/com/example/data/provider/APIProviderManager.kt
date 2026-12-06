package com.example.data.provider

import com.example.data.local.FeedCacheDao
import com.example.data.local.FeedCacheEntity
import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.CrossProviderMatchCandidate
import com.example.domain.model.CrossProviderResolution
import com.example.domain.model.DiscoverSort
import com.example.domain.model.HomeFeed
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderAuthState
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderHealthInfo
import com.example.domain.model.ProviderSwitchPhase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.util.concurrent.ConcurrentHashMap

data class ProviderUiToast(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false,
)

class APIProviderManager(
    private val aniListService: AniListService,
    private val malService: MyAnimeListService,
    private val kitsuService: KitsuService,
    val settingsManager: ProviderSettingsManager,
    private val feedCacheDao: FeedCacheDao,
    private val onProviderPrefsChanged: (suspend (preferred: ApiProvider, active: ApiProvider, autoFallback: Boolean) -> Unit)? = null,
    private val onCacheMetadataRemote: (suspend (MangaMedia) -> Unit)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = NetworkClient.json

    private val services: Map<ApiProvider, MetadataProviderService> = mapOf(
        ApiProvider.ANILIST to aniListService,
        ApiProvider.MAL to malService,
        ApiProvider.KITSU to kitsuService,
    )

    val healthMonitor = ProviderHealthMonitor(services)
    private val fallbackManager = ProviderFallbackManager(healthMonitor)

    private val _activeProvider = MutableStateFlow(ApiProvider.ANILIST)
    val activeProvider: StateFlow<ApiProvider> = _activeProvider.asStateFlow()

    private val _preferredProvider = MutableStateFlow(ApiProvider.ANILIST)
    val preferredProvider: StateFlow<ApiProvider> = _preferredProvider.asStateFlow()

    private val _autoFallbackEnabled = MutableStateFlow(true)
    val autoFallbackEnabled: StateFlow<Boolean> = _autoFallbackEnabled.asStateFlow()

    private val _switchPhase = MutableStateFlow<ProviderSwitchPhase>(ProviderSwitchPhase.Idle)
    val switchPhase: StateFlow<ProviderSwitchPhase> = _switchPhase.asStateFlow()

    private val _toast = MutableStateFlow<ProviderUiToast?>(null)
    val toast: StateFlow<ProviderUiToast?> = _toast.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<CrossProviderResolution.NeedsConfirmation?>(null)
    val pendingConfirmation: StateFlow<CrossProviderResolution.NeedsConfirmation?> = _pendingConfirmation.asStateFlow()

    val healthMap: StateFlow<Map<ApiProvider, ProviderHealthInfo>> = healthMonitor.healthMap
    val authStateMap: StateFlow<Map<ApiProvider, ProviderAuthState>> = settingsManager.authStateMap

    private data class CacheEntry<T>(val value: T, val timestampMs: Long)
    private val homeCache = ConcurrentHashMap<ApiProvider, CacheEntry<HomeFeed>>()
    private val discoverCache = ConcurrentHashMap<String, CacheEntry<List<MangaMedia>>>()
    private val detailsCache = ConcurrentHashMap<String, CacheEntry<MangaMedia>>()
    private val inFlightMutex = Mutex()
    private val inFlightHome = mutableMapOf<ApiProvider, CompletableDeferred<HomeFeed>>()
    private val inFlightDetails = mutableMapOf<String, CompletableDeferred<MangaMedia>>()

    private val freshTtlMs = 10L * 60L * 1000L
    private val switchMutex = Mutex()
    private var confirmationContinuation: ((MangaMedia?) -> Unit)? = null

    init {
        scope.launch {
            val saved = settingsManager.settingsFlow.first()
            _preferredProvider.value = saved.preferredProvider
            _activeProvider.value = saved.activeProvider
            _autoFallbackEnabled.value = saved.autoFallbackEnabled
            prewarmAllProviders(activeFirst = saved.activeProvider)
        }
    }

    private fun prewarmAllProviders(activeFirst: ApiProvider) {
        // 1. Immediately hydrate Room caches across all providers (fast local disk I/O, zero network)
        ApiProvider.entries.forEach { provider ->
            scope.launch {
                val cached = getCachedHomeFeed(provider)
                if (cached != null && cached.trending.isNotEmpty()) {
                    discoverCache.putIfAbsent(
                        "${provider.id}__ALL__TRENDING_1",
                        CacheEntry(cached.trending, System.currentTimeMillis()),
                    )
                }
            }
        }
        // 2. Defer inactive provider network warming so cold-start active feed + visible covers finish first
        ApiProvider.entries
            .filter { it != activeFirst }
            .forEachIndexed { idx, provider ->
                scope.launch {
                    delay(1800L + idx * 450L)
                    if (homeCache[provider] != null) return@launch
                    val started = System.currentTimeMillis()
                    runCatching { services[provider]!!.getHomeFeed() }
                        .onSuccess { live ->
                            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                            healthMonitor.recordSuccess(provider, elapsed)
                            saveHomeCache(provider, live)
                        }
                        .onFailure { err ->
                            healthMonitor.recordFailure(provider, err)
                        }
                }
            }
    }

    fun dismissToast() {
        _toast.value = null
    }

    fun postToast(message: String, isError: Boolean = false) {
        _toast.value = ProviderUiToast(message = message, isError = isError)
    }

    suspend fun switchProvider(
        target: ApiProvider,
        persistAsPreferred: Boolean = true,
        isAutoFallback: Boolean = false,
    ): Boolean = switchMutex.withLock {
        val previous = _activeProvider.value
        if (target == previous && !isAutoFallback) {
            return@withLock true
        }

        val warmCached = getCachedHomeFeed(target)?.takeIf { it.trending.isNotEmpty() }
        if (warmCached != null) {
            _switchPhase.value = ProviderSwitchPhase.Connecting(
                fromProvider = previous,
                toProvider = target,
                isAutoFallback = isAutoFallback,
            )
            delay(180L)
            _activeProvider.value = target
            settingsManager.setActiveProvider(target)
            if (persistAsPreferred) {
                _preferredProvider.value = target
                settingsManager.setPreferredProvider(target)
            }
            runCatching {
                onProviderPrefsChanged?.invoke(_preferredProvider.value, _activeProvider.value, _autoFallbackEnabled.value)
            }
            _switchPhase.value = ProviderSwitchPhase.Idle
            postToast(
                message = if (isAutoFallback) {
                    "Switched automatically to ${target.displayName}"
                } else {
                    "Switched to ${target.displayName}"
                },
                isError = false,
            )
            // Quietly refresh in background to keep data fresh and health updated
            scope.launch {
                val started = System.currentTimeMillis()
                runCatching { services[target]!!.getHomeFeed() }
                    .onSuccess { fresh ->
                        healthMonitor.recordSuccess(target, (System.currentTimeMillis() - started).coerceAtLeast(1L))
                        saveHomeCache(target, fresh)
                    }
            }
            return@withLock true
        }

        _switchPhase.value = ProviderSwitchPhase.Connecting(
            fromProvider = previous,
            toProvider = target,
            isAutoFallback = isAutoFallback,
        )

        return@withLock try {
            // Direct single-shot fetch without sequential checkHealth pre-roundtrip
            val start = System.currentTimeMillis()
            val service = services[target]!!
            val preloadedHome = service.getHomeFeed()
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            healthMonitor.recordSuccess(target, elapsed)
            saveHomeCache(target, preloadedHome)

            if (elapsed < 180L) delay(180L - elapsed)

            _activeProvider.value = target
            settingsManager.setActiveProvider(target)
            if (persistAsPreferred) {
                _preferredProvider.value = target
                settingsManager.setPreferredProvider(target)
            }
            runCatching {
                onProviderPrefsChanged?.invoke(_preferredProvider.value, _activeProvider.value, _autoFallbackEnabled.value)
            }

            _switchPhase.value = ProviderSwitchPhase.Idle
            postToast(
                message = if (isAutoFallback) {
                    "Switched automatically to ${target.displayName}"
                } else {
                    "Successfully switched to ${target.displayName}"
                },
                isError = false,
            )
            true
        } catch (err: Throwable) {
            healthMonitor.recordFailure(target, err)
            _activeProvider.value = previous
            _switchPhase.value = ProviderSwitchPhase.Idle
            postToast(
                message = "Could not connect to ${target.displayName}. Restored ${previous.displayName}.",
                isError = true,
            )
            false
        }
    }

    suspend fun setPreferredProviderOnly(provider: ApiProvider) {
        _preferredProvider.value = provider
        settingsManager.setPreferredProvider(provider)
        runCatching {
            onProviderPrefsChanged?.invoke(provider, _activeProvider.value, _autoFallbackEnabled.value)
        }
    }

    suspend fun restoreDefaultProvider(): Boolean = switchProvider(ApiProvider.ANILIST, persistAsPreferred = true)

    suspend fun setAutoFallbackEnabled(enabled: Boolean) {
        _autoFallbackEnabled.value = enabled
        settingsManager.setAutoFallbackEnabled(enabled)
        runCatching {
            onProviderPrefsChanged?.invoke(_preferredProvider.value, _activeProvider.value, enabled)
        }
    }

    suspend fun applyCloudPreferences(
        preferred: ApiProvider,
        active: ApiProvider,
        autoFallback: Boolean,
    ) {
        _preferredProvider.value = preferred
        _activeProvider.value = active
        _autoFallbackEnabled.value = autoFallback
        settingsManager.setPreferredProvider(preferred)
        settingsManager.setActiveProvider(active)
        settingsManager.setAutoFallbackEnabled(autoFallback)
    }

    suspend fun getCachedHomeFeed(provider: ApiProvider = _activeProvider.value): HomeFeed? =
        withContext(Dispatchers.IO) {
            homeCache[provider]?.value?.copy(isFromCache = true)
                ?: feedCacheDao.get("home_feed_${provider.id}")?.let { entity ->
                    runCatching {
                        json.decodeFromString<HomeFeed>(entity.jsonPayload).copy(isFromCache = true)
                    }.getOrNull()?.also { feed ->
                        homeCache[provider] = CacheEntry(feed, entity.updatedAt)
                    }
                }
        }

    suspend fun getHomeFeed(forceRefresh: Boolean = false): HomeFeed = withContext(Dispatchers.IO) {
        val current = _activeProvider.value
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            homeCache[current]?.let { entry ->
                if ((now - entry.timestampMs) < freshTtlMs) {
                    return@withContext entry.value
                }
            }
        }

        val (deferred, isOwner) = inFlightMutex.withLock {
            val existing = inFlightHome[current]
            if (existing != null) {
                existing to false
            } else {
                CompletableDeferred<HomeFeed>().also { inFlightHome[current] = it } to true
            }
        }

        if (!isOwner) return@withContext deferred.await()

        try {
            val result = fallbackManager.executeWithFallback(
                primary = current,
                autoFallbackEnabled = _autoFallbackEnabled.value,
            ) { candidate ->
                services[candidate]!!.getHomeFeed()
            }

            val feed = result.value.copy(isFromCache = false, provider = result.usedProvider)
            saveHomeCache(result.usedProvider, feed)

            if (result.usedProvider != current) {
                _activeProvider.value = result.usedProvider
                settingsManager.setActiveProvider(result.usedProvider)
                postToast(
                    message = "${current.displayName} unavailable — switched to ${result.usedProvider.displayName}",
                    isError = false,
                )
            }

            deferred.complete(feed)
            feed
        } catch (err: Throwable) {
            val offlineCached = getCachedHomeFeed(current)
                ?: ApiProvider.entries.firstNotNullOfOrNull { getCachedHomeFeed(it) }
            if (offlineCached != null && offlineCached.trending.isNotEmpty()) {
                val flagged = offlineCached.copy(isFromCache = true, isOfflineFallback = true)
                postToast("All providers offline — showing cached catalog", isError = true)
                deferred.complete(flagged)
                return@withContext flagged
            }
            deferred.completeExceptionally(err)
            throw err
        } finally {
            inFlightMutex.withLock { inFlightHome.remove(current) }
        }
    }

    suspend fun discoverManga(
        query: String = "",
        kind: MediaKind = MediaKind.ALL,
        genre: String? = null,
        sort: DiscoverSort = DiscoverSort.TRENDING,
        page: Int = 1,
    ): List<MangaMedia> = withContext(Dispatchers.IO) {
        val current = _activeProvider.value
        val cleanQuery = query.trim()
        val cacheKey = "${current.id}_${cleanQuery}_${kind.name}_${genre.orEmpty()}_${sort.name}_$page"
        val now = System.currentTimeMillis()

        discoverCache[cacheKey]?.let { entry ->
            if ((now - entry.timestampMs) < freshTtlMs) {
                return@withContext entry.value
            }
        }

        val result = try {
            fallbackManager.executeWithFallback(
                primary = current,
                autoFallbackEnabled = _autoFallbackEnabled.value,
            ) { candidate ->
                services[candidate]!!.discoverManga(cleanQuery, kind, genre, sort, page)
            }
        } catch (err: Throwable) {
            discoverCache[cacheKey]?.value?.let { cached ->
                postToast("Offline — showing cached search results", isError = true)
                return@withContext cached
            }
            throw err
        }

        if (result.usedProvider != current) {
            _activeProvider.value = result.usedProvider
            settingsManager.setActiveProvider(result.usedProvider)
            postToast("${current.displayName} unavailable — switched to ${result.usedProvider.displayName}")
        }

        if (result.value.isNotEmpty()) {
            discoverCache[cacheKey] = CacheEntry(result.value, now)
        }
        result.value
    }

    suspend fun getMangaDetails(
        mediaId: Int,
        forceRefresh: Boolean = false,
        preferredProviderOverride: ApiProvider? = null,
        preferredOriginalId: String? = null,
    ): MangaMedia = withContext(Dispatchers.IO) {
        val (inferredProvider, inferredOrigId) = MediaDataNormalizer.inferProviderAndOriginalId(mediaId)
        val targetProvider = preferredProviderOverride ?: inferredProvider
        val targetOriginalId = preferredOriginalId ?: inferredOrigId
        val cacheKey = "${targetProvider.id}_$targetOriginalId"
        val now = System.currentTimeMillis()

        if (!forceRefresh) {
            detailsCache[cacheKey]?.let { entry ->
                if ((now - entry.timestampMs) < freshTtlMs) {
                    return@withContext entry.value
                }
            }
        }

        val persistedCache = runCatching {
            feedCacheDao.get("details_$cacheKey")?.let { entity ->
                json.decodeFromString<MangaMedia>(entity.jsonPayload)
            }
        }.getOrNull()

        val (deferred, isOwner) = inFlightMutex.withLock {
            val existing = inFlightDetails[cacheKey]
            if (existing != null) {
                existing to false
            } else {
                CompletableDeferred<MangaMedia>().also { inFlightDetails[cacheKey] = it } to true
            }
        }

        if (!isOwner) return@withContext deferred.await()

        try {
            val active = _activeProvider.value
            val started = System.currentTimeMillis()
            val primaryAttempt = runCatching {
                services[targetProvider]!!.getDetails(targetOriginalId)
            }

            val loaded = if (primaryAttempt.isSuccess) {
                val media = primaryAttempt.getOrThrow()
                healthMonitor.recordSuccess(targetProvider, (System.currentTimeMillis() - started).coerceAtLeast(1L))
                media
            } else {
                val err = primaryAttempt.exceptionOrNull()!!
                healthMonitor.recordFailure(targetProvider, err)
                // If active provider differs or fallback enabled, attempt cross-provider resolution using cached/known metadata
                val anchor = persistedCache ?: detailsCache[cacheKey]?.value
                if (anchor != null && (_autoFallbackEnabled.value || active != targetProvider)) {
                    val altProvider = if (active != targetProvider) active
                    else fallbackManager.orderedFallbackChain(targetProvider).firstOrNull { it != targetProvider }
                    val resolved = altProvider?.let { crossResolveQuietly(anchor, it) }
                    resolved ?: persistedCache ?: throw err
                } else {
                    persistedCache ?: throw err
                }
            }

            saveDetailsCache(cacheKey, loaded)
            runCatching { onCacheMetadataRemote?.invoke(loaded) }
            deferred.complete(loaded)
            loaded
        } catch (err: Throwable) {
            if (persistedCache != null) {
                deferred.complete(persistedCache)
                return@withContext persistedCache
            }
            deferred.completeExceptionally(err)
            throw err
        } finally {
            inFlightMutex.withLock { inFlightDetails.remove(cacheKey) }
        }
    }

    suspend fun resolveAcrossProvider(
        source: MangaMedia,
        targetProvider: ApiProvider,
    ): CrossProviderResolution = withContext(Dispatchers.IO) {
        if (source.provider == targetProvider) {
            return@withContext CrossProviderResolution.Matched(source, 1.0f)
        }
        val knownId = source.externalIds.idFor(targetProvider)
        if (!knownId.isNullOrBlank()) {
            val direct = runCatching { services[targetProvider]!!.getDetails(knownId) }.getOrNull()
            if (direct != null) {
                val merged = direct.copy(externalIds = direct.externalIds.mergedWith(source.externalIds))
                return@withContext CrossProviderResolution.Matched(merged, 1.0f)
            }
        }
        val candidates = runCatching {
            services[targetProvider]!!.searchByTitle(source.displayTitle, limit = 8)
        }.getOrDefault(emptyList())

        val resolution = CrossProviderMatcher.resolveMatch(source, targetProvider, candidates)
        if (resolution is CrossProviderResolution.Matched) {
            val full = runCatching {
                services[targetProvider]!!.getDetails(resolution.media.originalId)
            }.getOrDefault(resolution.media)
            CrossProviderResolution.Matched(
                full.copy(externalIds = full.externalIds.mergedWith(source.externalIds)),
                resolution.confidence,
            )
        } else {
            resolution
        }
    }

    fun requestMatchConfirmation(
        confirmation: CrossProviderResolution.NeedsConfirmation,
        onChosen: (MangaMedia?) -> Unit,
    ) {
        confirmationContinuation = onChosen
        _pendingConfirmation.value = confirmation
    }

    fun submitMatchConfirmation(chosen: CrossProviderMatchCandidate?) {
        _pendingConfirmation.value = null
        confirmationContinuation?.invoke(chosen?.media)
        confirmationContinuation = null
    }

    suspend fun testConnection(provider: ApiProvider): ProviderHealthInfo =
        healthMonitor.testConnection(provider)

    suspend fun retryProvider(provider: ApiProvider): ProviderHealthInfo {
        val result = healthMonitor.testConnection(provider)
        if (result.status != ProviderConnectionStatus.OFFLINE) {
            postToast("${provider.displayName} is ${result.status.label} (${result.latencyMs ?: 0}ms)")
        } else {
            postToast("${provider.displayName} still offline: ${result.lastError ?: "unreachable"}", isError = true)
        }
        return result
    }

    suspend fun clearAllCaches() = withContext(Dispatchers.IO) {
        homeCache.clear()
        discoverCache.clear()
        detailsCache.clear()
        feedCacheDao.clearAll()
    }

    private suspend fun crossResolveQuietly(source: MangaMedia, target: ApiProvider): MangaMedia? {
        return when (val res = resolveAcrossProvider(source, target)) {
            is CrossProviderResolution.Matched -> res.media
            else -> null
        }
    }

    private suspend fun saveHomeCache(provider: ApiProvider, feed: HomeFeed) {
        val now = System.currentTimeMillis()
        val clean = feed.copy(isFromCache = false, provider = provider)
        homeCache[provider] = CacheEntry(clean, now)
        if (clean.trending.isNotEmpty()) {
            discoverCache["${provider.id}__ALL__TRENDING_1"] = CacheEntry(clean.trending, now)
        }
        if (clean.manhwa.size >= 10) {
            discoverCache["${provider.id}__MANHWA__TRENDING_1"] = CacheEntry(clean.manhwa, now)
        }
        if (clean.lightNovels.size >= 10) {
            discoverCache["${provider.id}__LIGHT_NOVEL__TRENDING_1"] = CacheEntry(clean.lightNovels, now)
        }
        if (clean.topRated.size >= 10) {
            discoverCache["${provider.id}__ALL__TOP_RATED_1"] = CacheEntry(clean.topRated, now)
        }
        runCatching {
            feedCacheDao.upsert(
                FeedCacheEntity(
                    cacheKey = "home_feed_${provider.id}",
                    jsonPayload = json.encodeToString(clean),
                    updatedAt = now,
                )
            )
        }
    }

    private suspend fun saveDetailsCache(cacheKey: String, media: MangaMedia) {
        val now = System.currentTimeMillis()
        detailsCache[cacheKey] = CacheEntry(media, now)
        runCatching {
            feedCacheDao.upsert(
                FeedCacheEntity(
                    cacheKey = "details_$cacheKey",
                    jsonPayload = json.encodeToString(media),
                    updatedAt = now,
                )
            )
        }
    }
}
