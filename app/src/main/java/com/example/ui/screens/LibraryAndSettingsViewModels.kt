package com.example.ui.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.CloudProviderSettings
import com.example.data.firebase.FirestoreSyncRepository
import com.example.data.firebase.GoogleAuthHelper
import com.example.data.local.HistoryEntity
import com.example.data.local.LibraryEntity
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.local.UserSettings
import com.example.data.provider.APIProviderManager
import com.example.data.provider.TrackerSyncManager
import com.example.data.provider.TrackerSyncStatus
import com.example.data.remote.ExtensionRepository
import com.example.data.remote.SourceHealth
import com.example.domain.model.ApiProvider
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderAuthState
import com.example.domain.model.ProviderHealthInfo
import com.example.domain.model.ReaderMode
import com.example.domain.model.ReadingStatus
import com.example.domain.model.SourceExtension
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ThemeMode
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val items: List<LibraryEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val selectedStatus: ReadingStatus? = null,
    val selectedKind: MediaKind = MediaKind.ALL,
    val showHistoryTab: Boolean = false,
    val totalCount: Int = 0,
    val activeProvider: ApiProvider = ApiProvider.ANILIST,
    val activeHealth: ProviderHealthInfo? = null,
    val authStateMap: Map<ApiProvider, ProviderAuthState> = emptyMap(),
    val syncStatus: TrackerSyncStatus = TrackerSyncStatus(),
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val apiProviderManager: APIProviderManager,
    private val trackerSyncManager: TrackerSyncManager,
) : ViewModel() {
    private val statusFilter = MutableStateFlow<ReadingStatus?>(null)
    private val kindFilter = MutableStateFlow(MediaKind.ALL)
    private val historyTab = MutableStateFlow(false)
    private val _isConnectingTracker = MutableStateFlow(false)
    val isConnectingTracker: StateFlow<Boolean> = _isConnectingTracker.asStateFlow()

    private val providerPairFlow = combine(
        apiProviderManager.activeProvider,
        apiProviderManager.healthMap,
        apiProviderManager.authStateMap,
        trackerSyncManager.syncStatus,
    ) { active, healthMap, authMap, sync ->
        LibraryTrackerMeta(active, healthMap[active], authMap, sync)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        libraryRepository.allLibraryItems,
        libraryRepository.allHistoryItems,
        statusFilter,
        kindFilter,
        historyTab,
        providerPairFlow,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val items = values[0] as List<LibraryEntity>
        @Suppress("UNCHECKED_CAST")
        val history = values[1] as List<HistoryEntity>
        val status = values[2] as ReadingStatus?
        val kind = values[3] as MediaKind
        val showHistory = values[4] as Boolean
        val meta = values[5] as LibraryTrackerMeta

        val filtered = items.filter { item ->
            val matchStatus = status == null || item.readingStatus == status.key
            val matchKind = kind == MediaKind.ALL || item.kind == kind.name
            matchStatus && matchKind
        }
        LibraryUiState(
            items = filtered,
            history = history,
            selectedStatus = status,
            selectedKind = kind,
            showHistoryTab = showHistory,
            totalCount = items.size,
            activeProvider = meta.activeProvider,
            activeHealth = meta.activeHealth,
            authStateMap = meta.authMap,
            syncStatus = meta.syncStatus,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LibraryUiState(),
        )

    fun selectStatus(status: ReadingStatus?) {
        statusFilter.value = status
        historyTab.value = false
    }

    fun selectKind(kind: MediaKind) {
        kindFilter.value = kind
    }

    fun showHistory(show: Boolean) {
        historyTab.value = show
    }

    fun removeItem(mediaId: Int) {
        viewModelScope.launch { libraryRepository.removeFromLibrary(mediaId) }
    }

    fun clearHistory() {
        viewModelScope.launch { libraryRepository.clearHistory() }
    }

    fun syncTrackersNow() {
        viewModelScope.launch {
            trackerSyncManager.syncBidirectional(pushLocal = true)
                .onSuccess { summary -> apiProviderManager.postToast(summary, isError = false) }
                .onFailure { err -> apiProviderManager.postToast(err.message ?: "Sync failed", isError = true) }
        }
    }

    fun getCustomClientId(provider: ApiProvider): String =
        apiProviderManager.settingsManager.getCustomOAuthClientId(provider)

    fun saveCustomClientId(provider: ApiProvider, clientId: String) {
        apiProviderManager.settingsManager.saveCustomOAuthClientId(provider, clientId)
    }

    fun buildOAuthUrl(provider: ApiProvider, clientIdOverride: String? = null): String? = when (provider) {
        ApiProvider.ANILIST -> apiProviderManager.settingsManager.buildAniListOAuthUrl(clientIdOverride)
        ApiProvider.MAL -> apiProviderManager.settingsManager.buildMalPkceAuthUrl(clientIdOverride)
        ApiProvider.KITSU -> null
    }

    fun connectWithInput(provider: ApiProvider, rawInput: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _isConnectingTracker.value = true
            apiProviderManager.settingsManager.connectWithInput(provider, rawInput)
                .onSuccess { auth ->
                    apiProviderManager.postToast("Connected ${provider.displayName} (${auth.username})", isError = false)
                    onComplete(true)
                    trackerSyncManager.syncBidirectional(pushLocal = true)
                }
                .onFailure { err ->
                    apiProviderManager.postToast(err.message ?: "Connection failed", isError = true)
                    onComplete(false)
                }
            _isConnectingTracker.value = false
        }
    }

    fun signInKitsu(username: String, password: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _isConnectingTracker.value = true
            apiProviderManager.settingsManager.signInKitsu(username, password)
                .onSuccess { auth ->
                    apiProviderManager.postToast("Connected Kitsu (${auth.username})", isError = false)
                    onComplete(true)
                    trackerSyncManager.syncBidirectional(pushLocal = true)
                }
                .onFailure { err ->
                    apiProviderManager.postToast(err.message ?: "Kitsu sign-in failed", isError = true)
                    onComplete(false)
                }
            _isConnectingTracker.value = false
        }
    }

    private data class LibraryTrackerMeta(
        val activeProvider: ApiProvider,
        val activeHealth: ProviderHealthInfo?,
        val authMap: Map<ApiProvider, ProviderAuthState>,
        val syncStatus: TrackerSyncStatus,
    )
}

