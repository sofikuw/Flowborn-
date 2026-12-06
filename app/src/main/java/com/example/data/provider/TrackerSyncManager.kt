package com.example.data.provider

import com.example.data.local.LibraryEntity
import com.example.data.local.LibraryRepository
import com.example.data.local.SettingsPreferences
import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.CrossProviderResolution
import com.example.domain.model.ExternalProviderIds
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.domain.model.ReadingStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class RemoteTrackedEntry(
    val provider: ApiProvider,
    val remoteMediaId: String,
    val remoteEntryId: String? = null,
    val aniListId: Int? = null,
    val malId: Int? = null,
    val kitsuId: String? = null,
    val title: String,
    val cover: String,
    val banner: String,
    val kind: MediaKind,
    val format: String,
    val mediaStatus: String,
    val readingStatus: ReadingStatus,
    val chaptersRead: Int,
    val chaptersTotal: Int?,
    val averageScore: Int?,
    val updatedAtMs: Long,
) {
    fun toLibraryEntity(): LibraryEntity {
        val canonical = LibraryRepository.normalizeCanonicalKey(title, remoteMediaId.toIntOrNull() ?: title.hashCode())
        val appMediaId = MediaDataNormalizer.computeAppMediaId(provider, remoteMediaId)
        return LibraryEntity(
            mediaId = appMediaId,
            title = title,
            cover = cover,
            banner = banner.ifBlank { cover },
            kind = kind.name,
            format = format,
            status = mediaStatus,
            readingStatus = readingStatus.key,
            chaptersTotal = chaptersTotal,
            averageScore = averageScore,
            savedAt = updatedAtMs.coerceAtLeast(1L),
            canonicalKey = canonical,
            aniListId = aniListId ?: if (provider == ApiProvider.ANILIST) remoteMediaId.toIntOrNull() else null,
            malId = malId ?: if (provider == ApiProvider.MAL) remoteMediaId.toIntOrNull() else null,
            kitsuId = kitsuId ?: if (provider == ApiProvider.KITSU) remoteMediaId else null,
            chaptersRead = chaptersRead.coerceAtLeast(0),
        )
    }
}

data class TrackerSyncStatus(
    val isSyncing: Boolean = false,
    val lastSyncMs: Long = 0L,
    val lastSummary: String? = null,
    val isError: Boolean = false,
)

