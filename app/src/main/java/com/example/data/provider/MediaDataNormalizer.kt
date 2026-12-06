package com.example.data.provider

import com.example.domain.model.ApiProvider
import com.example.domain.model.ExternalProviderIds
import com.example.domain.model.MangaMedia

object MediaDataNormalizer {

    const val MAL_ID_OFFSET = 1_000_000_000
    const val KITSU_ID_OFFSET = 1_500_000_000

    fun computeAppMediaId(provider: ApiProvider, originalId: String): Int {
        val numeric = originalId.toIntOrNull() ?: kotlin.math.abs(originalId.hashCode()).coerceAtLeast(1)
        return when (provider) {
            ApiProvider.ANILIST -> numeric.coerceIn(1, MAL_ID_OFFSET - 1)
            ApiProvider.MAL -> (MAL_ID_OFFSET + (numeric % 400_000_000)).coerceAtLeast(MAL_ID_OFFSET + 1)
            ApiProvider.KITSU -> (KITSU_ID_OFFSET + (numeric % 400_000_000)).coerceAtLeast(KITSU_ID_OFFSET + 1)
        }
    }

    fun inferProviderAndOriginalId(appMediaId: Int): Pair<ApiProvider, String> = when {
        appMediaId >= KITSU_ID_OFFSET -> ApiProvider.KITSU to (appMediaId - KITSU_ID_OFFSET).toString()
        appMediaId >= MAL_ID_OFFSET -> ApiProvider.MAL to (appMediaId - MAL_ID_OFFSET).toString()
        else -> ApiProvider.ANILIST to appMediaId.toString()
    }

    fun canonicalKeyFromTitles(
        titleEnglish: String?,
        titleRomaji: String?,
        titleNative: String?,
        provider: ApiProvider,
        originalId: String,
    ): String {
        val raw = titleEnglish?.takeIf { it.isNotBlank() }
            ?: titleRomaji?.takeIf { it.isNotBlank() }
            ?: titleNative?.takeIf { it.isNotBlank() }
            ?: ""
        val slug = normalizeSlug(raw)
        return slug.ifBlank { "${provider.id.lowercase()}_$originalId" }
    }

    fun normalizeSlug(raw: String): String = raw
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .take(96)

    fun normalize(media: MangaMedia): MangaMedia {
        val cleanKey = canonicalKeyFromTitles(
            titleEnglish = media.titleEnglish,
            titleRomaji = media.titleRomaji,
            titleNative = media.titleNative,
            provider = media.provider,
            originalId = media.originalId,
        )
        val mergedIds = when (media.provider) {
            ApiProvider.ANILIST -> media.externalIds.copy(
                aniListId = media.externalIds.aniListId ?: media.originalId.toIntOrNull(),
            )
            ApiProvider.MAL -> media.externalIds.copy(
                malId = media.externalIds.malId ?: media.originalId.toIntOrNull(),
            )
            ApiProvider.KITSU -> media.externalIds.copy(
                kitsuId = media.externalIds.kitsuId ?: media.originalId,
            )
        }
        return media.copy(
            canonicalKey = cleanKey,
            externalIds = mergedIds,
            cleanedDescription = MangaMedia.cleanHtmlText(media.description),
            genres = media.genres.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            tags = media.tags.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            authors = media.authors.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            artists = media.artists.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
        )
    }

    fun externalIdsForSingle(provider: ApiProvider, originalId: String): ExternalProviderIds =
        when (provider) {
            ApiProvider.ANILIST -> ExternalProviderIds(aniListId = originalId.toIntOrNull())
            ApiProvider.MAL -> ExternalProviderIds(malId = originalId.toIntOrNull())
            ApiProvider.KITSU -> ExternalProviderIds(kitsuId = originalId)
        }
}
