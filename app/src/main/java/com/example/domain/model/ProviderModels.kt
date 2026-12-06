package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ApiProvider(
    val id: String,
    val displayName: String,
    val shortBadge: String,
    val description: String,
    val baseUrl: String,
    val supportsOAuth: Boolean,
) {
    ANILIST(
        id = "ANILIST",
        displayName = "AniList",
        shortBadge = "AL",
        description = "High-speed GraphQL database for Manga, Manhwa & Light Novels",
        baseUrl = "https://graphql.anilist.co",
        supportsOAuth = true,
    ),
    MAL(
        id = "MAL",
        displayName = "MyAnimeList",
        shortBadge = "MAL",
        description = "Official MyAnimeList catalog via MAL v2 & public Jikan gateway",
        baseUrl = "https://api.myanimelist.net/v2",
        supportsOAuth = true,
    ),
    KITSU(
        id = "KITSU",
        displayName = "Kitsu",
        shortBadge = "KIT",
        description = "Kitsu JSON:API metadata for Manga, Manhwa, Manhua & Novels",
        baseUrl = "https://kitsu.io/api/edge",
        supportsOAuth = true,
    ),
    ;

    companion object {
        fun fromId(id: String?): ApiProvider =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ANILIST
    }
}

enum class ProviderConnectionStatus(val label: String) {
    ONLINE("ONLINE"),
    SLOW("SLOW"),
    OFFLINE("OFFLINE"),
}

@Serializable
data class ExternalProviderIds(
    val aniListId: Int? = null,
    val malId: Int? = null,
    val kitsuId: String? = null,
) {
    fun idFor(provider: ApiProvider): String? = when (provider) {
        ApiProvider.ANILIST -> aniListId?.toString()
        ApiProvider.MAL -> malId?.toString()
        ApiProvider.KITSU -> kitsuId
    }

    fun mergedWith(other: ExternalProviderIds): ExternalProviderIds = ExternalProviderIds(
        aniListId = aniListId ?: other.aniListId,
        malId = malId ?: other.malId,
        kitsuId = kitsuId ?: other.kitsuId,
    )
}

data class ProviderHealthInfo(
    val provider: ApiProvider,
    val status: ProviderConnectionStatus = ProviderConnectionStatus.ONLINE,
    val latencyMs: Long? = null,
    val lastConnectedMs: Long? = null,
    val lastCheckedMs: Long? = null,
    val lastError: String? = null,
)

data class ProviderAuthState(
    val isAuthenticated: Boolean = false,
    val username: String? = null,
    val expiresAtMs: Long? = null,
    val authMethodLabel: String = "Public Read-Only",
)

data class CrossProviderMatchCandidate(
    val media: MangaMedia,
    val confidence: Float,
    val reason: String,
)

sealed class CrossProviderResolution {
    data class Matched(val media: MangaMedia, val confidence: Float) : CrossProviderResolution()
    data class NeedsConfirmation(
        val sourceMedia: MangaMedia,
        val targetProvider: ApiProvider,
        val candidates: List<CrossProviderMatchCandidate>,
    ) : CrossProviderResolution()
    data object NotFound : CrossProviderResolution()
}

sealed class ProviderSwitchPhase {
    data object Idle : ProviderSwitchPhase()
    data class Connecting(
        val fromProvider: ApiProvider,
        val toProvider: ApiProvider,
        val isAutoFallback: Boolean = false,
    ) : ProviderSwitchPhase()
}

sealed class ProviderException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NetworkFailure(message: String, cause: Throwable? = null) : ProviderException(message, cause)
    class ServerFailure(val code: Int, message: String) : ProviderException(message)
    class RateLimitFailure(val retryAfterSec: Long, message: String) : ProviderException(message)
    class AuthFailure(val code: Int, message: String) : ProviderException(message)
    class InvalidRequestFailure(val code: Int, message: String) : ProviderException(message)
}
