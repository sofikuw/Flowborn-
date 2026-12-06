package com.example.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.provider.APIProviderManager
import com.example.domain.model.ApiProvider
import com.example.domain.model.DiscoverSort
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoverUiState(
    val query: String = "",
    val selectedKind: MediaKind = MediaKind.ALL,
    val selectedGenre: String = "All",
    val selectedSort: DiscoverSort = DiscoverSort.TRENDING,
    val items: List<MangaMedia> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val page: Int = 1,
    val canLoadMore: Boolean = true,
    val activeProvider: ApiProvider = ApiProvider.ANILIST,
    val activeHealth: ProviderHealthInfo? = null,
    val errorMessage: String? = null,
)

class DiscoverViewModel(
    private val apiProviderManager: APIProviderManager,
    private val libraryRepository: LibraryRepository,
    private val settingsPreferences: SettingsPreferences,
    initialKind: MediaKind = MediaKind.ALL,
) : ViewModel() {

    private val localState = MutableStateFlow(DiscoverUiState(selectedKind = initialKind))

    val uiState: StateFlow<DiscoverUiState> = combine(
        localState,
        apiProviderManager.activeProvider,
        apiProviderManager.healthMap,
    ) { state, provider, healthMap ->
        state.copy(
            activeProvider = provider,
            activeHealth = healthMap[provider],
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DiscoverUiState(selectedKind = initialKind),
        )

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            var first = true
            apiProviderManager.activeProvider
                .collectLatest {
                    localState.update { s -> if (first) s else s.copy(items = emptyList(), page = 1, canLoadMore = true) }
                    first = false
                    fetchPage(page = 1, append = false)
                }
        }
    }

    fun updateQuery(newQuery: String) {
        localState.update { it.copy(query = newQuery) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(280)
            fetchPage(page = 1, append = false)
        }
    }

    fun selectKind(kind: MediaKind) {
        if (localState.value.selectedKind == kind) return
        localState.update { it.copy(selectedKind = kind) }
        fetchPage(page = 1, append = false)
    }

    fun selectGenre(genre: String) {
        if (localState.value.selectedGenre == genre) return
        localState.update { it.copy(selectedGenre = genre) }
        fetchPage(page = 1, append = false)
    }

    fun selectSort(sort: DiscoverSort) {
        if (localState.value.selectedSort == sort) return
        localState.update { it.copy(selectedSort = sort) }
        fetchPage(page = 1, append = false)
    }

    fun retry() {
        fetchPage(page = 1, append = false)
    }

    fun loadMore() {
        val state = localState.value
        if (state.isLoading || state.isLoadingMore || !state.canLoadMore) return
        fetchPage(page = state.page + 1, append = true)
    }

    private fun fetchPage(page: Int, append: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val current = localState.value
            localState.update {
                it.copy(
                    isLoading = !append && it.items.isEmpty(),
                    isLoadingMore = append,
                    errorMessage = null,
                )
            }

            runCatching {
                apiProviderManager.discoverManga(
                    query = current.query,
                    kind = current.selectedKind,
                    genre = current.selectedGenre,
                    sort = current.selectedSort,
                    page = page,
                )
            }.onSuccess { results ->
                localState.update { prev ->
                    val merged = if (append) (prev.items + results).distinctBy { it.id } else results
                    prev.copy(
                        items = merged,
                        isLoading = false,
                        isLoadingMore = false,
                        page = page,
                        canLoadMore = results.size >= 16,
                        errorMessage = null,
                    )
                }
            }.onFailure {
                localState.update { prev ->
                    prev.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = if (prev.items.isEmpty()) "Could not load catalog. Tap retry." else null,
                    )
                }
            }
        }
    }

    companion object {
        val GENRES = listOf(
            "All",
            "Action",
            "Adventure",
            "Comedy",
            "Drama",
            "Fantasy",
            "Horror",
            "Mystery",
            "Psychological",
            "Romance",
            "Sci-Fi",
            "Slice of Life",
            "Supernatural",
            "Thriller",
        )
    }
}
