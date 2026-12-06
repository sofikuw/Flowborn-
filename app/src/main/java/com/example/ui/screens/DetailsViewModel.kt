package com.example.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.HistoryEntity
import com.example.data.local.LibraryEntity
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.provider.APIProviderManager
import com.example.data.provider.TrackerSyncManager
import com.example.data.remote.EverythingMoeRepository
import com.example.data.remote.ExtensionRepository
import com.example.data.remote.MultiSourceMangaRepository
import com.example.domain.model.ApiProvider
import com.example.domain.model.ChapterInfo
import com.example.domain.model.CrossProviderResolution
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderHealthInfo
import com.example.domain.model.ReadingStatus
import com.example.domain.model.SourceExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailsUiState(
    val isLoading: Boolean = true,
    val media: MangaMedia? = null,
    val activeProvider: ApiProvider = ApiProvider.ANILIST,
    val activeHealth: ProviderHealthInfo? = null,
    val isResolvingProvider: Boolean = false,
    val isSaved: Boolean = false,
    val readingStatus: ReadingStatus = ReadingStatus.PLAN_TO_READ,
    val chaptersRead: Int = 0,
    val connectedTrackers: List<ApiProvider> = emptyList(),
    val isSyncingTrackers: Boolean = false,
    val history: HistoryEntity? = null,
    val chapters: List<ChapterInfo> = emptyList(),
    val isChaptersLoading: Boolean = false,
    val activeSourceId: String = MultiSourceMangaRepository.SOURCE_MANGADEX,
    val activeSourceName: String = "MangaDex",
    val matchedSourceTitle: String? = null,
    val sortAscending: Boolean = false,
    val nativeSources: List<SourceExtension> = emptyList(),
    val everythingMoeSources: List<SourceExtension> = emptyList(),
    val errorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModel(
    private val mediaId: Int,
    private val providerId: String? = null,
    private val originalId: String? = null,
    private val apiProviderManager: APIProviderManager,
    private val trackerSyncManager: TrackerSyncManager,
    private val multiSourceMangaRepository: MultiSourceMangaRepository,
    private val everythingMoeRepository: EverythingMoeRepository,
    private val libraryRepository: LibraryRepository,
    private val extensionRepository: ExtensionRepository,
    private val settingsPreferences: SettingsPreferences,
) : ViewModel() {

    private val mediaState = MutableStateFlow<MangaMedia?>(null)
    private val loadingState = MutableStateFlow(true)
    private val resolvingProviderState = MutableStateFlow(false)
    private val syncingTrackerState = MutableStateFlow(false)
    private val chaptersState = MutableStateFlow<List<ChapterInfo>>(emptyList())
    private val chaptersLoadingState = MutableStateFlow(false)
    private val activeSourceIdState = MutableStateFlow(MultiSourceMangaRepository.SOURCE_MANGADEX)
    private val activeSourceNameState = MutableStateFlow("MangaDex")
    private val matchedTitleState = MutableStateFlow<String?>(null)
    private val sortAscState = MutableStateFlow(false)
    private val errorState = MutableStateFlow<String?>(null)

    private val libraryEntryFlow = mediaState.flatMapLatest { media ->
        if (media != null) {
            libraryRepository.observeEntryForMedia(media)
        } else {
            libraryRepository.observeEntry(mediaId)
        }
    }

    private val historyFlow = mediaState.flatMapLatest { media ->
        if (media != null) {
            libraryRepository.observeHistoryForMedia(media)
        } else {
            libraryRepository.observeHistoryForMedia(mediaId)
        }
    }

    private val chapterMetaFlow = combine(
        chaptersState,
        chaptersLoadingState,
        activeSourceIdState,
        activeSourceNameState,
        matchedTitleState,
        sortAscState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ChapterMetaState(
            chapters = values[0] as List<ChapterInfo>,
            isLoading = values[1] as Boolean,
            sourceId = values[2] as String,
            sourceName = values[3] as String,
            matchedTitle = values[4] as String?,
            sortAsc = values[5] as Boolean,
        )
    }

    private val providerMetaFlow = combine(
        apiProviderManager.activeProvider,
        apiProviderManager.healthMap,
        resolvingProviderState,
        apiProviderManager.authStateMap,
        syncingTrackerState,
    ) { active, healthMap, resolving, authMap, syncing ->
        ProviderMetaState(
            active = active,
            health = healthMap[active],
            resolving = resolving,
            connected = ApiProvider.entries.filter { authMap[it]?.isAuthenticated == true },
            syncing = syncing,
        )
    }

    val uiState: StateFlow<DetailsUiState> = combine(
        mediaState,
        loadingState,
        libraryEntryFlow,
        historyFlow,
        chapterMetaFlow,
        extensionRepository.sourcesFlow,
        providerMetaFlow,
        errorState,
    ) { values ->
        val media = values[0] as MangaMedia?
        val isLoading = values[1] as Boolean
        val savedEntry = values[2] as LibraryEntity?
        val history = values[3] as HistoryEntity?
        val chMeta = values[4] as ChapterMetaState
        @Suppress("UNCHECKED_CAST")
        val allSources = values[5] as List<SourceExtension>
        val provMeta = values[6] as ProviderMetaState
        val error = values[7] as String?

        val orderedChapters = if (chMeta.sortAsc) chMeta.chapters.reversed() else chMeta.chapters
        val kind = media?.kind ?: MediaKind.MANGA
        val nativeSources = allSources.filter { src ->
            multiSourceMangaRepository.isNativeSource(src.id) &&
                src.isEnabled &&
                if (kind == MediaKind.LIGHT_NOVEL) {
                    MediaKind.LIGHT_NOVEL in src.supportedKinds
                } else {
                    MediaKind.LIGHT_NOVEL !in src.supportedKinds
                }
        }
        val matchingEmSources = allSources.filter { src ->
            src.fromEverythingMoe && src.isEnabled && (
                kind in src.supportedKinds ||
                    (kind == MediaKind.MANHUA && MediaKind.MANGA in src.supportedKinds) ||
                    kind == MediaKind.ALL
                )
        }

        DetailsUiState(
            isLoading = isLoading,
            media = media,
            activeProvider = provMeta.active,
            activeHealth = provMeta.health,
            isResolvingProvider = provMeta.resolving,
            isSaved = savedEntry != null,
            readingStatus = ReadingStatus.fromKey(savedEntry?.readingStatus),
            chaptersRead = savedEntry?.chaptersRead ?: 0,
            connectedTrackers = provMeta.connected,
            isSyncingTrackers = provMeta.syncing,
            history = history,
            chapters = orderedChapters,
            isChaptersLoading = chMeta.isLoading,
            activeSourceId = chMeta.sourceId,
            activeSourceName = chMeta.sourceName,
            matchedSourceTitle = chMeta.matchedTitle,
            sortAscending = chMeta.sortAsc,
            nativeSources = nativeSources,
            everythingMoeSources = matchingEmSources,
            errorMessage = error,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DetailsUiState(),
        )

    init {
        loadDetails(forceRefresh = false)
        viewModelScope.launch {
            runCatching { extensionRepository.loadEverythingMoeSources(forceRefresh = false) }
        }
        viewModelScope.launch {
            apiProviderManager.activeProvider
                .drop(1)
                .collect { targetProvider ->
                    val current = mediaState.value ?: return@collect
                    if (current.provider != targetProvider) {
                        resolveMediaForProvider(current, targetProvider)
                    }
                }
        }
    }

    fun retry() {
        loadDetails(forceRefresh = true)
    }

    fun syncMetadataToActiveProvider() {
        val current = mediaState.value ?: return
        val target = apiProviderManager.activeProvider.value
        if (current.provider == target) return
        viewModelScope.launch {
            resolveMediaForProvider(current, target)
        }
    }

    fun syncCurrentToTrackers() {
        val media = mediaState.value ?: return
        viewModelScope.launch {
            syncingTrackerState.value = true
            val existing = libraryRepository.observeEntryForMedia(media).first()
            if (existing == null) {
                libraryRepository.setReadingStatus(media, ReadingStatus.READING)
            }
            val updated = libraryRepository.observeEntryForMedia(media).first()
            if (updated != null) {
                val pushed = trackerSyncManager.pushEntryToAllConnected(updated)
                apiProviderManager.postToast(
                    if (pushed > 0) "Synced \"${media.displayTitle}\" to $pushed tracker(s)"
                    else "Connect AniList, MAL, or Kitsu in Settings to sync",
                    isError = pushed == 0,
                )
            }
            syncingTrackerState.value = false
        }
    }

    fun selectNativeSource(sourceId: String) {
        val media = mediaState.value ?: return
        activeSourceIdState.value = sourceId
        activeSourceNameState.value = multiSourceMangaRepository.displayNameFor(sourceId)
        loadChaptersForMedia(media = media, preferredSourceId = sourceId, forceRefresh = true)
    }

    fun selectEverythingMoeSource(source: SourceExtension) {
        val media = mediaState.value ?: return
        val mapped = extensionRepository.resolveExtractorId(source)
        if (mapped != null) {
            selectNativeSource(mapped)
            return
        }
        viewModelScope.launch {
            activeSourceIdState.value = source.id
            activeSourceNameState.value = source.name
            chaptersLoadingState.value = true
            val settings = settingsPreferences.settingsFlow.first()
            val match = runCatching {
                multiSourceMangaRepository.findChaptersForEverythingMoeSource(
                    source = source,
                    everythingMoeRepository = everythingMoeRepository,
                    title = media.displayTitle,
                    altTitle = media.titleRomaji,
                    kind = media.kind,
                    language = settings.preferredLanguage,
                    forceRefresh = true,
                )
            }.getOrNull()

            if (match != null) {
                activeSourceIdState.value = match.sourceId
                activeSourceNameState.value = source.name
                chaptersState.value = match.chapters
                matchedTitleState.value = match.matchedTitle
            } else {
                chaptersState.value = emptyList()
                matchedTitleState.value = null
            }
            chaptersLoadingState.value = false
        }
    }

    fun toggleSave() {
        val current = mediaState.value ?: return
        viewModelScope.launch {
            libraryRepository.toggleSave(current)
        }
    }

    fun updateReadingStatus(status: ReadingStatus) {
        val current = mediaState.value ?: return
        viewModelScope.launch {
            libraryRepository.setReadingStatus(current, status)
        }
    }

    fun toggleSortOrder() {
        sortAscState.value = !sortAscState.value
    }

    private fun loadDetails(forceRefresh: Boolean) {
        viewModelScope.launch {
            loadingState.value = mediaState.value == null
            errorState.value = null

            val overrideProvider = providerId?.let { ApiProvider.fromId(it) }
            runCatching {
                apiProviderManager.getMangaDetails(
                    mediaId = mediaId,
                    forceRefresh = forceRefresh,
                    preferredProviderOverride = overrideProvider,
                    preferredOriginalId = originalId,
                )
            }.onSuccess { details ->
                mediaState.value = details
                loadingState.value = false
                if (details.kind == MediaKind.LIGHT_NOVEL) {
                    activeSourceIdState.value = MultiSourceMangaRepository.SOURCE_NOVELBIN
                    activeSourceNameState.value = "NovelBin"
                    loadChaptersForMedia(
                        media = details,
                        preferredSourceId = MultiSourceMangaRepository.SOURCE_NOVELBIN,
                        forceRefresh = forceRefresh,
                    )
                } else {
                    loadChaptersForMedia(
                        media = details,
                        preferredSourceId = null,
                        forceRefresh = forceRefresh,
                    )
                }
            }.onFailure {
                loadingState.value = false
                if (mediaState.value == null) {
                    errorState.value = "Unable to load details right now. Tap retry."
                }
            }
        }
    }

    private suspend fun resolveMediaForProvider(current: MangaMedia, targetProvider: ApiProvider) {
        resolvingProviderState.value = true
        when (val resolution = apiProviderManager.resolveAcrossProvider(current, targetProvider)) {
            is CrossProviderResolution.Matched -> {
                mediaState.value = resolution.media
                apiProviderManager.postToast(
                    "Metadata synced to ${targetProvider.displayName}",
                    isError = false,
                )
            }
            is CrossProviderResolution.NeedsConfirmation -> {
                apiProviderManager.requestMatchConfirmation(resolution) { chosen ->
                    if (chosen != null) {
                        mediaState.value = chosen.copy(
                            externalIds = chosen.externalIds.mergedWith(current.externalIds)
                        )
                        apiProviderManager.postToast(
                            "Matched on ${targetProvider.displayName}",
                            isError = false,
                        )
                    }
                }
            }
            CrossProviderResolution.NotFound -> {
                apiProviderManager.postToast(
                    "No ${targetProvider.displayName} entry found for this title; keeping ${current.provider.displayName} details.",
                    isError = false,
                )
            }
        }
        resolvingProviderState.value = false
    }

    private fun loadChaptersForMedia(
        media: MangaMedia,
        preferredSourceId: String?,
        forceRefresh: Boolean,
    ) {
        viewModelScope.launch {
            chaptersLoadingState.value = true
            val settings = settingsPreferences.settingsFlow.first()
            val match = runCatching {
                multiSourceMangaRepository.findChapters(
                    sourceId = preferredSourceId,
                    title = media.displayTitle,
                    altTitle = media.titleRomaji,
                    kind = media.kind,
                    language = settings.preferredLanguage,
                    disabledSources = settings.disabledSources,
                    forceRefresh = forceRefresh,
                )
            }.getOrNull()

            if (match != null) {
                activeSourceIdState.value = match.sourceId
                activeSourceNameState.value = multiSourceMangaRepository.displayNameFor(match.sourceId)
                chaptersState.value = match.chapters
                matchedTitleState.value = match.matchedTitle
            } else {
                chaptersState.value = emptyList()
                matchedTitleState.value = null
                if (preferredSourceId != null) {
                    activeSourceIdState.value = preferredSourceId
                    activeSourceNameState.value = multiSourceMangaRepository.displayNameFor(preferredSourceId)
                }
            }
            chaptersLoadingState.value = false
        }
    }

    private data class ChapterMetaState(
        val chapters: List<ChapterInfo>,
        val isLoading: Boolean,
        val sourceId: String,
        val sourceName: String,
        val matchedTitle: String?,
        val sortAsc: Boolean,
    )

    private data class ProviderMetaState(
        val active: ApiProvider,
        val health: ProviderHealthInfo?,
        val resolving: Boolean,
        val connected: List<ApiProvider>,
        val syncing: Boolean,
    )
}
