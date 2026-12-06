package com.example

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.firebase.CloudProviderSettings
import com.example.data.firebase.FirestoreSyncRepository
import com.example.data.firebase.GoogleAuthHelper
import com.example.data.local.FlowbornDatabase
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.provider.APIProviderManager
import com.example.data.provider.AniListService
import com.example.data.provider.KitsuService
import com.example.data.provider.MyAnimeListService
import com.example.data.provider.ProviderSettingsManager
import com.example.data.provider.TrackerSyncManager
import com.example.data.remote.EverythingMoeRepository
import com.example.data.remote.ExtensionRepository
import com.example.data.remote.MangaDexRepository
import com.example.data.remote.MultiSourceMangaRepository
import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import java.io.File

class AppContainer(val context: Context) {
    val okHttpClient: OkHttpClient by lazy { NetworkClient.createOkHttpClient(context) }
    val imageOkHttpClient: OkHttpClient by lazy { NetworkClient.createImageOkHttpClient(context) }
    val database: FlowbornDatabase by lazy { FlowbornDatabase.build(context) }
    val settingsPreferences: SettingsPreferences by lazy { SettingsPreferences(context) }

    val googleAuthHelper: GoogleAuthHelper by lazy { GoogleAuthHelper(context) }
    val firestoreSyncRepository: FirestoreSyncRepository by lazy { FirestoreSyncRepository(context) }

    val providerSettingsManager: ProviderSettingsManager by lazy {
        ProviderSettingsManager(context, settingsPreferences, okHttpClient)
    }

    val aniListService: AniListService by lazy {
        AniListService(okHttpClient) { providerSettingsManager.getAccessToken(ApiProvider.ANILIST) }
    }
    val myAnimeListService: MyAnimeListService by lazy {
        MyAnimeListService(okHttpClient) { providerSettingsManager.getAccessToken(ApiProvider.MAL) }
    }
    val kitsuService: KitsuService by lazy {
        KitsuService(okHttpClient) { providerSettingsManager.getAccessToken(ApiProvider.KITSU) }
    }

    val apiProviderManager: APIProviderManager by lazy {
        APIProviderManager(
            aniListService = aniListService,
            malService = myAnimeListService,
            kitsuService = kitsuService,
            settingsManager = providerSettingsManager,
            feedCacheDao = database.feedCacheDao(),
            onProviderPrefsChanged = { preferred, active, autoFallback ->
                val uid = googleAuthHelper.currentUser?.uid ?: return@APIProviderManager
                val local = settingsPreferences.settingsFlow.first()
                firestoreSyncRepository.saveProviderSettings(
                    uid = uid,
                    settings = CloudProviderSettings(
                        preferredProvider = preferred,
                        activeProvider = active,
                        autoFallbackEnabled = autoFallback,
                        preferredLanguage = local.preferredLanguage,
                        readerMode = local.readerMode,
                        dataSaver = local.dataSaver,
                        malUseOfficialAuth = providerSettingsManager.hasMalOfficialConfig(),
                        kitsuUsername = providerSettingsManager.getKitsuUsername(),
                    ),
                )
            },
            onCacheMetadataRemote = { media ->
                val uid = googleAuthHelper.currentUser?.uid ?: return@APIProviderManager
                firestoreSyncRepository.cacheMetadata(uid, media)
            },
        )
    }

    val mangaDexRepository: MangaDexRepository by lazy { MangaDexRepository(okHttpClient) }
    val everythingMoeRepository: EverythingMoeRepository by lazy {
        EverythingMoeRepository(okHttpClient, database.feedCacheDao())
    }
    val multiSourceMangaRepository: MultiSourceMangaRepository by lazy {
        MultiSourceMangaRepository(okHttpClient, mangaDexRepository)
    }
    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(
            libraryDao = database.libraryDao(),
            historyDao = database.historyDao(),
            onLocalBookmarkChanged = { entity, deleted ->
                val uid = googleAuthHelper.currentUser?.uid ?: return@LibraryRepository
                if (deleted) {
                    firestoreSyncRepository.deleteBookmark(uid, entity)
                } else {
                    firestoreSyncRepository.upsertBookmark(uid, entity)
                }
            },
            onLocalHistoryChanged = { entity ->
                val uid = googleAuthHelper.currentUser?.uid ?: return@LibraryRepository
                firestoreSyncRepository.upsertHistory(uid, entity)
            },
            onTrackerSyncPush = { entity, chaptersRead ->
                trackerSyncManager.scheduleAutoPush(entity, chaptersRead)
            },
        )
    }
    val trackerSyncManager: TrackerSyncManager by lazy {
        TrackerSyncManager(
            httpClient = okHttpClient,
            settingsManager = providerSettingsManager,
            settingsPreferences = settingsPreferences,
            libraryRepository = libraryRepository,
            aniListService = aniListService,
            malService = myAnimeListService,
            kitsuService = kitsuService,
        )
    }
    val extensionRepository: ExtensionRepository by lazy {
        ExtensionRepository(
            client = okHttpClient,
            settingsPreferences = settingsPreferences,
            everythingMoeRepository = everythingMoeRepository,
            multiSourceMangaRepository = multiSourceMangaRepository,
        )
    }
}

class FlowbornApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(container.imageOkHttpClient)
            .allowHardware(true)
            .respectCacheHeaders(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_image_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .crossfade(120)
            .build()
    }
}
