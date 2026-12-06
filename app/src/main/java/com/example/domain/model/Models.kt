package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaKind(val label: String, val badge: String) {
    ALL("All", "ALL"),
    MANGA("Manga", "MANGA"),
    MANHWA("Manhwa", "MANHWA"),
    MANHUA("Manhua", "MANHUA"),
    LIGHT_NOVEL("Light Novel", "LN"),
    ;

    companion object {
        fun fromApi(format: String?, countryOfOrigin: String?): MediaKind {
            if (format.equals("NOVEL", ignoreCase = true)) return LIGHT_NOVEL
            return when (countryOfOrigin?.uppercase()) {
                "KR" -> MANHWA
                "CN", "TW" -> MANHUA
                else -> MANGA
            }
        }
    }
}

enum class ReadingStatus(val key: String, val label: String) {
    READING("reading", "Reading"),
    PLAN_TO_READ("plan_to_read", "Plan to Read"),
    COMPLETED("completed", "Completed"),
    ON_HOLD("on_hold", "On Hold"),
    DROPPED("dropped", "Dropped"),
    ;

    companion object {
        fun fromKey(key: String?): ReadingStatus =
            entries.firstOrNull { it.key == key } ?: PLAN_TO_READ
    }
}

enum class ReaderMode(val key: String, val label: String) {
    WEBTOON("webtoon", "Webtoon Vertical"),
    RTL_MANGA("rtl", "Right-to-Left Paged"),
    LTR_PAGED("ltr", "Left-to-Right Paged"),
    ;

    companion object {
        fun fromKey(key: String?): ReaderMode =
            entries.firstOrNull { it.key == key } ?: WEBTOON
    }
}

enum class DiscoverSort(val label: String, val aniListValue: String) {
    TRENDING("Trending", "TRENDING_DESC"),
    TOP_RATED("Top Rated", "SCORE_DESC"),
    POPULAR("Most Popular", "POPULARITY_DESC"),
    NEWEST("Newest", "START_DATE_DESC"),
}

@Serializable
data class MangaTrailer(
    val id: String,
    val site: String,
    val thumbnailUrl: String? = null,
) {
    val bestThumbnail: String?
        get() = thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: when (site.lowercase()) {
                "youtube" -> "https://img.youtube.com/vi/$id/hqdefault.jpg"
                else -> null
            }

    val watchUrl: String
        get() = when (site.lowercase()) {
            "youtube" -> "https://www.youtube.com/watch?v=$id"
            "dailymotion" -> "https://www.dailymotion.com/video/$id"
            else -> "https://www.youtube.com/watch?v=$id"
        }

    val embedUrl: String
        get() = when (site.lowercase()) {
            "youtube" -> "https://www.youtube.com/embed/$id?autoplay=1&rel=0"
            "dailymotion" -> "https://www.dailymotion.com/embed/video/$id?autoplay=1"
            else -> watchUrl
        }
}

@Serializable
data class MangaRelation(
    val id: Int,
    val title: String,
    val coverUrl: String,
    val kind: MediaKind,
    val relationType: String,
    val status: String? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val averageScore: Int? = null,
) {
    val isContinuation: Boolean
        get() = relationType.equals("SEQUEL", ignoreCase = true)

    val isPrequel: Boolean
        get() = relationType.equals("PREQUEL", ignoreCase = true)

    val relationLabel: String
        get() = when (relationType.uppercase()) {
            "SEQUEL" -> "Continuation"
            "PREQUEL" -> "Prequel"
            "SPIN_OFF" -> "Spin-Off"
            "SIDE_STORY" -> "Side Story"
            "ALTERNATIVE" -> "Alternative"
            "ADAPTATION" -> if (kind == MediaKind.LIGHT_NOVEL) "Original Light Novel" else "Manga Adaptation"
            "PARENT" -> "Main Series"
            "CHARACTER" -> "Shared Characters"
            else -> "Related"
        }
}

