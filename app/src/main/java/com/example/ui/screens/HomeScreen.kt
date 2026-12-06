package com.example.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.HistoryEntity
import com.example.domain.model.ApiProvider
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderHealthInfo
import com.example.ui.components.AnimatedFlowbornLogo
import com.example.ui.components.CategoryBannerCard
import com.example.ui.components.CircularSpotlightRingItem
import com.example.ui.components.EmptyOrRetryCard
import com.example.ui.components.HomeLoadingSkeleton
import com.example.ui.components.KindBadge
import com.example.ui.components.MangaPosterCard
import com.example.ui.components.ProviderSwitcherToolbarButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.brandAccent
import com.example.ui.components.statusDotColor
import com.example.ui.theme.Amber
import com.example.ui.theme.Coral
import com.example.ui.theme.LocalFlowbornColors
import com.example.ui.theme.Sky

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenDetails: (Int, ApiProvider, String) -> Unit,
    onOpenDiscover: (MediaKind, Boolean) -> Unit,
    onResumeHistory: (HistoryEntity) -> Unit,
    onOpenProviderSwitcher: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalFlowbornColors.current
    val providerAccent by animateColorAsState(
        targetValue = state.activeProvider.brandAccent(),
        animationSpec = tween(420),
        label = "homeProviderAccent",
    )

    val backdropImage = state.feed.heroItems.firstOrNull()?.bestBanner
        ?: state.feed.trending.firstOrNull()?.bestBanner

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ink),
    ) {
        if (!backdropImage.isNullOrBlank()) {
            AsyncImage(
                model = backdropImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp)
                    .let { mod ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            mod.blur(28.dp)
                        } else {
                            mod
                        }
                    }
                    .alpha(0.32f),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(390.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            colors.ink.copy(alpha = 0.20f),
                            colors.ink.copy(alpha = 0.78f),
                            colors.ink,
                        )
                    )
                ),
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp),
        ) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(providerAccent.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(size.width * 0.25f, 0f),
                    radius = size.width * 0.88f,
                ),
                radius = size.width * 0.88f,
                center = Offset(size.width * 0.25f, 0f),
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            HomeTopHeader(
                isRefreshing = state.isRefreshing,
                activeProvider = state.activeProvider,
                activeHealth = state.activeHealth,
                providerAccent = providerAccent,
                savedCount = state.savedCount,
                onSearchClick = { onOpenDiscover(MediaKind.ALL, true) },
                onRefresh = viewModel::refresh,
                onOpenProviderSwitcher = onOpenProviderSwitcher,
            )

            AnimatedContent(
                targetState = state.activeProvider,
                transitionSpec = {
                    (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260))) togetherWith
                        (fadeOut(tween(180)) + scaleOut(targetScale = 1.03f, animationSpec = tween(180)))
                },
                label = "homeProviderMorph",
                modifier = Modifier.weight(1f),
            ) { _ ->
                if (state.isLoading && state.feed.trending.isEmpty()) {
                    HomeLoadingSkeleton()
                } else if (state.errorMessage != null && state.feed.trending.isEmpty()) {
                    EmptyOrRetryCard(
                        title = "Catalog temporarily unreachable",
                        subtitle = state.errorMessage ?: "Check your connection and try again.",
                        actionLabel = stringResource(R.string.retry),
                        onAction = viewModel::refresh,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("home_feed_list"),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 114.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        if (state.feed.isOfflineFallback) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.inkRaised.copy(alpha = 0.85f),
                                    border = BorderStroke(0.75.dp, Coral.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                ) {
                                    Text(
                                        text = "Offline mode — showing cached catalog while providers are unreachable.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.mist,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }

                        if (state.feed.heroItems.isNotEmpty()) {
                            item {
                                HeroSpotlightCarousel(
                                    items = state.feed.heroItems,
                                    savedIds = state.savedIds,
                                    accentColor = providerAccent,
                                    onOpenDetails = { media ->
                                        onOpenDetails(media.id, media.provider, media.originalId)
                                    },
                                    onToggleSave = viewModel::toggleSave,
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CategoryBannerCard(
                                    title = stringResource(R.string.banner_manga_manhwa),
                                    eyebrow = "Visual",
                                    imageUrl = state.feed.trending.firstOrNull()?.bestBanner
                                        ?: state.feed.manhwa.firstOrNull()?.bestCover,
                                    accentColor = providerAccent,
                                    onClick = { onOpenDiscover(MediaKind.MANGA, false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("banner_manga_manhwa"),
                                )
                                CategoryBannerCard(
                                    title = stringResource(R.string.banner_light_novels),
                                    eyebrow = "Prose",
                                    imageUrl = state.feed.lightNovels.firstOrNull()?.bestBanner
                                        ?: state.feed.lightNovels.firstOrNull()?.bestCover,
                                    accentColor = Coral,
                                    onClick = { onOpenDiscover(MediaKind.LIGHT_NOVEL, false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("banner_light_novels"),
                                )
                            }
                        }

                        item {
                            FormatQuickFilterRow(
                                selected = state.selectedKind,
                                accentColor = providerAccent,
                                onSelect = viewModel::selectKind,
                            )
                        }

                        if (state.spotlightCollections.isNotEmpty()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SectionHeader(
                                        title = stringResource(R.string.spotlight_picks_header),
                                        eyebrow = "Curated",
                                        accent = providerAccent,
                                        onActionClick = { onOpenDiscover(state.selectedKind, false) },
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        items(state.spotlightCollections, key = { it.id }) { media ->
                                            CircularSpotlightRingItem(
                                                title = media.displayTitle,
                                                imageUrl = media.bestThumbCover,
                                                accentColor = providerAccent,
                                                onClick = { onOpenDetails(media.id, media.provider, media.originalId) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.history.isNotEmpty()) {
                            item {
                                ContinueReadingShelf(
                                    history = state.history,
                                    accentColor = providerAccent,
                                    onResume = onResumeHistory,
                                )
                            }
                        }

                        if (state.filteredTrending.isNotEmpty()) {
                            item {
                                MediaRailSection(
                                    title = if (state.selectedKind == MediaKind.ALL) {
                                        "Trending Now"
                                    } else {
                                        "Trending ${state.selectedKind.label}"
                                    },
                                    eyebrow = state.activeProvider.displayName,
                                    accent = providerAccent,
                                    items = state.filteredTrending,
                                    actionLabel = "Explore",
                                    onAction = { onOpenDiscover(state.selectedKind, false) },
                                    onOpenDetails = onOpenDetails,
                                )
                            }
                        }

                        if (state.selectedKind == MediaKind.ALL || state.selectedKind == MediaKind.MANHWA) {
                            if (state.feed.manhwa.isNotEmpty()) {
                                item {
                                    MediaRailSection(
                                        title = "Hot Manhwa",
                                        eyebrow = "Vertical Scroll",
                                        accent = Sky,
                                        items = state.feed.manhwa,
                                        actionLabel = "All Manhwa",
                                        onAction = { onOpenDiscover(MediaKind.MANHWA, false) },
                                        onOpenDetails = onOpenDetails,
                                    )
                                }
                            }
                        }

                        if (state.selectedKind == MediaKind.ALL || state.selectedKind == MediaKind.LIGHT_NOVEL) {
                            if (state.feed.lightNovels.isNotEmpty()) {
                                item {
                                    MediaRailSection(
                                        title = "Popular Light Novels",
                                        eyebrow = "In-App Prose Reader",
                                        accent = Coral,
                                        items = state.feed.lightNovels,
                                        actionLabel = "All Novels",
                                        onAction = { onOpenDiscover(MediaKind.LIGHT_NOVEL, false) },
                                        onOpenDetails = onOpenDetails,
                                    )
                                }
                            }
                        }

                        if (state.filteredTopRated.isNotEmpty()) {
                            item {
                                MediaRailSection(
                                    title = "Highest Rated",
                                    eyebrow = "Critics & Readers",
                                    accent = Amber,
                                    items = state.filteredTopRated,
                                    actionLabel = "Top Charts",
                                    onAction = { onOpenDiscover(state.selectedKind, false) },
                                    onOpenDetails = onOpenDetails,
                                )
                            }
                        }

                        if (state.filteredNew.isNotEmpty()) {
                            item {
                                MediaRailSection(
                                    title = "Fresh Additions",
                                    eyebrow = "Recently Updated",
                                    accent = providerAccent,
                                    items = state.filteredNew,
                                    actionLabel = "Browse",
                                    onAction = { onOpenDiscover(state.selectedKind, false) },
                                    onOpenDetails = onOpenDetails,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTopHeader(
    isRefreshing: Boolean,
    activeProvider: ApiProvider,
    activeHealth: ProviderHealthInfo?,
    providerAccent: Color,
    savedCount: Int,
    onSearchClick: () -> Unit,
    onRefresh: () -> Unit,
    onOpenProviderSwitcher: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedFlowbornLogo(
            accentColor = providerAccent,
            subtitle = "${activeProvider.displayName} • ${stringResource(R.string.tagline)}",
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = colors.inkRaised.copy(alpha = 0.78f),
                border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSearchClick)
                    .testTag("home_search_pill"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.search_pill_label),
                        tint = colors.mist,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("home_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh catalog",
                    tint = if (isRefreshing) providerAccent else colors.mistMuted,
                    modifier = Modifier.size(21.dp),
                )
            }
            ProviderSwitcherToolbarButton(
                activeProvider = activeProvider,
                health = activeHealth,
                badgeCount = savedCount.takeIf { it > 0 },
                onClick = onOpenProviderSwitcher,
            )
        }
    }
}

@Composable
private fun HeroSpotlightCarousel(
    items: List<MangaMedia>,
    savedIds: Set<Int>,
    accentColor: Color,
    onOpenDetails: (MangaMedia) -> Unit,
    onToggleSave: (MangaMedia) -> Unit,
) {
    val colors = LocalFlowbornColors.current
    val pagerState = rememberPagerState(pageCount = { items.size })

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 14.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { index ->
            val media = items[index]
            val isSaved = media.id in savedIds
            val dotColor = statusDotColor(media.status)

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.inkRaised.copy(alpha = 0.72f),
                border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onOpenDetails(media) }
                    .testTag("hero_card_${media.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(116.dp)
                            .height(172.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.inkCard),
                    ) {
                        AsyncImage(
                            model = media.bestCover,
                            contentDescription = media.displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                                    )
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        media.formattedRating?.let { rating ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xC207090D),
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = Amber,
                                        modifier = Modifier.size(10.dp),
                                    )
                                    Text(
                                        text = rating,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            KindBadge(kind = media.kind)
                            Text(
                                text = media.formattedStatus.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                color = accentColor,
                                maxLines = 1,
                            )
                        }

                        Text(
                            text = media.displayTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.mist,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        val chVolLine = buildList {
                            media.chapters?.let { add("$it chapters") }
                            media.volumes?.let { add("$it vols") }
                            if (media.chapters == null && media.volumes == null) add(media.kind.label)
                        }.joinToString(" · ")

                        Text(
                            text = chVolLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.mistMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (media.genres.isNotEmpty()) {
                            Text(
                                text = media.genres.take(3).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mistDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { onOpenDetails(media) },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accentColor,
                                    contentColor = colors.ink,
                                ),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoStories,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (media.kind == MediaKind.LIGHT_NOVEL) {
                                        stringResource(R.string.read_novel)
                                    } else {
                                        stringResource(R.string.read_now)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            Surface(
                                shape = CircleShape,
                                color = colors.inkCard.copy(alpha = 0.85f),
                                border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.12f)),
                            ) {
                                IconButton(
                                    onClick = { onToggleSave(media) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = if (isSaved) "Saved" else "Save",
                                        tint = if (isSaved) accentColor else colors.mist,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(items.size) { idx ->
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .height(4.dp)
                        .width(if (active) 22.dp else 5.dp)
                        .clip(CircleShape)
                        .background(if (active) accentColor else colors.mist.copy(alpha = 0.22f)),
                )
            }
        }
    }
}

@Composable
private fun FormatQuickFilterRow(
    selected: MediaKind,
    accentColor: Color,
    onSelect: (MediaKind) -> Unit,
) {
    val colors = LocalFlowbornColors.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(MediaKind.entries) { kind ->
            val isSelected = selected == kind
            Surface(
                shape = CircleShape,
                color = if (isSelected) accentColor else colors.inkRaised.copy(alpha = 0.85f),
                border = BorderStroke(
                    width = 0.75.dp,
                    color = if (isSelected) accentColor else colors.mist.copy(alpha = 0.08f),
                ),
                modifier = Modifier
                    .height(38.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(kind) }
                    .testTag("home_filter_${kind.name}"),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = kind.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) colors.ink else colors.mistMuted,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingShelf(
    history: List<HistoryEntity>,
    accentColor: Color,
    onResume: (HistoryEntity) -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = stringResource(R.string.continue_reading),
            eyebrow = "Pick Up",
            accent = accentColor,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(history, key = { it.mediaId }) { item ->
                val progress = if (item.totalPages > 0) {
                    ((item.pageIndex + 1).toFloat() / item.totalPages.toFloat()).coerceIn(0.05f, 1f)
                } else 0.25f

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.inkRaised,
                    border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
                    modifier = Modifier
                        .width(256.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onResume(item) }
                        .testTag("history_card_${item.mediaId}"),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            model = item.cover,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(52.dp)
                                .height(74.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.inkCard),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.mist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.chapterLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            LinearProgressIndicator(
                                progress = { progress },
                                color = accentColor,
                                trackColor = colors.inkCard,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = accentColor.copy(alpha = 0.14f),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Resume",
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaRailSection(
    title: String,
    eyebrow: String?,
    accent: Color,
    items: List<MangaMedia>,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    onOpenDetails: (Int, ApiProvider, String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = title,
            eyebrow = eyebrow,
            accent = accent,
            actionLabel = actionLabel,
            onActionClick = onAction,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.id }) { media ->
                MangaPosterCard(
                    media = media,
                    onClick = { onOpenDetails(media.id, media.provider, media.originalId) },
                    accentOverride = accent,
                    modifier = Modifier.width(126.dp),
                )
            }
        }
    }
}
