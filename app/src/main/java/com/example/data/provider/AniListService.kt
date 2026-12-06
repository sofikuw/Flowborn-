package com.example.data.provider

import com.example.data.remote.AniListDetailsResponse
import com.example.data.remote.AniListDiscoverResponse
import com.example.data.remote.AniListGraphQlRequest
import com.example.data.remote.AniListHomeResponse
import com.example.data.remote.AniListMediaDto
import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.DiscoverSort
import com.example.domain.model.ExternalProviderIds
import com.example.domain.model.HomeFeed
import com.example.domain.model.MangaMedia
import com.example.domain.model.MangaRelation
import com.example.domain.model.MangaTrailer
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderHealthInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class AniListService(
    private val client: OkHttpClient,
    private val tokenProvider: () -> String? = { null },
) : MetadataProviderService {

    override val provider: ApiProvider = ApiProvider.ANILIST
    private val json = NetworkClient.json
    private val graphQlMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun checkHealth(): ProviderHealthInfo = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        runCatching {
            val (_, latency) = executeQuery(
                query = "query { Page(page: 1, perPage: 1) { media(type: MANGA, sort: TRENDING_DESC) { id } } }",
                variables = emptyMap(),
                retries = 0,
            )
            ProviderHealthInfo(
                provider = ApiProvider.ANILIST,
                status = if (latency >= 1800L) ProviderConnectionStatus.SLOW else ProviderConnectionStatus.ONLINE,
                latencyMs = latency,
                lastConnectedMs = System.currentTimeMillis(),
                lastCheckedMs = System.currentTimeMillis(),
            )
        }.getOrElse { err ->
            ProviderHealthInfo(
                provider = ApiProvider.ANILIST,
                status = ProviderConnectionStatus.OFFLINE,
                latencyMs = null,
                lastConnectedMs = null,
                lastCheckedMs = now,
                lastError = err.message ?: "AniList unreachable",
            )
        }
    }

    override suspend fun getHomeFeed(): HomeFeed = withContext(Dispatchers.IO) {
        val query = """
            query {
              trending: Page(page: 1, perPage: 12) {
                media(type: MANGA, sort: TRENDING_DESC, isAdult: false) { $SUMMARY_FIELDS }
              }
              manhwa: Page(page: 1, perPage: 12) {
                media(type: MANGA, countryOfOrigin: "KR", sort: TRENDING_DESC, isAdult: false) { $SUMMARY_FIELDS }
              }
              lightNovels: Page(page: 1, perPage: 12) {
                media(type: MANGA, format: NOVEL, sort: POPULARITY_DESC, isAdult: false) { $SUMMARY_FIELDS }
              }
              topRated: Page(page: 1, perPage: 12) {
                media(type: MANGA, sort: SCORE_DESC, isAdult: false) { $SUMMARY_FIELDS }
              }
              newlyAdded: Page(page: 1, perPage: 12) {
                media(type: MANGA, sort: ID_DESC, isAdult: false) { $SUMMARY_FIELDS }
              }
            }
        """.trimIndent()

        val (raw, _) = executeQuery(query, emptyMap())
        val parsed = json.decodeFromString<AniListHomeResponse>(raw)
        val data = parsed.data ?: error("Empty AniList home response")

        val trending = data.trending?.media.orEmpty().mapNotNull { it.toDomainSummary() }
        val manhwa = data.manhwa?.media.orEmpty().mapNotNull { it.toDomainSummary() }
        val lightNovels = data.lightNovels?.media.orEmpty().mapNotNull { it.toDomainSummary() }
        val topRated = data.topRated?.media.orEmpty().mapNotNull { it.toDomainSummary() }
        val newlyAdded = data.newlyAdded?.media.orEmpty().mapNotNull { it.toDomainSummary() }

        val hero = trending.filter { !it.bannerImage.isNullOrBlank() }.take(5).ifEmpty { trending.take(5) }
        HomeFeed(
            heroItems = hero,
            trending = trending,
            manhwa = manhwa,
            lightNovels = lightNovels,
            topRated = topRated,
            newlyAdded = newlyAdded,
            isFromCache = false,
            provider = ApiProvider.ANILIST,
        )
    }

    override suspend fun discoverManga(
        query: String,
        kind: MediaKind,
        genre: String?,
        sort: DiscoverSort,
        page: Int,
    ): List<MangaMedia> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val varDefs = mutableListOf("\$page: Int", "\$sort: [MediaSort]")
        val mediaArgs = mutableListOf("type: MANGA", "sort: \$sort", "isAdult: false")
        val variables = mutableMapOf<String, JsonElement>(
            "page" to JsonPrimitive(page),
            "sort" to JsonArray(listOf(JsonPrimitive(sort.aniListValue))),
        )

        if (cleanQuery.isNotBlank()) {
            varDefs += "\$search: String"
            mediaArgs += "search: \$search"
            variables["search"] = JsonPrimitive(cleanQuery)
        }
        if (!genre.isNullOrBlank() && genre != "All") {
            varDefs += "\$genre: String"
            mediaArgs += "genre: \$genre"
            variables["genre"] = JsonPrimitive(genre)
        }

        when (kind) {
            MediaKind.ALL -> Unit
            MediaKind.MANGA -> {
                mediaArgs += "countryOfOrigin: \"JP\""
                mediaArgs += "format_in: [MANGA, ONE_SHOT]"
            }
            MediaKind.MANHWA -> {
                mediaArgs += "countryOfOrigin: \"KR\""
                mediaArgs += "format_in: [MANGA, ONE_SHOT]"
            }
            MediaKind.MANHUA -> {
                mediaArgs += "countryOfOrigin: \"CN\""
                mediaArgs += "format_in: [MANGA, ONE_SHOT]"
            }
            MediaKind.LIGHT_NOVEL -> {
                mediaArgs += "format: NOVEL"
            }
        }

        val gql = """
            query (${varDefs.joinToString(", ")}) {
              Page(page: ${'$'}page, perPage: 24) {
                media(${mediaArgs.joinToString(", ")}) { $SUMMARY_FIELDS }
              }
            }
        """.trimIndent()

        val (raw, _) = executeQuery(gql, variables)
        val parsed = json.decodeFromString<AniListDiscoverResponse>(raw)
        parsed.data?.page?.media.orEmpty().mapNotNull { it.toDomainSummary() }
    }

    override suspend fun searchByTitle(query: String, limit: Int): List<MangaMedia> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val gql = """
            query (${'$'}search: String, ${'$'}perPage: Int) {
              Page(page: 1, perPage: ${'$'}perPage) {
                media(type: MANGA, search: ${'$'}search, sort: [SEARCH_MATCH], isAdult: false) {
                  $SUMMARY_FIELDS
                  staff(sort: [RELEVANCE], page: 1, perPage: 3) {
                    edges { role node { name { full } } }
                  }
                }
              }
            }
        """.trimIndent()
        val (raw, _) = executeQuery(
            gql,
            mapOf("search" to JsonPrimitive(clean), "perPage" to JsonPrimitive(limit)),
        )
        val parsed = json.decodeFromString<AniListDiscoverResponse>(raw)
        parsed.data?.page?.media.orEmpty().mapNotNull { it.toDomainDetails() ?: it.toDomainSummary() }
    }

    override suspend fun getDetails(originalId: String): MangaMedia = withContext(Dispatchers.IO) {
        val mediaId = originalId.toIntOrNull() ?: error("Invalid AniList ID: $originalId")
        val gql = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: MANGA) {
                $SUMMARY_FIELDS
                description(asHtml: false)
                popularity
                favourites
                siteUrl
                trailer { id site thumbnail }
                tags { name isMediaSpoiler }
                staff(sort: [RELEVANCE], page: 1, perPage: 8) {
                  edges { role node { name { full } } }
                }
                relations {
                  edges {
                    relationType(version: 2)
                    node {
                      id type format countryOfOrigin status chapters volumes averageScore
                      title { romaji english native }
                      coverImage { large extraLarge }
                    }
                  }
                }
                recommendations(sort: [RATING_DESC], page: 1, perPage: 10) {
                  nodes { mediaRecommendation { $SUMMARY_FIELDS } }
                }
              }
            }
        """.trimIndent()

        val (raw, _) = executeQuery(gql, mapOf("id" to JsonPrimitive(mediaId)))
        val parsed = json.decodeFromString<AniListDetailsResponse>(raw)
        val dto = parsed.data?.media ?: error("AniList manga entry not found")
        dto.toDomainDetails() ?: error("Entry is not Manga/Manhwa/Light Novel")
    }

    private suspend fun executeQuery(
        query: String,
        variables: Map<String, JsonElement>,
        retries: Int = 2,
    ): Pair<String, Long> {
        val payload = json.encodeToString(AniListGraphQlRequest(query = query, variables = variables))
        val builder = Request.Builder()
            .url(ANILIST_URL)
            .post(payload.toRequestBody(graphQlMediaType))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
        tokenProvider()?.takeIf { it.isNotBlank() }?.let { token ->
            builder.header("Authorization", "Bearer $token")
        }
        return ProviderHttpHelper.executeProviderRequest(client, builder.build(), maxRetries = retries)
    }

    private fun AniListMediaDto.toDomainSummary(): MangaMedia? {
        if (id <= 0) return null
        if (type != null && !type.equals("MANGA", ignoreCase = true)) return null
        val mapped = MangaMedia(
            id = id,
            titleRomaji = title?.romaji.orEmpty(),
            titleEnglish = title?.english.orEmpty(),
            titleNative = title?.native.orEmpty(),
            coverLarge = coverImage?.large.orEmpty(),
            coverExtraLarge = coverImage?.extraLarge.orEmpty(),
            bannerImage = bannerImage,
            format = format ?: "MANGA",
            countryOfOrigin = countryOfOrigin,
            status = status,
            chapters = chapters,
            volumes = volumes,
            averageScore = averageScore,
            startYear = startDate?.year,
            genres = genres,
            provider = ApiProvider.ANILIST,
            originalId = id.toString(),
            externalIds = ExternalProviderIds(aniListId = id),
        )
        return MediaDataNormalizer.normalize(mapped)
    }

    private fun AniListMediaDto.toDomainDetails(): MangaMedia? {
        val base = toDomainSummary() ?: return null
        val mappedTrailer = trailer?.takeIf { !it.id.isNullOrBlank() && !it.site.isNullOrBlank() }?.let {
            MangaTrailer(id = it.id!!, site = it.site!!, thumbnailUrl = it.thumbnail)
        }

        val mappedRelations = relations?.edges.orEmpty().mapNotNull { edge ->
            val node = edge.node ?: return@mapNotNull null
            if (!node.type.equals("MANGA", ignoreCase = true) || node.id <= 0) return@mapNotNull null
            val relTitle = node.title?.english?.takeIf { it.isNotBlank() }
                ?: node.title?.romaji?.takeIf { it.isNotBlank() }
                ?: node.title?.native.orEmpty()
            val relCover = node.coverImage?.extraLarge?.takeIf { it.isNotBlank() }
                ?: node.coverImage?.large.orEmpty()
            MangaRelation(
                id = node.id,
                title = relTitle.ifBlank { "Related Entry" },
                coverUrl = relCover,
                kind = MediaKind.fromApi(node.format, node.countryOfOrigin),
                relationType = edge.relationType ?: "OTHER",
                status = node.status,
                chapters = node.chapters,
                volumes = node.volumes,
                averageScore = node.averageScore,
            )
        }.sortedBy { rel ->
            when {
                rel.isContinuation -> 0
                rel.isPrequel -> 1
                rel.relationType.equals("ADAPTATION", true) -> 2
                else -> 3
            }
        }

        val mappedRecs = recommendations?.nodes.orEmpty().mapNotNull { it.mediaRecommendation?.toDomainSummary() }

        val storyAuthors = mutableListOf<String>()
        val storyArtists = mutableListOf<String>()
        staff?.edges.orEmpty().forEach { edge ->
            val name = edge.node?.name?.full?.takeIf { it.isNotBlank() } ?: return@forEach
            val role = edge.role.orEmpty()
            if (role.contains("Art", ignoreCase = true) && !role.contains("Story", ignoreCase = true)) {
                storyArtists += "$name ($role)"
            } else {
                storyAuthors += if (role.isNotBlank()) "$name ($role)" else name
                if (role.contains("Art", ignoreCase = true)) {
                    storyArtists += name
                }
            }
        }

        val mappedTags = tags.filter { it.isMediaSpoiler != true }
            .mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }
            .take(8)

        return MediaDataNormalizer.normalize(
            base.copy(
                description = description.orEmpty(),
                popularity = popularity ?: 0,
                favourites = favourites ?: 0,
                siteUrl = siteUrl,
                trailer = mappedTrailer,
                relations = mappedRelations,
                recommendations = mappedRecs,
                authors = storyAuthors.distinct().take(4),
                artists = storyArtists.distinct().take(4),
                tags = mappedTags,
            )
        )
    }

    companion object {
        private const val ANILIST_URL = "https://graphql.anilist.co"

        private const val SUMMARY_FIELDS = """
            id type format countryOfOrigin status chapters volumes averageScore bannerImage genres
            startDate { year }
            title { romaji english native }
            coverImage { large extraLarge }
        """
    }
}