class TrackerSyncManager(
    private val httpClient: OkHttpClient,
    private val settingsManager: ProviderSettingsManager,
    private val settingsPreferences: SettingsPreferences,
    private val libraryRepository: LibraryRepository,
    private val aniListService: AniListService,
    private val malService: MyAnimeListService,
    private val kitsuService: KitsuService,
) {
    private val json = NetworkClient.json
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val kitsuEntryIdCache = mutableMapOf<String, String>()
    private var debouncedPushJob: Job? = null

    private val _syncStatus = MutableStateFlow(TrackerSyncStatus())
    val syncStatus: StateFlow<TrackerSyncStatus> = _syncStatus.asStateFlow()

    init {
        scope.launch {
            val saved = settingsPreferences.settingsFlow.first()
            _syncStatus.value = TrackerSyncStatus(lastSyncMs = saved.lastTrackerSyncMs)
        }
    }

    fun connectedProviders(): List<ApiProvider> =
        ApiProvider.entries.filter { !settingsManager.getAccessToken(it).isNullOrBlank() }

    /**
     * Automatically pushes a local library/chapter progress update to all connected trackers
     * ("here to there") if Auto-Sync is enabled.
     */
    fun scheduleAutoPush(entity: LibraryEntity, chaptersReadOverride: Int? = null) {
        scope.launch {
            val settings = settingsPreferences.settingsFlow.first()
            if (!settings.autoTrackerSync) return@launch
            if (connectedProviders().isEmpty()) return@launch
            debouncedPushJob?.cancel()
            debouncedPushJob = scope.launch {
                delay(700L)
                pushEntryToAllConnected(
                    entity = entity,
                    chaptersRead = chaptersReadOverride ?: entity.chaptersRead,
                )
            }
        }
    }

    /**
     * Full bi-directional sync ("there to here" + "here to there") across all connected accounts.
     */
    suspend fun syncBidirectional(pushLocal: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val connected = connectedProviders()
            if (connected.isEmpty()) {
                return@withLock Result.failure(IllegalStateException("Connect AniList, MAL, or Kitsu first"))
            }

            _syncStatus.value = _syncStatus.value.copy(
                isSyncing = true,
                isError = false,
                lastSummary = "Syncing ${connected.joinToString(", ") { it.displayName }}…",
            )

            val errors = mutableListOf<String>()
            val remoteByKey = mutableMapOf<String, MutableList<RemoteTrackedEntry>>()
            var pulledCount = 0

            val pulledLists = connected.map { provider ->
                async {
                    provider to runCatching { pullFromProvider(provider) }
                }
            }.awaitAll()

            pulledLists.forEach { (provider, result) ->
                result.onSuccess { entries ->
                    entries.forEach { entry ->
                        val converted = entry.toLibraryEntity()
                        if (libraryRepository.mergeTrackerEntry(converted)) {
                            pulledCount++
                        }
                        remoteByKey.getOrPut(converted.canonicalKey) { mutableListOf() }.add(entry)
                    }
                }.onFailure { err ->
                    errors += "${provider.displayName}: ${err.message ?: "pull failed"}"
                }
            }

            var pushedCount = 0
            if (pushLocal) {
                val localItems = libraryRepository.getAllLibrarySnapshot()
                localItems.forEach { local ->
                    val matchingRemotes = remoteByKey[local.canonicalKey].orEmpty()
                    connected.forEach { targetProvider ->
                        val remoteForProvider = matchingRemotes.firstOrNull { it.provider == targetProvider }
                        val needsPush = remoteForProvider == null ||
                            local.chaptersRead > remoteForProvider.chaptersRead ||
                            (local.savedAt > remoteForProvider.updatedAtMs + 60_000L &&
                                local.readingStatus != remoteForProvider.readingStatus.key)

                        if (needsPush) {
                            val ok = runCatching {
                                pushEntryToProvider(
                                    provider = targetProvider,
                                    entity = local,
                                    chaptersRead = local.chaptersRead,
                                )
                            }.getOrDefault(false)
                            if (ok) pushedCount++
                        }
                    }
                }
            }

            val now = System.currentTimeMillis()
            settingsPreferences.setLastTrackerSyncMs(now)
            val summary = buildString {
                append("Synced ${connected.joinToString("/") { it.shortBadge }}: ")
                append("$pulledCount updated, $pushedCount pushed")
                if (errors.isNotEmpty()) append(" (${errors.first()})")
            }
            _syncStatus.value = TrackerSyncStatus(
                isSyncing = false,
                lastSyncMs = now,
                lastSummary = summary,
                isError = errors.isNotEmpty() && pulledCount == 0 && pushedCount == 0,
            )

            if (errors.isNotEmpty() && pulledCount == 0 && pushedCount == 0) {
                Result.failure(IllegalStateException(errors.joinToString(" • ")))
            } else {
                Result.success(summary)
            }
        }
    }

    suspend fun pushEntryToAllConnected(entity: LibraryEntity, chaptersRead: Int = entity.chaptersRead): Int =
        withContext(Dispatchers.IO) {
            val connected = connectedProviders()
            if (connected.isEmpty()) return@withContext 0
            var pushed = 0
            connected.forEach { provider ->
                val ok = runCatching {
                    pushEntryToProvider(provider, entity, chaptersRead)
                }.getOrDefault(false)
                if (ok) pushed++
            }
            if (pushed > 0) {
                val now = System.currentTimeMillis()
                settingsPreferences.setLastTrackerSyncMs(now)
                _syncStatus.value = _syncStatus.value.copy(
                    lastSyncMs = now,
                    lastSummary = "Synced \"${entity.title}\" (Ch. $chaptersRead) to $pushed tracker(s)",
                    isError = false,
                )
            }
            pushed
        }

    suspend fun pullFromProvider(provider: ApiProvider): List<RemoteTrackedEntry> =
        when (provider) {
            ApiProvider.ANILIST -> pullAniListLibrary()
            ApiProvider.MAL -> pullMalLibrary()
            ApiProvider.KITSU -> pullKitsuLibrary()
        }

    suspend fun pushEntryToProvider(
        provider: ApiProvider,
        entity: LibraryEntity,
        chaptersRead: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        val status = ReadingStatus.fromKey(entity.readingStatus)
        val resolvedId = resolveExternalIdFor(provider, entity) ?: return@withContext false
        when (provider) {
            ApiProvider.ANILIST -> {
                val alId = resolvedId.toIntOrNull() ?: return@withContext false
                pushAniListEntry(alId, status, chaptersRead)
            }
            ApiProvider.MAL -> {
                val malId = resolvedId.toIntOrNull() ?: return@withContext false
                pushMalEntry(malId, status, chaptersRead)
            }
            ApiProvider.KITSU -> pushKitsuEntry(resolvedId, status, chaptersRead)
        }
    }

    private suspend fun resolveExternalIdFor(provider: ApiProvider, entity: LibraryEntity): String? {
        val existing = when (provider) {
            ApiProvider.ANILIST -> entity.aniListId?.toString()
            ApiProvider.MAL -> entity.malId?.toString()
            ApiProvider.KITSU -> entity.kitsuId
        }
        if (!existing.isNullOrBlank()) return existing

        val service: MetadataProviderService = when (provider) {
            ApiProvider.ANILIST -> aniListService
            ApiProvider.MAL -> malService
            ApiProvider.KITSU -> kitsuService
        }
        val entityKind = runCatching { MediaKind.valueOf(entity.kind) }.getOrDefault(MediaKind.MANGA)
        val anchorMedia = MangaMedia(
            id = entity.mediaId,
            titleEnglish = entity.title,
            format = if (entityKind == MediaKind.LIGHT_NOVEL) "NOVEL" else entity.format.ifBlank { "MANGA" },
            countryOfOrigin = when (entityKind) {
                MediaKind.MANHWA -> "KR"
                MediaKind.MANHUA -> "CN"
                else -> "JP"
            },
            externalIds = ExternalProviderIds(
                aniListId = entity.aniListId,
                malId = entity.malId,
                kitsuId = entity.kitsuId,
            ),
        )
        val candidates = runCatching { service.searchByTitle(entity.title, limit = 6) }.getOrDefault(emptyList())
        val matchedId = when (val res = CrossProviderMatcher.resolveMatch(anchorMedia, provider, candidates)) {
            is CrossProviderResolution.Matched -> res.media.originalId
            is CrossProviderResolution.NeedsConfirmation -> res.candidates.firstOrNull { it.confidence >= 0.72f }?.media?.originalId
            CrossProviderResolution.NotFound -> null
        } ?: return null

        when (provider) {
            ApiProvider.ANILIST -> libraryRepository.updateExternalIds(entity.mediaId, aniListId = matchedId.toIntOrNull())
            ApiProvider.MAL -> libraryRepository.updateExternalIds(entity.mediaId, malId = matchedId.toIntOrNull())
            ApiProvider.KITSU -> libraryRepository.updateExternalIds(entity.mediaId, kitsuId = matchedId)
        }
        return matchedId
    }

    // -------------------------------------------------------------------------
    // ANILIST GRAPHQL PULL / PUSH
    // -------------------------------------------------------------------------

    private suspend fun ensureAniListUserId(token: String): Int {
        settingsManager.getProviderUserId(ApiProvider.ANILIST)?.toIntOrNull()?.let { return it }
        val profile = settingsManager.fetchAniListViewerProfile(token)
            ?: error("Could not verify AniList viewer ID")
        settingsManager.saveProviderUserId(ApiProvider.ANILIST, profile.first)
        return profile.first.toInt()
    }

    private suspend fun pullAniListLibrary(): List<RemoteTrackedEntry> {
        val token = settingsManager.getAccessToken(ApiProvider.ANILIST) ?: return emptyList()
        val userId = ensureAniListUserId(token)
        val query = """
            query (${"$"}userId: Int) {
              MediaListCollection(userId: ${"$"}userId, type: MANGA) {
                lists {
                  entries {
                    id
                    status
                    progress
                    updatedAt
                    media {
                      id
                      idMal
                      format
                      countryOfOrigin
                      status
                      chapters
                      averageScore
                      title { romaji english native }
                      coverImage { large extraLarge }
                      bannerImage
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val payload = buildJsonObject {
            put("query", JsonPrimitive(query))
            put("variables", buildJsonObject { put("userId", JsonPrimitive(userId)) })
        }.toString()

        val req = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
        return parseAniListCollectionJson(raw)
    }

    private suspend fun pushAniListEntry(mediaId: Int, status: ReadingStatus, progress: Int): Boolean {
        val token = settingsManager.getAccessToken(ApiProvider.ANILIST) ?: return false
        val mutation = """
            mutation (${"$"}mediaId: Int, ${"$"}status: MediaListStatus, ${"$"}progress: Int) {
              SaveMediaListEntry(mediaId: ${"$"}mediaId, status: ${"$"}status, progress: ${"$"}progress) {
                id
                status
                progress
              }
            }
        """.trimIndent()
        val payload = buildJsonObject {
            put("query", JsonPrimitive(mutation))
            put(
                "variables",
                buildJsonObject {
                    put("mediaId", JsonPrimitive(mediaId))
                    put("status", JsonPrimitive(toAniListStatus(status)))
                    put("progress", JsonPrimitive(progress.coerceAtLeast(0)))
                },
            )
        }.toString()

        val req = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
        return true
    }

    fun parseAniListCollectionJson(raw: String): List<RemoteTrackedEntry> {
        val root = json.parseToJsonElement(raw).jsonObject
        val lists = root["data"]?.jsonObject
            ?.get("MediaListCollection")?.jsonObject
            ?.get("lists") as? JsonArray ?: return emptyList()

        val deduped = linkedMapOf<String, RemoteTrackedEntry>()
        lists.forEach { listElem ->
            val entries = (listElem as? JsonObject)?.get("entries") as? JsonArray ?: return@forEach
            entries.forEach { entryElem ->
                val obj = entryElem as? JsonObject ?: return@forEach
                val media = obj["media"] as? JsonObject ?: return@forEach
                val alId = media["id"]?.jsonPrimitive?.intOrNull ?: return@forEach
                val malId = media["idMal"]?.jsonPrimitive?.intOrNull
                val titleObj = media["title"] as? JsonObject
                val title = titleObj?.get("english")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: titleObj?.get("romaji")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: titleObj?.get("native")?.jsonPrimitive?.contentOrNull
                    ?: return@forEach
                val coverObj = media["coverImage"] as? JsonObject
                val cover = coverObj?.get("extraLarge")?.jsonPrimitive?.contentOrNull
                    ?: coverObj?.get("large")?.jsonPrimitive?.contentOrNull
                    ?: ""
                val banner = media["bannerImage"]?.jsonPrimitive?.contentOrNull ?: ""
                val format = media["format"]?.jsonPrimitive?.contentOrNull ?: "MANGA"
                val country = media["countryOfOrigin"]?.jsonPrimitive?.contentOrNull
                val kind = MediaKind.fromApi(format, country)
                val statusStr = obj["status"]?.jsonPrimitive?.contentOrNull
                val progress = obj["progress"]?.jsonPrimitive?.intOrNull ?: 0
                val updatedSec = obj["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L

                val parsed = RemoteTrackedEntry(
                    provider = ApiProvider.ANILIST,
                    remoteMediaId = alId.toString(),
                    remoteEntryId = obj["id"]?.jsonPrimitive?.intOrNull?.toString(),
                    aniListId = alId,
                    malId = malId,
                    title = title,
                    cover = cover,
                    banner = banner,
                    kind = kind,
                    format = format,
                    mediaStatus = media["status"]?.jsonPrimitive?.contentOrNull ?: "Unknown",
                    readingStatus = fromAniListStatus(statusStr),
                    chaptersRead = progress,
                    chaptersTotal = media["chapters"]?.jsonPrimitive?.intOrNull,
                    averageScore = media["averageScore"]?.jsonPrimitive?.intOrNull,
                    updatedAtMs = if (updatedSec > 0L) updatedSec * 1000L else System.currentTimeMillis(),
                )
                val prev = deduped[parsed.remoteMediaId]
                if (prev == null || parsed.updatedAtMs >= prev.updatedAtMs) {
                    deduped[parsed.remoteMediaId] = parsed
                }
            }
        }
        return deduped.values.toList()
    }

    // -------------------------------------------------------------------------
    // MYANIMELIST V2 REST PULL / PUSH
    // -------------------------------------------------------------------------

    private suspend fun pullMalLibrary(): List<RemoteTrackedEntry> {
        val token = settingsManager.getAccessToken(ApiProvider.MAL) ?: return emptyList()
        val req = Request.Builder()
            .url(
                "https://api.myanimelist.net/v2/users/@me/mangalist" +
                    "?fields=list_status,node{id,title,main_picture,media_type,num_chapters,mean,status}" +
                    "&limit=250&nsfw=false"
            )
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()
        val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
        return parseMalListJson(raw)
    }

    private suspend fun pushMalEntry(malId: Int, status: ReadingStatus, progress: Int): Boolean {
        val token = settingsManager.getAccessToken(ApiProvider.MAL) ?: return false
        val body = FormBody.Builder()
            .add("status", toMalStatus(status))
            .add("num_chapters_read", progress.coerceAtLeast(0).toString())
            .build()
        val req = Request.Builder()
            .url("https://api.myanimelist.net/v2/manga/$malId/my_list_status")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .patch(body)
            .build()
        ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
        return true
    }

    fun parseMalListJson(raw: String): List<RemoteTrackedEntry> {
        val data = json.parseToJsonElement(raw).jsonObject["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val node = obj["node"] as? JsonObject ?: return@mapNotNull null
            val listStatus = obj["list_status"] as? JsonObject ?: return@mapNotNull null
            val malId = node["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val title = node["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val picObj = node["main_picture"] as? JsonObject
            val cover = picObj?.get("large")?.jsonPrimitive?.contentOrNull
                ?: picObj?.get("medium")?.jsonPrimitive?.contentOrNull
                ?: ""
            val mediaType = node["media_type"]?.jsonPrimitive?.contentOrNull ?: "manga"
            val kind = when (mediaType.lowercase()) {
                "manhwa" -> MediaKind.MANHWA
                "manhua" -> MediaKind.MANHUA
                "light_novel", "novel" -> MediaKind.LIGHT_NOVEL
                else -> MediaKind.MANGA
            }
            val meanScore = node["mean"]?.jsonPrimitive?.contentOrNull?.toFloatOrNull()?.let { (it * 10f).toInt() }
            val updatedAt = parseIsoTimestampMs(listStatus["updated_at"]?.jsonPrimitive?.contentOrNull)
            RemoteTrackedEntry(
                provider = ApiProvider.MAL,
                remoteMediaId = malId.toString(),
                malId = malId,
                title = title,
                cover = cover,
                banner = cover,
                kind = kind,
                format = mediaType.uppercase(),
                mediaStatus = node["status"]?.jsonPrimitive?.contentOrNull ?: "Unknown",
                readingStatus = fromMalStatus(listStatus["status"]?.jsonPrimitive?.contentOrNull),
                chaptersRead = listStatus["num_chapters_read"]?.jsonPrimitive?.intOrNull ?: 0,
                chaptersTotal = node["num_chapters"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                averageScore = meanScore,
                updatedAtMs = updatedAt,
            )
        }
    }

    // -------------------------------------------------------------------------
    // KITSU JSON:API PULL / PUSH
    // -------------------------------------------------------------------------

    private suspend fun ensureKitsuUserId(token: String): String {
        settingsManager.getProviderUserId(ApiProvider.KITSU)?.let { return it }
        val profile = settingsManager.fetchKitsuViewerProfile(token)
            ?: error("Could not verify Kitsu user ID")
        settingsManager.saveProviderUserId(ApiProvider.KITSU, profile.first)
        return profile.first
    }

    private suspend fun pullKitsuLibrary(): List<RemoteTrackedEntry> {
        var token = settingsManager.getAccessToken(ApiProvider.KITSU)
        if (token.isNullOrBlank()) {
            if (settingsManager.refreshKitsuTokenIfNeeded()) {
                token = settingsManager.getAccessToken(ApiProvider.KITSU)
            }
        }
        token ?: return emptyList()
        val uid = ensureKitsuUserId(token)
        val req = Request.Builder()
            .url("https://kitsu.app/api/edge/library-entries?filter[userId]=$uid&filter[kind]=manga&include=manga&page[limit]=100")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.api+json")
            .get()
            .build()
        val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
        return parseKitsuListJson(raw)
    }

    private suspend fun pushKitsuEntry(kitsuMediaId: String, status: ReadingStatus, progress: Int): Boolean {
        val token = settingsManager.getAccessToken(ApiProvider.KITSU) ?: return false
        val uid = ensureKitsuUserId(token)
        val existingEntryId = kitsuEntryIdCache[kitsuMediaId] ?: findKitsuLibraryEntryId(token, uid, kitsuMediaId)
        val mediaType = "application/vnd.api+json".toMediaType()
        val kitsuStatus = toKitsuStatus(status)

        return if (!existingEntryId.isNullOrBlank()) {
            val payload = buildJsonObject {
                put(
                    "data",
                    buildJsonObject {
                        put("id", JsonPrimitive(existingEntryId))
                        put("type", JsonPrimitive("libraryEntries"))
                        put(
                            "attributes",
                            buildJsonObject {
                                put("status", JsonPrimitive(kitsuStatus))
                                put("progress", JsonPrimitive(progress.coerceAtLeast(0)))
                            },
                        )
                    },
                )
            }.toString()
            val req = Request.Builder()
                .url("https://kitsu.app/api/edge/library-entries/$existingEntryId")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.api+json")
                .patch(payload.toRequestBody(mediaType))
                .build()
            ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
            true
        } else {
            val payload = buildJsonObject {
                put(
                    "data",
                    buildJsonObject {
                        put("type", JsonPrimitive("libraryEntries"))
                        put(
                            "attributes",
                            buildJsonObject {
                                put("status", JsonPrimitive(kitsuStatus))
                                put("progress", JsonPrimitive(progress.coerceAtLeast(0)))
                            },
                        )
                        put(
                            "relationships",
                            buildJsonObject {
                                put(
                                    "user",
                                    buildJsonObject {
                                        put(
                                            "data",
                                            buildJsonObject {
                                                put("type", JsonPrimitive("users"))
                                                put("id", JsonPrimitive(uid))
                                            },
                                        )
                                    },
                                )
                                put(
                                    "manga",
                                    buildJsonObject {
                                        put(
                                            "data",
                                            buildJsonObject {
                                                put("type", JsonPrimitive("manga"))
                                                put("id", JsonPrimitive(kitsuMediaId))
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
            }.toString()
            val req = Request.Builder()
                .url("https://kitsu.app/api/edge/library-entries")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.api+json")
                .post(payload.toRequestBody(mediaType))
                .build()
            val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
            runCatching {
                json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
                    ?.let { kitsuEntryIdCache[kitsuMediaId] = it }
            }
            true
        }
    }

    private suspend fun findKitsuLibraryEntryId(token: String, userId: String, mangaId: String): String? =
        runCatching {
            val req = Request.Builder()
                .url("https://kitsu.app/api/edge/library-entries?filter[userId]=$userId&filter[mangaId]=$mangaId")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.api+json")
                .get()
                .build()
            val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 0)
            val data = json.parseToJsonElement(raw).jsonObject["data"] as? JsonArray ?: return@runCatching null
            val id = (data.firstOrNull() as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull
            if (!id.isNullOrBlank()) kitsuEntryIdCache[mangaId] = id
            id
        }.getOrNull()

    fun parseKitsuListJson(raw: String): List<RemoteTrackedEntry> {
        val root = json.parseToJsonElement(raw).jsonObject
        val data = root["data"] as? JsonArray ?: return emptyList()
        val includedManga = (root["included"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .filter { it["type"]?.jsonPrimitive?.contentOrNull == "manga" }
            .associateBy { it["id"]?.jsonPrimitive?.contentOrNull.orEmpty() }

        return data.mapNotNull { elem ->
            val entryObj = elem as? JsonObject ?: return@mapNotNull null
            val entryId = entryObj["id"]?.jsonPrimitive?.contentOrNull
            val attrs = entryObj["attributes"] as? JsonObject ?: return@mapNotNull null
            val mangaId = entryObj["relationships"]?.jsonObject
                ?.get("manga")?.jsonObject
                ?.get("data")?.jsonObject
                ?.get("id")?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null

            if (!entryId.isNullOrBlank()) {
                kitsuEntryIdCache[mangaId] = entryId
            }

            val mangaObj = includedManga[mangaId] ?: return@mapNotNull null
            val mangaAttrs = mangaObj["attributes"] as? JsonObject ?: return@mapNotNull null
            val title = mangaAttrs["canonicalTitle"]?.jsonPrimitive?.contentOrNull
                ?: (mangaAttrs["titles"] as? JsonObject)?.get("en")?.jsonPrimitive?.contentOrNull
                ?: (mangaAttrs["titles"] as? JsonObject)?.get("en_jp")?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val poster = (mangaAttrs["posterImage"] as? JsonObject)?.let { p ->
                p["large"]?.jsonPrimitive?.contentOrNull
                    ?: p["medium"]?.jsonPrimitive?.contentOrNull
                    ?: p["original"]?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            val coverBanner = (mangaAttrs["coverImage"] as? JsonObject)?.get("original")?.jsonPrimitive?.contentOrNull ?: poster
            val subtype = mangaAttrs["subtype"]?.jsonPrimitive?.contentOrNull ?: "manga"
            val kind = when (subtype.lowercase()) {
                "manhwa" -> MediaKind.MANHWA
                "manhua" -> MediaKind.MANHUA
                "novel", "oel" -> MediaKind.LIGHT_NOVEL
                else -> MediaKind.MANGA
            }
            val avg = mangaAttrs["averageRating"]?.jsonPrimitive?.contentOrNull?.toFloatOrNull()?.toInt()
            val updatedAt = parseIsoTimestampMs(attrs["updatedAt"]?.jsonPrimitive?.contentOrNull)

            RemoteTrackedEntry(
                provider = ApiProvider.KITSU,
                remoteMediaId = mangaId,
                remoteEntryId = entryId,
                kitsuId = mangaId,
                title = title,
                cover = poster,
                banner = coverBanner,
                kind = kind,
                format = subtype.uppercase(),
                mediaStatus = mangaAttrs["status"]?.jsonPrimitive?.contentOrNull ?: "Unknown",
                readingStatus = fromKitsuStatus(attrs["status"]?.jsonPrimitive?.contentOrNull),
                chaptersRead = attrs["progress"]?.jsonPrimitive?.intOrNull ?: 0,
                chaptersTotal = mangaAttrs["chapterCount"]?.jsonPrimitive?.intOrNull,
                averageScore = avg,
                updatedAtMs = updatedAt,
            )
        }
    }

    companion object {
        fun toAniListStatus(status: ReadingStatus): String = when (status) {
            ReadingStatus.READING -> "CURRENT"
            ReadingStatus.PLAN_TO_READ -> "PLANNING"
            ReadingStatus.COMPLETED -> "COMPLETED"
            ReadingStatus.ON_HOLD -> "PAUSED"
            ReadingStatus.DROPPED -> "DROPPED"
        }

        fun fromAniListStatus(raw: String?): ReadingStatus = when (raw?.uppercase()) {
            "CURRENT", "REPEATING" -> ReadingStatus.READING
            "COMPLETED" -> ReadingStatus.COMPLETED
            "PAUSED" -> ReadingStatus.ON_HOLD
            "DROPPED" -> ReadingStatus.DROPPED
            else -> ReadingStatus.PLAN_TO_READ
        }

        fun toMalStatus(status: ReadingStatus): String = when (status) {
            ReadingStatus.READING -> "reading"
            ReadingStatus.PLAN_TO_READ -> "plan_to_read"
            ReadingStatus.COMPLETED -> "completed"
            ReadingStatus.ON_HOLD -> "on_hold"
            ReadingStatus.DROPPED -> "dropped"
        }

        fun fromMalStatus(raw: String?): ReadingStatus = when (raw?.lowercase()) {
            "reading" -> ReadingStatus.READING
            "completed" -> ReadingStatus.COMPLETED
            "on_hold" -> ReadingStatus.ON_HOLD
            "dropped" -> ReadingStatus.DROPPED
            else -> ReadingStatus.PLAN_TO_READ
        }

        fun toKitsuStatus(status: ReadingStatus): String = when (status) {
            ReadingStatus.READING -> "current"
            ReadingStatus.PLAN_TO_READ -> "planned"
            ReadingStatus.COMPLETED -> "completed"
            ReadingStatus.ON_HOLD -> "on_hold"
            ReadingStatus.DROPPED -> "dropped"
        }

        fun fromKitsuStatus(raw: String?): ReadingStatus = when (raw?.lowercase()) {
            "current" -> ReadingStatus.READING
            "completed" -> ReadingStatus.COMPLETED
            "on_hold" -> ReadingStatus.ON_HOLD
            "dropped" -> ReadingStatus.DROPPED
            else -> ReadingStatus.PLAN_TO_READ
        }

        private fun parseIsoTimestampMs(raw: String?): Long {
            if (raw.isNullOrBlank()) return System.currentTimeMillis()
            val formats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
            )
            for (pattern in formats) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(raw)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return System.currentTimeMillis()
        }
    }
}
