package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class DiscoverRoute(
    val initialKind: String? = null,
    val focusSearch: Boolean = false,
)

@Serializable
data object LibraryRoute

@Serializable
data object ExtensionsRoute

@Serializable
data object SettingsRoute

@Serializable
data class DetailsRoute(
    val mediaId: Int,
    val providerId: String? = null,
    val originalId: String? = null,
)

@Serializable
data class ReaderRoute(
    val mediaId: Int,
    val title: String,
    val altTitle: String? = null,
    val cover: String = "",
    val chapterUrl: String? = null,
    val sourceId: String? = null,
    val canonicalKey: String? = null,
    val aniListId: Int? = null,
    val malId: Int? = null,
    val kitsuId: String? = null,
    val initialPageIndex: Int = 0,
    val mediaKind: String = "MANGA",
)