data class ExtensionsUiState(
    val sources: List<SourceExtension> = emptyList(),
    val selectedKind: MediaKind = MediaKind.ALL,
    val query: String = "",
    val healthMap: Map<String, SourceHealth> = emptyMap(),
    val checkingId: String? = null,
    val isSyncing: Boolean = false,
    val scrapedCount: Int = 0,
)

class ExtensionsViewModel(
    private val extensionRepository: ExtensionRepository,
) : ViewModel() {
    private val kindFilter = MutableStateFlow(MediaKind.ALL)
    private val queryState = MutableStateFlow("")
    private val healthState = MutableStateFlow<Map<String, SourceHealth>>(emptyMap())
    private val checkingState = MutableStateFlow<String?>(null)
    private val syncingState = MutableStateFlow(false)

    val uiState: StateFlow<ExtensionsUiState> = combine(
        extensionRepository.sourcesFlow,
        kindFilter,
        queryState,
        healthState,
        checkingState,
        syncingState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allSources = values[0] as List<SourceExtension>
        val kind = values[1] as MediaKind
        val q = values[2] as String
        @Suppress("UNCHECKED_CAST")
        val health = values[3] as Map<String, SourceHealth>
        val checking = values[4] as String?
        val syncing = values[5] as Boolean

        val cleanQuery = q.trim()
        val filtered = allSources.filter { src ->
            val matchKind = kind == MediaKind.ALL || kind in src.supportedKinds
            val matchQuery = cleanQuery.isBlank() ||
                src.name.contains(cleanQuery, ignoreCase = true) ||
                src.subtitle.contains(cleanQuery, ignoreCase = true) ||
                src.baseUrl.contains(cleanQuery, ignoreCase = true)
            matchKind && matchQuery
        }

        ExtensionsUiState(
            sources = filtered,
            selectedKind = kind,
            query = q,
            healthMap = health,
            checkingId = checking,
            isSyncing = syncing,
            scrapedCount = allSources.count { it.fromEverythingMoe },
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ExtensionsUiState(),
        )

    init {
        syncEverythingMoe(forceRefresh = false)
    }

    fun selectKind(kind: MediaKind) {
        kindFilter.value = kind
    }

    fun updateQuery(query: String) {
        queryState.value = query
    }

    fun syncEverythingMoe(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            syncingState.value = true
            runCatching { extensionRepository.loadEverythingMoeSources(forceRefresh = forceRefresh) }
            syncingState.value = false
        }
    }

    fun toggleSource(sourceId: String, enabled: Boolean) {
        viewModelScope.launch { extensionRepository.toggleSource(sourceId, enabled) }
    }

    fun testSource(source: SourceExtension) {
        viewModelScope.launch {
            checkingState.value = source.id
            val result = extensionRepository.checkHealth(source)
            healthState.value = healthState.value + (source.id to result)
            checkingState.value = null
        }
    }
}

