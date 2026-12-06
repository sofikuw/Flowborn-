package com.example.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AniListGraphQlRequest(
    val query: String,
    val variables: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap(),
)

@Serializable
data class AniListHomeResponse(
    val data: AniListHomeData? = null,
)

@Serializable
data class AniListHomeData(
    val trending: AniListPage? = null,
    val manhwa: AniListPage? = null,
    val lightNovels: AniListPage? = null,
    val topRated: AniListPage? = null,
    val newlyAdded: AniListPage? = null,
)

@Serializable
data class AniListDiscoverResponse(
    val data: AniListDiscoverData? = null,
)

@Serializable
data class AniListDiscoverData(
    @SerialName("Page") val page: AniListPage? = null,
)

@Serializable
data class AniListDetailsResponse(
    val data: AniListDetailsData? = null,
)

@Serializable
data class AniListDetailsData(
    @SerialName("Media") val media: AniListMediaDto? = null,
)

@Serializable
data class AniListPage(
    val media: List<AniListMediaDto> = emptyList(),
)

@Serializable
data class AniListMediaDto(
    val id: Int = 0,
    val type: String? = null,
    val format: String? = null,
    val countryOfOrigin: String? = null,
    val status: String? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val averageScore: Int? = null,
    val popularity: Int? = null,
    val favourites: Int? = null,
    val bannerImage: String? = null,
    val description: String? = null,
    val siteUrl: String? = null,
    val genres: List<String> = emptyList(),
    val startDate: AniListFuzzyDate? = null,
    val title: AniListTitle? = null,
    val coverImage: AniListCoverImage? = null,
    val trailer: AniListTrailerDto? = null,
    val tags: List<AniListTagDto> = emptyList(),
    val staff: AniListStaffConnection? = null,
    val relations: AniListRelationConnection? = null,
    val recommendations: AniListRecommendationConnection? = null,
)

@Serializable
data class AniListFuzzyDate(
    val year: Int? = null,
)

@Serializable
data class AniListTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null,
)

@Serializable
data class AniListCoverImage(
    val large: String? = null,
    val extraLarge: String? = null,
)

@Serializable
data class AniListTrailerDto(
    val id: String? = null,
    val site: String? = null,
    val thumbnail: String? = null,
)

@Serializable
data class AniListTagDto(
    val name: String? = null,
    val isMediaSpoiler: Boolean? = null,
)

@Serializable
data class AniListStaffConnection(
    val edges: List<AniListStaffEdge> = emptyList(),
)

@Serializable
data class AniListStaffEdge(
    val role: String? = null,
    val node: AniListStaffNode? = null,
)

@Serializable
data class AniListStaffNode(
    val name: AniListStaffName? = null,
)

@Serializable
data class AniListStaffName(
    val full: String? = null,
)

@Serializable
data class AniListRelationConnection(
    val edges: List<AniListRelationEdge> = emptyList(),
)

@Serializable
data class AniListRelationEdge(
    val relationType: String? = null,
    val node: AniListMediaDto? = null,
)

@Serializable
data class AniListRecommendationConnection(
    val nodes: List<AniListRecommendationNode> = emptyList(),
)

@Serializable
data class AniListRecommendationNode(
    val mediaRecommendation: AniListMediaDto? = null,
)

// Jikan v4 Manga fallback DTOs
@Serializable
data class JikanMangaListResponse(
    val data: List<JikanMangaDto> = emptyList(),
)

@Serializable
data class JikanMangaDto(
    @SerialName("mal_id") val malId: Int = 0,
    val title: String? = null,
    @SerialName("title_english") val titleEnglish: String? = null,
    @SerialName("title_japanese") val titleJapanese: String? = null,
    val type: String? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val status: String? = null,
    val score: Double? = null,
    val synopsis: String? = null,
    val url: String? = null,
    val images: JikanImages? = null,
    val genres: List<JikanGenre> = emptyList(),
)

@Serializable
data class JikanImages(
    val jpg: JikanImageSet? = null,
    val webp: JikanImageSet? = null,
)

@Serializable
data class JikanImageSet(
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("large_image_url") val largeImageUrl: String? = null,
)

@Serializable
data class JikanGenre(
    val name: String? = null,
)
