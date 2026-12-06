package com.example.data.provider

import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.DiscoverSort
import com.example.domain.model.ExternalProviderIds
import com.example.domain.model.HomeFeed
import com.example.domain.model.MangaMedia
import com.example.domain.model.MangaRelation
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

@Serializable
private data class KitsuListResponse(
    val data: List<KitsuResource> = emptyList(),
)

@Serializable
private data class KitsuSingleResponse(
    val data: KitsuResource? = null,
)

@Serializable
private data class KitsuResource(
    val id: String = "",
    val type: String = "",
    val attributes: KitsuMangaAttributes = KitsuMangaAttributes(),
)

@Serializable
private data class KitsuMangaAttributes(
    val slug: String? = null,
    val synopsis: String? = null,
    val description: String? = null,
    val canonicalTitle: String? = null,
    val titles: Map<String, String?> = emptyMap(),
    val averageRating: String? = null,
    val userCount: Int? = null,
    val favoritesCount: Int? = null,
    val startDate: String? = null,
    val subtype: String? = null,
    val status: String? = null,
    val chapterCount: Int? = null,
    val volumeCount: Int? = null,
    val posterImage: KitsuImageMap? = null,
    val coverImage: KitsuImageMap? = null,
)

@Serializable
private data class KitsuImageMap(
    val small: String? = null,
    val medium: String? = null,
    val large: String? = null,
    val original: String? = null,
)

/**
 * Direct fast Kitsu client backed by `https://kitsu.app/api/graphql` (~250ms)
 * and concurrent sparse-fieldset `https://kitsu.app/api/edge` queries (~1s parallel).
 */
