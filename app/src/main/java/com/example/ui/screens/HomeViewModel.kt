package com.example.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.HistoryEntity
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.provider.APIProviderManager
import com.example.domain.model.ApiProvider
import com.example.domain.model.HomeFeed
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val feed: HomeFeed = HomeFeed(),
    val filteredTrending: List<MangaMedia> = emptyList(),
    val filteredTopRated: List<MangaMedia> = emptyList(),
    val filteredNew: List<MangaMedia> = emptyList(),
    val spotlightCollections: List<MangaMedia> = emptyList(),
    val selectedKind: MediaKind = MediaKind.ALL,
    val savedIds: Set<Int> = emptySet(),
    val savedCount: Int = 0,
    val history: List<HistoryEntity> = emptyList(),
    val activeProvider: ApiProvider = ApiProvider.ANILIST,
    val activeHealth: ProviderHealthInfo? = null,
    val errorMessage: String? = null,
)

class HomeViewModel(
    private val apiProviderManager: APIProviderManager,
    private val libraryRepository: LibraryRepository,
    private val settingsPreferences: SettingsPreferences,
) : ViewModel() {

    private val feedState = MutableStateFlow(HomeFeed())
    private val loadingState = MutableStateFlow(true)
    private val refreshingState = MutableStateFlow(false)
    private val selectedKindState = MutableStateFlow(MediaKind.ALL)
    private val errorState = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        feedState,
        loadingState,
        refreshingState,
        selectedKindState,
        libraryRepository.allLibraryItems,
        libraryRepository.allHistoryItems,
        apiProviderManager.activeProvider,
        apiProviderManager.healthMap,
        errorState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val feed = values[0] as HomeFeed
        val isLoading = values[1] as Boolean
        val isRefreshing = values[2] as Boolean
        val selectedKind = values[3] as MediaKind
        @Suppress("UNCHECKED_CAST")
        val libraryItems = values[4] as List<com.example.data.local.LibraryEntity>
        @Suppress("UNCHECKED_CAST")
        val history = values[5] as List<HistoryEntity>
        val activeProvider = values[6] as ApiProvider
        @Suppress("UNCHECKED_CAST")
        val healthMap = values[7] as Map<ApiProvider, ProviderHealthInfo>
        val error = values[8] as String?

        val filteredTrending = if (selectedKind == MediaKind.ALL) {
            feed.trending
        } else {
            feed.trending.filter { it.kind == selectedKind }
        }
        val filteredTopRated = if (selectedKind == MediaKind.ALL) {
            feed.topRated
        } else {
            feed.topRated.filter { it.kind == selectedKind }
        }
        val filteredNew = if (selectedKind == MediaKind.ALL) {
            feed.newlyAdded
        } else {
            feed.newlyAdded.filter { it.kind == selectedKind }
        }
        val spotlightPool = (feed.heroItems + feed.manhwa.take(4) + feed.lightNovels.take(4))
            .distinctBy { it.id }
            .take(10)

        HomeUiState(
            isLoading = isLoading,
            isRefreshing = isRefreshing,
            feed = feed,
            filteredTrending = filteredTrending,
            filteredTopRated = filteredTopRated,
            filteredNew = filteredNew,
            spotlightCollections = spotlightPool,
            selectedKind = selectedKind,
            savedIds = libraryItems.mapTo(HashSet(libraryItems.size)) { it.mediaId },
            savedCount = libraryItems.size,
            history = history.take(10),
            activeProvider = activeProvider,
            activeHealth = healthMap[activeProvider],
            errorMessage = error,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = HomeUiState(),
        )

    init {
        viewModelScope.launch {
            apiProviderManager.activeProvider
                .collectLatest { provider ->
                    loadHome(provider = provider, forceRefresh = false)
                }
        }
    }

    fun selectKind(kind: MediaKind) {
        selectedKindState.value = kind
    }

    fun toggleSave(media: MangaMedia) {
        viewModelScope.launch {
            libraryRepository.toggleSave(media)
        }
    }

    fun refresh() {
        loadHome(provider = apiProviderManager.activeProvider.value, forceRefresh = true)
    }

    private fun loadHome(provider: ApiProvider, forceRefresh: Boolean) {
        viewModelScope.launch {
            errorState.value = null
            if (!forceRefresh) {
                val cached = apiProviderManager.getCachedHomeFeed(provider)
                if (cached != null && cached.trending.isNotEmpty()) {
                    feedState.value = cached
                    loadingState.value = false
                }
            }

            if (feedState.value.trending.isEmpty() || feedState.value.provider != provider) {
                loadingState.value = true
            } else {
                refreshingState.value = true
            }

            runCatching { apiProviderManager.getHomeFeed(forceRefresh = forceRefresh) }
                .onSuccess { fresh ->
                    feedState.value = fresh
                    errorState.value = null
                }
                .onFailure {
                    if (feedState.value.trending.isEmpty()) {
                        errorState.value = "Unable to reach ${provider.displayName} right now. Tap retry or switch providers."
                    }
                }

            loadingState.value = false
            refreshingState.value = false
        }
    }
}