class SettingsViewModel(
    private val settingsPreferences: SettingsPreferences,
    private val libraryRepository: LibraryRepository,
    private val apiProviderManager: APIProviderManager,
    private val trackerSyncManager: TrackerSyncManager,
    private val googleAuthHelper: GoogleAuthHelper,
    private val firestoreSyncRepository: FirestoreSyncRepository,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsPreferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings(),
    )

    val activeProvider: StateFlow<ApiProvider> = apiProviderManager.activeProvider
    val preferredProvider: StateFlow<ApiProvider> = apiProviderManager.preferredProvider
    val autoFallbackEnabled: StateFlow<Boolean> = apiProviderManager.autoFallbackEnabled
    val healthMap: StateFlow<Map<ApiProvider, ProviderHealthInfo>> = apiProviderManager.healthMap
    val authStateMap: StateFlow<Map<ApiProvider, ProviderAuthState>> = apiProviderManager.authStateMap
    val trackerSyncStatus: StateFlow<TrackerSyncStatus> = trackerSyncManager.syncStatus

    val currentUser: StateFlow<FirebaseUser?> = googleAuthHelper.authStateFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = googleAuthHelper.currentUser,
    )

    private val _testingProvider = MutableStateFlow<ApiProvider?>(null)
    val testingProvider: StateFlow<ApiProvider?> = _testingProvider.asStateFlow()

    private val _isSigningIn = MutableStateFlow(false)
    val isSigningIn: StateFlow<Boolean> = _isSigningIn.asStateFlow()

    private val _isConnectingTracker = MutableStateFlow(false)
    val isConnectingTracker: StateFlow<Boolean> = _isConnectingTracker.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsPreferences.setThemeMode(mode) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { settingsPreferences.setAccentPreset(preset) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setUseDynamicColor(enabled) }
    }

    fun setReaderMode(mode: ReaderMode) {
        viewModelScope.launch {
            settingsPreferences.setReaderMode(mode)
            syncSettingsToCloudIfSignedIn()
        }
    }

    fun setDataSaver(enabled: Boolean) {
        viewModelScope.launch {
            settingsPreferences.setDataSaver(enabled)
            syncSettingsToCloudIfSignedIn()
        }
    }

    fun setAutoTrackerSync(enabled: Boolean) {
        viewModelScope.launch {
            settingsPreferences.setAutoTrackerSync(enabled)
            _statusBanner.value = if (enabled) {
                "Auto-sync enabled for connected trackers"
            } else {
                "Auto-sync paused"
            }
        }
    }

    fun syncTrackersNow() {
        viewModelScope.launch {
            trackerSyncManager.syncBidirectional(pushLocal = true)
                .onSuccess { _statusBanner.value = it }
                .onFailure { _statusBanner.value = it.message ?: "Tracker sync failed" }
        }
    }

    fun switchActiveProvider(provider: ApiProvider) {
        viewModelScope.launch {
            apiProviderManager.switchProvider(provider, persistAsPreferred = true)
        }
    }

    fun setPreferredProvider(provider: ApiProvider) {
        viewModelScope.launch {
            apiProviderManager.setPreferredProviderOnly(provider)
            _statusBanner.value = "${provider.displayName} set as default provider"
        }
    }

    fun setAutoFallbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            apiProviderManager.setAutoFallbackEnabled(enabled)
        }
    }

    fun restoreDefaultProvider() {
        viewModelScope.launch {
            apiProviderManager.restoreDefaultProvider()
        }
    }

    fun testProviderConnection(provider: ApiProvider) {
        viewModelScope.launch {
            _testingProvider.value = provider
            val info = apiProviderManager.testConnection(provider)
            _testingProvider.value = null
            _statusBanner.value = if (info.status.name != "OFFLINE") {
                "${provider.displayName}: ${info.status.label} (${info.latencyMs ?: 0}ms)"
            } else {
                "${provider.displayName} offline: ${info.lastError ?: "unreachable"}"
            }
        }
    }

    fun retryProviderConnection(provider: ApiProvider) {
        viewModelScope.launch {
            _testingProvider.value = provider
            apiProviderManager.retryProvider(provider)
            _testingProvider.value = null
        }
    }

    fun getCustomClientId(provider: ApiProvider): String =
        apiProviderManager.settingsManager.getCustomOAuthClientId(provider)

    fun saveCustomClientId(provider: ApiProvider, clientId: String) {
        apiProviderManager.settingsManager.saveCustomOAuthClientId(provider, clientId)
    }

    fun buildOAuthUrl(provider: ApiProvider, clientIdOverride: String? = null): String? = when (provider) {
        ApiProvider.ANILIST -> apiProviderManager.settingsManager.buildAniListOAuthUrl(clientIdOverride)
        ApiProvider.MAL -> apiProviderManager.settingsManager.buildMalPkceAuthUrl(clientIdOverride)
        ApiProvider.KITSU -> null
    }

    fun connectWithInput(provider: ApiProvider, rawInput: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isConnectingTracker.value = true
            apiProviderManager.settingsManager.connectWithInput(provider, rawInput)
                .onSuccess { auth ->
                    _statusBanner.value = "Connected ${provider.displayName} (${auth.username})"
                    onSuccess()
                    syncSettingsToCloudIfSignedIn()
                    trackerSyncManager.syncBidirectional(pushLocal = true)
                }
                .onFailure {
                    _statusBanner.value = it.message ?: "${provider.displayName} connection failed"
                }
            _isConnectingTracker.value = false
        }
    }

    fun signInKitsu(username: String, password: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isConnectingTracker.value = true
            apiProviderManager.settingsManager.signInKitsu(username, password)
                .onSuccess {
                    _statusBanner.value = "Connected Kitsu account (${it.username})"
                    onSuccess()
                    syncSettingsToCloudIfSignedIn()
                    trackerSyncManager.syncBidirectional(pushLocal = true)
                }
                .onFailure {
                    _statusBanner.value = it.message ?: "Kitsu sign-in failed"
                }
            _isConnectingTracker.value = false
        }
    }

    fun disconnectProviderAuth(provider: ApiProvider) {
        apiProviderManager.settingsManager.disconnectProviderAuth(provider)
        _statusBanner.value = "Disconnected ${provider.displayName} account"
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            _isSigningIn.value = true
            googleAuthHelper.signInInteractive(activityContext)
                .onSuccess { user ->
                    firestoreSyncRepository.saveUserProfile(user.uid, user.displayName, user.email)
                    syncLocalToCloudOnce(user.uid)
                    _statusBanner.value = "Signed in as ${user.displayName ?: user.email ?: "Reader"}"
                }
                .onFailure { err ->
                    _statusBanner.value = err.message ?: "Google Sign-In failed"
                }
            _isSigningIn.value = false
        }
    }

    fun signInWithGitHub(activity: android.app.Activity) {
        viewModelScope.launch {
            _isSigningIn.value = true
            googleAuthHelper.signInWithGitHub(activity)
                .onSuccess { user ->
                    firestoreSyncRepository.saveUserProfile(user.uid, user.displayName, user.email)
                    syncLocalToCloudOnce(user.uid)
                    _statusBanner.value = "Signed in as ${user.displayName ?: user.email ?: "GitHub user"}"
                }
                .onFailure { err ->
                    _statusBanner.value = err.message ?: "GitHub sign-in failed"
                }
            _isSigningIn.value = false
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            googleAuthHelper.signOut()
            _statusBanner.value = "Signed out of cloud sync"
        }
    }

    fun clearCaches() {
        viewModelScope.launch {
            apiProviderManager.clearAllCaches()
            _statusBanner.value = "Catalog cache cleared"
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepository.clearHistory()
            _statusBanner.value = "Reading history cleared"
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    private suspend fun syncSettingsToCloudIfSignedIn() {
        val uid = googleAuthHelper.currentUser?.uid ?: return
        val local = settingsPreferences.settingsFlow.first()
        firestoreSyncRepository.saveProviderSettings(
            uid = uid,
            settings = CloudProviderSettings(
                preferredProvider = apiProviderManager.preferredProvider.value,
                activeProvider = apiProviderManager.activeProvider.value,
                autoFallbackEnabled = apiProviderManager.autoFallbackEnabled.value,
                preferredLanguage = local.preferredLanguage,
                readerMode = local.readerMode,
                dataSaver = local.dataSaver,
                malUseOfficialAuth = apiProviderManager.settingsManager.hasMalOfficialConfig(),
                kitsuUsername = apiProviderManager.settingsManager.getKitsuUsername(),
            ),
        )
    }

    private suspend fun syncLocalToCloudOnce(uid: String) {
        val bookmarks = libraryRepository.allLibraryItems.first()
        bookmarks.forEach { firestoreSyncRepository.upsertBookmark(uid, it) }
        val history = libraryRepository.allHistoryItems.first()
        history.forEach { firestoreSyncRepository.upsertHistory(uid, it) }
        syncSettingsToCloudIfSignedIn()
    }
}