@Serializable
data class MangaMedia(
    val id: Int,
    val titleRomaji: String = "",
    val titleEnglish: String = "",
    val titleNative: String = "",
    val coverLarge: String = "",
    val coverExtraLarge: String = "",
    val bannerImage: String? = null,
    val description: String = "",
    val format: String = "MANGA",
    val countryOfOrigin: String? = null,
    val status: String? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val averageScore: Int? = null,
    val popularity: Int = 0,
    val favourites: Int = 0,
    val startYear: Int? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val authors: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val trailer: MangaTrailer? = null,
    val relations: List<MangaRelation> = emptyList(),
    val recommendations: List<MangaMedia> = emptyList(),
    val siteUrl: String? = null,
    val provider: ApiProvider = ApiProvider.ANILIST,
    val originalId: String = id.toString(),
    val canonicalKey: String = "",
    val externalIds: ExternalProviderIds = ExternalProviderIds(aniListId = if (id in 1 until 1_000_000_000) id else null),
    val cleanedDescription: String = "",
) {
    val displayTitle: String
        get() = titleEnglish.takeIf { it.isNotBlank() }
            ?: titleRomaji.takeIf { it.isNotBlank() }
            ?: titleNative.ifBlank { "Untitled" }

    val alternativeTitles: List<String>
        get() = listOf(titleEnglish, titleRomaji, titleNative)
            .filter { it.isNotBlank() && it != displayTitle }
            .distinct()

    val resolvedCanonicalKey: String
        get() = canonicalKey.ifBlank {
            val base = (titleEnglish.ifBlank { titleRomaji.ifBlank { titleNative } })
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(96)
            base.ifBlank { "${provider.id.lowercase()}_$originalId" }
        }

    val bestCover: String
        get() = coverExtraLarge.takeIf { it.isNotBlank() } ?: coverLarge

    /** Fast lightweight thumbnail URL for horizontal rails & grids. */
    val bestThumbCover: String
        get() = coverLarge.takeIf { it.isNotBlank() } ?: coverExtraLarge

    val bestBanner: String
        get() = bannerImage?.takeIf { it.isNotBlank() } ?: bestCover

    val formattedRating: String?
        get() = averageScore?.takeIf { it > 0 }?.let { score ->
            val tenths = score / 10.0
            String.format(java.util.Locale.US, "%.1f", tenths)
        }

    val kind: MediaKind
        get() = MediaKind.fromApi(format, countryOfOrigin)

    val continuations: List<MangaRelation>
        get() = relations.filter { it.isContinuation }

    val prequels: List<MangaRelation>
        get() = relations.filter { it.isPrequel }

    val otherRelations: List<MangaRelation>
        get() = relations.filterNot { it.isContinuation }

    val formattedStatus: String
        get() = when (status?.uppercase()) {
            "RELEASING" -> "Ongoing"
            "FINISHED" -> "Completed"
            "HIATUS" -> "On Hiatus"
            "NOT_YET_RELEASED" -> "Upcoming"
            "CANCELLED" -> "Cancelled"
            else -> "Unknown"
        }

    val cleanDescription: String
        get() = cleanedDescription.ifBlank { cleanHtmlText(description) }

    companion object {
        private val BR_REGEX = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
        private val TAG_REGEX = Regex("<[^>]+>")

        fun cleanHtmlText(raw: String): String {
            if (raw.isBlank()) return ""
            return raw
                .replace(BR_REGEX, "\n")
                .replace(TAG_REGEX, "")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .trim()
        }
    }
}

@Serializable
data class HomeFeed(
    val heroItems: List<MangaMedia> = emptyList(),
    val trending: List<MangaMedia> = emptyList(),
    val manhwa: List<MangaMedia> = emptyList(),
    val lightNovels: List<MangaMedia> = emptyList(),
    val topRated: List<MangaMedia> = emptyList(),
    val newlyAdded: List<MangaMedia> = emptyList(),
    val isFromCache: Boolean = false,
    val provider: ApiProvider = ApiProvider.ANILIST,
    val isOfflineFallback: Boolean = false,
)

enum class ReaderContentType {
    IMAGES,
    NOVEL_TEXT,
}

enum class NovelReaderTheme(val key: String, val label: String) {
    DARK("dark", "Night"),
    SEPIA("sepia", "Sepia"),
    LIGHT("light", "Paper"),
    ;

    companion object {
        fun fromKey(key: String?): NovelReaderTheme =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

data class ChapterInfo(
    val id: String,
    val url: String,
    val title: String,
    val chapterNumber: String?,
    val volumeNumber: String?,
    val scanlationGroup: String?,
    val language: String,
    val pagesCount: Int,
    val publishedAt: String?,
    val externalUrl: String?,
    val sourceId: String,
    val isNovel: Boolean = false,
) {
    val displayLabel: String
        get() = buildString {
            if (!volumeNumber.isNullOrBlank()) {
                append("Vol. $volumeNumber • ")
            }
            if (!chapterNumber.isNullOrBlank()) {
                append("Ch. $chapterNumber")
            } else {
                append(if (isNovel) "Chapter" else "One-Shot")
            }
            if (title.isNotBlank() && !title.equals("Chapter $chapterNumber", ignoreCase = true)) {
                append(" — $title")
            }
        }
}

@Serializable
data class SourceExtension(
    val id: String,
    val name: String,
    val subtitle: String,
    val supportedKinds: List<MediaKind>,
    val language: String,
    val isEnabled: Boolean = true,
    val baseUrl: String,
    val rank: Int? = null,
    val tags: List<String> = emptyList(),
    val fromEverythingMoe: Boolean = false,
)

data class MangaMatchResult(
    val sourceId: String,
    val sourceMangaId: String,
    val matchedTitle: String,
    val chapters: List<ChapterInfo>,
)

data class ChapterPagesResult(
    val chapterId: String,
    val pageUrls: List<String> = emptyList(),
    val contentType: ReaderContentType = ReaderContentType.IMAGES,
    val chapterTitle: String = "",
    val novelParagraphs: List<String> = emptyList(),
    val novelImages: List<String> = emptyList(),
    val estimatedMinutes: Int = 0,
    val externalUrl: String? = null,
)