class KitsuService(
    private val client: OkHttpClient,
    private val tokenProvider: () -> String? = { null },
) : MetadataProviderService {

    override val provider: ApiProvider = ApiProvider.KITSU
    private val json = NetworkClient.json

    override suspend fun checkHealth(): ProviderHealthInfo = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        runCatching {
            val query = """query { globalTrending(mediaType: MANGA, first: 1) { nodes { ... on Manga { id } } } }"""
            val (_, latency) = executeGraphQl(query, retries = 0)
            ProviderHealthInfo(
                provider = ApiProvider.KITSU,
                status = if (latency >= 1800L) ProviderConnectionStatus.SLOW else ProviderConnectionStatus.ONLINE,
                latencyMs = latency,
                lastConnectedMs = System.currentTimeMillis(),
                lastCheckedMs = System.currentTimeMillis(),
            )
        }.getOrElse { err ->
            ProviderHealthInfo(
                provider = ApiProvider.KITSU,
                status = ProviderConnectionStatus.OFFLINE,
                latencyMs = null,
                lastCheckedMs = now,
                lastError = err.message ?: "Kitsu unreachable",
            )
        }
    }

    override suspend fun getHomeFeed(): HomeFeed = withContext(Dispatchers.IO) {
        coroutineScope {
            val trendingDef = async {
                runCatching {
                    val query = """
                        query {
                          trending: globalTrending(mediaType: MANGA, first: 14) {
                            nodes { ... on Manga { $GQL_MANGA_SUMMARY_FIELDS } }
                          }
                          local: localTrending(mediaType: MANGA, first: 12) {
                            nodes { ... on Manga { $GQL_MANGA_SUMMARY_FIELDS } }
                          }
                        }
                    """.trimIndent()
                    val (raw, _) = executeGraphQl(query)
                    parseGraphQlHomeTrending(raw)
                }
            }
            val manhwaDef = async {
                runCatching {
                    fetchEdgeList("$KITSU_EDGE_BASE/manga?filter[subtype]=manhwa&sort=-userCount&page[limit]=12&$SPARSE_FIELDS")
                }
            }
            val novelsDef = async {
                runCatching {
                    fetchEdgeList("$KITSU_EDGE_BASE/manga?filter[subtype]=novel&sort=-userCount&page[limit]=12&$SPARSE_FIELDS")
                }
            }
            val topRatedDef = async {
                runCatching {
                    fetchEdgeList("$KITSU_EDGE_BASE/manga?sort=-averageRating&page[limit]=12&$SPARSE_FIELDS")
                }
            }
            val newestDef = async {
                runCatching {
                    fetchEdgeList("$KITSU_EDGE_BASE/manga?sort=-startDate&page[limit]=12&$SPARSE_FIELDS")
                }
            }

            val trendingPair = trendingDef.await().getOrNull()
            val trending = trendingPair?.first.orEmpty()
            val local = trendingPair?.second.orEmpty()
            val manhwa = manhwaDef.await().getOrDefault(emptyList())
            val novels = novelsDef.await().getOrDefault(emptyList())
            val topRated = topRatedDef.await().getOrDefault(emptyList())
            val newest = newestDef.await().getOrDefault(emptyList())

            val primary = trending.ifEmpty { local }.ifEmpty { topRated }.ifEmpty { manhwa }
            if (primary.isEmpty()) {
                val err = trendingDef.await().exceptionOrNull()
                throw (err ?: ProviderException.NetworkFailure("Kitsu home catalog unavailable"))
            }

            HomeFeed(
                heroItems = primary.filter { !it.bannerImage.isNullOrBlank() }.take(5).ifEmpty { primary.take(5) },
                trending = primary,
                manhwa = manhwa.ifEmpty { primary.filter { it.kind == MediaKind.MANHWA } },
                lightNovels = novels.ifEmpty { primary.filter { it.kind == MediaKind.LIGHT_NOVEL } },
                topRated = topRated.ifEmpty { primary.sortedByDescending { it.averageScore ?: 0 } },
                newlyAdded = newest.ifEmpty { local.ifEmpty { primary.reversed() } },
                isFromCache = false,
                provider = ApiProvider.KITSU,
            )
        }
    }

    override suspend fun discoverManga(
        query: String,
        kind: MediaKind,
        genre: String?,
        sort: DiscoverSort,
        page: Int,
    ): List<MangaMedia> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()

        // Fast GraphQL text search when no genre filter + page 1
        if (cleanQuery.isNotBlank() && (genre.isNullOrBlank() || genre == "All") && page == 1) {
            val gqlResults = runCatching { searchByTitle(cleanQuery, limit = 24) }.getOrNull()
            if (!gqlResults.isNullOrEmpty()) {
                val filtered = if (kind == MediaKind.ALL) gqlResults else gqlResults.filter { it.kind == kind }
                return@withContext when (sort) {
                    DiscoverSort.TOP_RATED -> filtered.sortedByDescending { it.averageScore ?: 0 }
                    DiscoverSort.NEWEST -> filtered.sortedByDescending { it.startYear ?: 0 }
                    DiscoverSort.POPULAR -> filtered.sortedByDescending { it.favourites }
                    DiscoverSort.TRENDING -> filtered
                }
            }
        }

        val limit = 20
        val offset = ((page - 1) * limit).coerceAtLeast(0)
        val params = mutableListOf(
            "page[limit]=$limit",
            "page[offset]=$offset",
            SPARSE_FIELDS,
        )
        if (cleanQuery.isNotBlank()) {
            params += "filter[text]=${URLEncoder.encode(cleanQuery, "UTF-8")}"
        } else {
            val sortParam = when (sort) {
                DiscoverSort.TRENDING -> "-userCount"
                DiscoverSort.TOP_RATED -> "-averageRating"
                DiscoverSort.POPULAR -> "-favoritesCount"
                DiscoverSort.NEWEST -> "-startDate"
            }
            params += "sort=$sortParam"
        }
        when (kind) {
            MediaKind.ALL -> Unit
            MediaKind.MANGA -> params += "filter[subtype]=manga,oneshot"
            MediaKind.MANHWA -> params += "filter[subtype]=manhwa"
            MediaKind.MANHUA -> params += "filter[subtype]=manhua"
            MediaKind.LIGHT_NOVEL -> params += "filter[subtype]=novel"
        }
        if (!genre.isNullOrBlank() && genre != "All") {
            params += "filter[categories]=${URLEncoder.encode(genre.lowercase().replace(' ', '-'), "UTF-8")}"
        }
        fetchEdgeList("$KITSU_EDGE_BASE/manga?${params.joinToString("&")}")
    }

    override suspend fun searchByTitle(query: String, limit: Int): List<MangaMedia> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val escaped = escapeGraphQlString(clean)
        val gql = """
            query {
              searchMangaByTitle(title: "$escaped", first: $limit) {
                nodes { $GQL_MANGA_SUMMARY_FIELDS }
              }
            }
        """.trimIndent()
        val gqlAttempt = runCatching {
            val (raw, _) = executeGraphQl(gql)
            parseGraphQlSearchResponse(raw)
        }.getOrNull()
        if (!gqlAttempt.isNullOrEmpty()) return@withContext gqlAttempt

        val enc = URLEncoder.encode(clean, "UTF-8")
        fetchEdgeList("$KITSU_EDGE_BASE/manga?filter[text]=$enc&page[limit]=$limit&$SPARSE_FIELDS")
    }

    override suspend fun getDetails(originalId: String): MangaMedia = withContext(Dispatchers.IO) {
        val escapedId = escapeGraphQlString(originalId)
        val gql = """
            query {
              findMangaById(id: "$escapedId") {
                $GQL_MANGA_SUMMARY_FIELDS
                staff(first: 10) {
                  nodes {
                    role
                    person { name }
                  }
                }
                relationships(first: 14) {
                  nodes {
                    kind
                    destination {
                      ... on Manga {
                        id
                        slug
                        subtype
                        chapterCount
                        volumeCount
                        titles { canonical localized(locales: ["*"]) }
                        posterImage { original { url } }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val gqlDetail = runCatching {
            val (raw, _) = executeGraphQl(gql)
            parseGraphQlDetailsResponse(raw)
        }.getOrNull()
        if (gqlDetail != null) return@withContext gqlDetail

        val (raw, _) = executeEdge("$KITSU_EDGE_BASE/manga/$originalId")
        val res = json.decodeFromString<KitsuSingleResponse>(raw)
        val resource = res.data ?: error("Kitsu manga entry not found")
        if (!resource.type.equals("manga", ignoreCase = true)) {
            error("Entry is not Manga/Manhwa/Light Novel")
        }
        resource.toDomain()
    }

    private suspend fun executeGraphQl(query: String, retries: Int = 1): Pair<String, Long> {
        val bodyJson = buildJsonObject { put("query", query) }.toString()
        val builder = Request.Builder()
            .url(KITSU_GRAPHQL_URL)
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
        tokenProvider()?.takeIf { it.isNotBlank() }?.let { token ->
            builder.header("Authorization", "Bearer $token")
        }
        return ProviderHttpHelper.executeProviderRequest(client, builder.build(), maxRetries = retries)
    }

    private suspend fun fetchEdgeList(url: String): List<MangaMedia> {
        val (raw, _) = executeEdge(url)
        val res = json.decodeFromString<KitsuListResponse>(raw)
        return res.data
            .filter { it.type.equals("manga", ignoreCase = true) && it.id.isNotBlank() }
            .map { it.toDomain() }
    }

    private suspend fun executeEdge(url: String, retries: Int = 1): Pair<String, Long> {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header("Accept", "application/vnd.api+json")
            .header("Content-Type", "application/vnd.api+json")
        tokenProvider()?.takeIf { it.isNotBlank() }?.let { token ->
            builder.header("Authorization", "Bearer $token")
        }
        return ProviderHttpHelper.executeProviderRequest(client, builder.build(), maxRetries = retries)
    }

    internal fun parseGraphQlHomeTrending(rawJson: String): Pair<List<MangaMedia>, List<MangaMedia>> {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val data = root["data"]?.jsonObject ?: return emptyList<MangaMedia>() to emptyList()
        val trendingNodes = data["trending"]?.jsonObject?.get("nodes")?.jsonArray.orEmpty()
        val localNodes = data["local"]?.jsonObject?.get("nodes")?.jsonArray.orEmpty()
        return trendingNodes.mapNotNull { parseGraphQlMangaNode(it) } to
            localNodes.mapNotNull { parseGraphQlMangaNode(it) }
    }

    internal fun parseGraphQlSearchResponse(rawJson: String): List<MangaMedia> {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val nodes = root["data"]?.jsonObject
            ?.get("searchMangaByTitle")?.jsonObject
            ?.get("nodes")?.jsonArray ?: return emptyList()
        return nodes.mapNotNull { parseGraphQlMangaNode(it) }
    }

    internal fun parseGraphQlDetailsResponse(rawJson: String): MangaMedia? {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val node = root["data"]?.jsonObject?.get("findMangaById") ?: return null
        if (node !is JsonObject) return null
        return parseGraphQlMangaNode(node)
    }

    internal fun parseGraphQlMangaNode(element: JsonElement): MangaMedia? {
        val obj = element as? JsonObject ?: return null
        val id = obj.str("id") ?: return null
        val slug = obj.str("slug")
        val subtype = obj.str("subtype")?.lowercase().orEmpty()
        val fmt = when (subtype) {
            "novel" -> "NOVEL"
            "oneshot" -> "ONE_SHOT"
            else -> "MANGA"
        }
        val origin = when (subtype) {
            "manhwa" -> "KR"
            "manhua" -> "CN"
            else -> "JP"
        }

        val titlesObj = obj["titles"] as? JsonObject
        val canonical = titlesObj?.str("canonical").orEmpty()
        val localizedMap = titlesObj?.get("localized") as? JsonObject
        val enTitle = localizedMap?.str("en") ?: localizedMap?.str("en_us") ?: canonical
        val romajiTitle = localizedMap?.str("en_jp") ?: canonical.ifBlank { enTitle }
        val nativeTitle = localizedMap?.str("ja_jp").orEmpty()

        val descMap = obj["description"] as? JsonObject
        val synopsis = descMap?.str("en")
            ?: descMap?.values?.firstNotNullOfOrNull { it.jsonPrimitive.contentOrNullCompat() }
            ?: ""

        val posterUrl = (obj["posterImage"] as? JsonObject)
            ?.get("original")?.let { it as? JsonObject }?.str("url").orEmpty()
        val bannerUrl = (obj["bannerImage"] as? JsonObject)
            ?.get("original")?.let { it as? JsonObject }?.str("url")

        val genres = (obj["categories"] as? JsonObject)
            ?.get("nodes")?.let { it as? JsonArray }
            ?.mapNotNull { catEl ->
                val catObj = catEl as? JsonObject ?: return@mapNotNull null
                val titleMap = catObj["title"] as? JsonObject
                titleMap?.str("en")
                    ?: titleMap?.values?.firstNotNullOfOrNull { it.jsonPrimitive.contentOrNullCompat() }
                    ?: catObj.str("slug")?.replace('-', ' ')?.replaceFirstChar { c -> c.uppercase() }
            }
            .orEmpty()

        val authors = mutableListOf<String>()
        val artists = mutableListOf<String>()
        (obj["staff"] as? JsonObject)?.get("nodes")?.let { it as? JsonArray }?.forEach { stEl ->
            val stObj = stEl as? JsonObject ?: return@forEach
            val role = stObj.str("role").orEmpty()
            val name = (stObj["person"] as? JsonObject)?.str("name").orEmpty()
            if (name.isNotBlank()) {
                if (role.contains("art", true) && !role.contains("story", true)) {
                    artists += "$name ($role)"
                } else {
                    authors += if (role.isNotBlank()) "$name ($role)" else name
                    if (role.contains("art", true)) artists += name
                }
            }
        }

        // STRICTLY Manga-only relationships (`... on Manga` guarantees Anime objects return `{}` with no `id`)
        val relations = (obj["relationships"] as? JsonObject)
            ?.get("nodes")?.let { it as? JsonArray }
            ?.mapNotNull { relEl ->
                val relObj = relEl as? JsonObject ?: return@mapNotNull null
                val destObj = relObj["destination"] as? JsonObject ?: return@mapNotNull null
                val destId = destObj.str("id") ?: return@mapNotNull null
                val destTitles = destObj["titles"] as? JsonObject
                val destLoc = destTitles?.get("localized") as? JsonObject
                val destTitle = destLoc?.str("en") ?: destTitles?.str("canonical") ?: "Related Entry"
                val destPoster = (destObj["posterImage"] as? JsonObject)
                    ?.get("original")?.let { it as? JsonObject }?.str("url").orEmpty()
                val destSub = destObj.str("subtype")?.lowercase().orEmpty()
                val destFmt = when (destSub) {
                    "novel" -> "NOVEL"
                    "oneshot" -> "ONE_SHOT"
                    else -> "MANGA"
                }
                val destOrigin = when (destSub) {
                    "manhwa" -> "KR"
                    "manhua" -> "CN"
                    else -> "JP"
                }
                val kindRaw = relObj.str("kind")?.uppercase() ?: "OTHER"
                MangaRelation(
                    id = MediaDataNormalizer.computeAppMediaId(ApiProvider.KITSU, destId),
                    title = destTitle,
                    coverUrl = destPoster,
                    kind = MediaKind.fromApi(destFmt, destOrigin),
                    relationType = kindRaw,
                    chapters = destObj["chapterCount"]?.jsonPrimitive?.intOrNull,
                    volumes = destObj["volumeCount"]?.jsonPrimitive?.intOrNull,
                )
            }
            .orEmpty()

        return MediaDataNormalizer.normalize(
            MangaMedia(
                id = MediaDataNormalizer.computeAppMediaId(ApiProvider.KITSU, id),
                titleRomaji = romajiTitle,
                titleEnglish = enTitle,
                titleNative = nativeTitle,
                coverLarge = posterUrl,
                coverExtraLarge = posterUrl,
                bannerImage = bannerUrl,
                description = synopsis,
                format = fmt,
                countryOfOrigin = origin,
                status = when (obj.str("status")?.lowercase()) {
                    "current" -> "RELEASING"
                    "finished" -> "FINISHED"
                    "upcoming", "tba", "unreleased" -> "NOT_YET_RELEASED"
                    else -> "FINISHED"
                },
                chapters = obj["chapterCount"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                volumes = obj["volumeCount"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                averageScore = obj["averageRating"]?.jsonPrimitive?.doubleOrNull?.toInt(),
                popularity = obj["userCount"]?.jsonPrimitive?.intOrNull ?: 0,
                favourites = obj["favoritesCount"]?.jsonPrimitive?.intOrNull ?: 0,
                startYear = obj.str("startDate")?.take(4)?.toIntOrNull(),
                genres = genres,
                authors = authors,
                artists = artists,
                relations = relations,
                siteUrl = slug?.let { "https://kitsu.app/manga/$it" },
                provider = ApiProvider.KITSU,
                originalId = id,
                externalIds = ExternalProviderIds(kitsuId = id),
            )
        )
    }

    private fun KitsuResource.toDomain(): MangaMedia {
        val attr = attributes
        val subtype = attr.subtype?.lowercase().orEmpty()
        val fmt = when (subtype) {
            "novel" -> "NOVEL"
            "oneshot" -> "ONE_SHOT"
            else -> "MANGA"
        }
        val origin = when (subtype) {
            "manhwa" -> "KR"
            "manhua" -> "CN"
            else -> "JP"
        }
        val enTitle = attr.titles["en"] ?: attr.titles["en_us"] ?: attr.canonicalTitle.orEmpty()
        val romajiTitle = attr.titles["en_jp"] ?: attr.canonicalTitle ?: enTitle
        val nativeTitle = attr.titles["ja_jp"] ?: ""
        val posterLarge = attr.posterImage?.large ?: attr.posterImage?.original ?: attr.posterImage?.medium.orEmpty()
        val posterMed = attr.posterImage?.medium ?: attr.posterImage?.small ?: posterLarge
        val banner = attr.coverImage?.original ?: attr.coverImage?.large ?: attr.coverImage?.medium

        return MediaDataNormalizer.normalize(
            MangaMedia(
                id = MediaDataNormalizer.computeAppMediaId(ApiProvider.KITSU, id),
                titleRomaji = romajiTitle,
                titleEnglish = enTitle,
                titleNative = nativeTitle,
                coverLarge = posterMed,
                coverExtraLarge = posterLarge,
                bannerImage = banner,
                description = attr.synopsis ?: attr.description.orEmpty(),
                format = fmt,
                countryOfOrigin = origin,
                status = when (attr.status?.lowercase()) {
                    "current" -> "RELEASING"
                    "finished" -> "FINISHED"
                    "upcoming", "tba", "unreleased" -> "NOT_YET_RELEASED"
                    else -> "FINISHED"
                },
                chapters = attr.chapterCount?.takeIf { it > 0 },
                volumes = attr.volumeCount?.takeIf { it > 0 },
                averageScore = attr.averageRating?.toDoubleOrNull()?.toInt(),
                popularity = attr.userCount ?: 0,
                favourites = attr.favoritesCount ?: 0,
                startYear = attr.startDate?.take(4)?.toIntOrNull(),
                siteUrl = attr.slug?.let { "https://kitsu.app/manga/$it" },
                provider = ApiProvider.KITSU,
                originalId = id,
                externalIds = ExternalProviderIds(kitsuId = id),
            )
        )
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.let { el -> runCatching { el.jsonPrimitive.contentOrNullCompat() }.getOrNull() }

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullCompat(): String? =
        if (isString) content else content.takeIf { it != "null" }

    private fun escapeGraphQlString(input: String): String =
        input.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

    companion object {
        private const val KITSU_GRAPHQL_URL = "https://kitsu.app/api/graphql"
        private const val KITSU_EDGE_BASE = "https://kitsu.app/api/edge"
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val SPARSE_FIELDS =
            "fields[manga]=slug,canonicalTitle,titles,synopsis,averageRating,userCount,favoritesCount,startDate,subtype,status,chapterCount,volumeCount,posterImage,coverImage"

        private const val GQL_MANGA_SUMMARY_FIELDS = """
            id
            slug
            subtype
            status
            averageRating
            userCount
            favoritesCount
            startDate
            chapterCount
            volumeCount
            titles { canonical localized(locales: ["*"]) }
            description(locales: ["*"])
            posterImage { original { url } }
            bannerImage { original { url } }
            categories(first: 6) {
              nodes {
                slug
                title(locales: ["*"])
              }
            }
        """
    }
}
