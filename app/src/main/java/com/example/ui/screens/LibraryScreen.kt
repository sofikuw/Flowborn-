package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.HistoryEntity
import com.example.data.local.LibraryEntity
import com.example.domain.model.ApiProvider
import com.example.domain.model.MediaKind
import com.example.domain.model.ReadingStatus
import com.example.ui.components.ConnectTrackerDialog
import com.example.ui.components.EmptyOrRetryCard
import com.example.ui.components.KindBadge
import com.example.ui.components.ProviderSwitcherToolbarButton
import com.example.ui.components.brandAccent
import com.example.ui.theme.LocalFlowbornColors
import com.example.ui.theme.Mint

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenDetails: (LibraryEntity) -> Unit,
    onOpenDiscover: () -> Unit,
    onResumeHistory: (HistoryEntity) -> Unit,
    onOpenProviderSwitcher: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isConnecting by viewModel.isConnectingTracker.collectAsStateWithLifecycle()
    val colors = LocalFlowbornColors.current
    val providerAccent by animateColorAsState(
        targetValue = state.activeProvider.brandAccent(),
        animationSpec = tween(420),
        label = "libraryProviderAccent",
    )

    var connectDialogProvider by remember { mutableStateOf<ApiProvider?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ink)
            .testTag("library_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.mist,
                )
                Text(
                    text = "${state.totalCount} tracked · AniList · MAL · Kitsu",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mistMuted,
                )
            }
            ProviderSwitcherToolbarButton(
                activeProvider = state.activeProvider,
                health = state.activeHealth,
                badgeCount = state.totalCount.takeIf { it > 0 },
                onClick = onOpenProviderSwitcher,
            )
        }

        // Connected Trackers Two-Way Sync Bar (AniList / MAL / Kitsu)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.inkRaised.copy(alpha = 0.86f),
            border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("library_tracker_sync_strip"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(ApiProvider.entries) { provider ->
                            val auth = state.authStateMap[provider]
                            val connected = auth?.isAuthenticated == true
                            val brand = provider.brandAccent()
                            Surface(
                                shape = CircleShape,
                                color = if (connected) brand.copy(alpha = 0.14f) else colors.inkCard,
                                border = BorderStroke(
                                    0.75.dp,
                                    if (connected) brand.copy(alpha = 0.50f) else colors.mist.copy(alpha = 0.10f),
                                ),
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .clickable { connectDialogProvider = provider }
                                    .testTag("library_tracker_pill_${provider.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.AddLink,
                                        contentDescription = null,
                                        tint = if (connected) Mint else colors.mistMuted,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (connected) {
                                            auth?.username?.takeIf { it.isNotBlank() } ?: provider.shortBadge
                                        } else {
                                            provider.shortBadge
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (connected) colors.mist else colors.mistMuted,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        shape = CircleShape,
                        color = providerAccent,
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !state.syncStatus.isSyncing) {
                                viewModel.syncTrackersNow()
                            }
                            .testTag("library_sync_now_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (state.syncStatus.isSyncing) {
                                CircularProgressIndicator(
                                    color = colors.ink,
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = "Sync trackers now",
                                    tint = colors.ink,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.sync_now),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.ink,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                state.syncStatus.lastSummary?.let { summary ->
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.syncStatus.isError) colors.coral else colors.mistMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Status & History tabs
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                val selected = !state.showHistoryTab && state.selectedStatus == null
                StatusPillChip(
                    label = "All",
                    selected = selected,
                    accent = providerAccent,
                    onClick = { viewModel.selectStatus(null) },
                )
            }
            items(ReadingStatus.entries) { status ->
                val selected = !state.showHistoryTab && state.selectedStatus == status
                StatusPillChip(
                    label = status.label,
                    selected = selected,
                    accent = providerAccent,
                    onClick = { viewModel.selectStatus(status) },
                )
            }
            item {
                StatusPillChip(
                    label = "History (${state.history.size})",
                    selected = state.showHistoryTab,
                    accent = providerAccent,
                    onClick = { viewModel.showHistory(true) },
                )
            }
        }

        if (!state.showHistoryTab) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(MediaKind.entries) { kind ->
                    val selected = state.selectedKind == kind
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) colors.inkCardHover else Color.Transparent,
                        border = BorderStroke(
                            0.75.dp,
                            if (selected) colors.mistMuted.copy(alpha = 0.45f) else colors.mist.copy(alpha = 0.08f),
                        ),
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.selectKind(kind) },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = kind.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) colors.mist else colors.mistDim,
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
        }

        AnimatedContent(
            targetState = Pair(state.activeProvider, state.showHistoryTab),
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
            label = "libraryContentMorph",
            modifier = Modifier.weight(1f),
        ) { (_, showingHistory) ->
            if (showingHistory) {
                if (state.history.isEmpty()) {
                    EmptyOrRetryCard(
                        title = "No reading history yet",
                        subtitle = "Chapters you open appear here so you can jump right back in.",
                        actionLabel = "Browse Catalog",
                        onAction = onOpenDiscover,
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = viewModel::clearHistory) {
                                Text("Clear history", color = colors.coral)
                            }
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 114.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.history, key = { it.mediaId }) { h ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.inkRaised,
                                    border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onResumeHistory(h) },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        AsyncImage(
                                            model = h.cover,
                                            contentDescription = h.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(52.dp)
                                                .height(74.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(colors.inkCard),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = h.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = colors.mist,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = h.chapterLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = providerAccent,
                                            )
                                            if (h.totalPages > 0) {
                                                Text(
                                                    text = "Position ${h.pageIndex + 1} of ${h.totalPages}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.mistMuted,
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Resume",
                                            tint = providerAccent,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (state.items.isEmpty()) {
                EmptyOrRetryCard(
                    title = "Your shelf is empty",
                    subtitle = "Save titles from Discover or connect AniList, MAL, or Kitsu above to pull your reading list.",
                    actionLabel = "Explore Catalog",
                    onAction = onOpenDiscover,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 114.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 114.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(state.items, key = { it.mediaId }) { item ->
                        LibraryPosterCard(
                            item = item,
                            accent = providerAccent,
                            onOpen = { onOpenDetails(item) },
                            onRemove = { viewModel.removeItem(item.mediaId) },
                        )
                    }
                }
            }
        }
    }

    connectDialogProvider?.let { provider ->
        ConnectTrackerDialog(
            provider = provider,
            initialClientId = viewModel.getCustomClientId(provider),
            builtInOAuthUrl = { override -> viewModel.buildOAuthUrl(provider, override) },
            isBusy = isConnecting,
            onSaveClientId = { cid -> viewModel.saveCustomClientId(provider, cid) },
            onConnectKitsuCredentials = { user, pass ->
                viewModel.signInKitsu(user, pass) { ok ->
                    if (ok) connectDialogProvider = null
                }
            },
            onConnectTokenOrUrl = { raw ->
                viewModel.connectWithInput(provider, raw) { ok ->
                    if (ok) connectDialogProvider = null
                }
            },
            onDismiss = { connectDialogProvider = null },
        )
    }
}

@Composable
private fun StatusPillChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Surface(
        shape = CircleShape,
        color = if (selected) accent else colors.inkRaised,
        border = BorderStroke(
            0.75.dp,
            if (selected) accent else colors.mist.copy(alpha = 0.08f),
        ),
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.ink else colors.mistMuted,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun LibraryPosterCard(
    item: LibraryEntity,
    accent: Color,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    val kind = runCatching { MediaKind.valueOf(item.kind) }.getOrDefault(MediaKind.MANGA)

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.inkCard,
            border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = item.cover,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        ),
                )
                KindBadge(
                    kind = kind,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                )
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove from library",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(16.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = ReadingStatus.fromKey(item.readingStatus).label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.chaptersRead > 0 || item.chaptersTotal != null) {
                        val chText = if (item.chaptersTotal != null) {
                            "${item.chaptersRead}/${item.chaptersTotal}"
                        } else {
                            "Ch.${item.chaptersRead}"
                        }
                        Text(
                            text = chText,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.mist,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
