package com.example.ui.screens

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.ApiProvider
import com.example.domain.model.DiscoverSort
import com.example.domain.model.MediaKind
import com.example.ui.components.EmptyOrRetryCard
import com.example.ui.components.MangaPosterCard
import com.example.ui.components.ProviderSwitcherToolbarButton
import com.example.ui.components.ShimmerBox
import com.example.ui.components.brandAccent
import com.example.ui.theme.LocalFlowbornColors
import kotlinx.coroutines.delay

@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    focusSearch: Boolean = false,
    onOpenDetails: (Int, ApiProvider, String) -> Unit,
    onOpenProviderSwitcher: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalFlowbornColors.current
    val providerAccent by animateColorAsState(
        targetValue = state.activeProvider.brandAccent(),
        animationSpec = tween(420),
        label = "discoverProviderAccent",
    )
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            delay(140)
            runCatching { focusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ink)
            .testTag("discover_screen"),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
        ) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(providerAccent.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.80f, 0f),
                    radius = size.width * 0.85f,
                ),
                radius = size.width * 0.85f,
                center = Offset(size.width * 0.80f, 0f),
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.discover_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.mist,
                        )
                        Text(
                            text = "${stringResource(R.string.discover_subtitle)} · ${state.activeProvider.displayName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mistMuted,
                        )
                    }
                    ProviderSwitcherToolbarButton(
                        activeProvider = state.activeProvider,
                        health = state.activeHealth,
                        onClick = onOpenProviderSwitcher,
                    )
                }

                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::updateQuery,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.discover_search_hint),
                            color = colors.mistDim,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = providerAccent,
                        )
                    },
                    trailingIcon = {
                        if (state.query.isNotBlank()) {
                            IconButton(onClick = { viewModel.updateQuery("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = colors.mistMuted,
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.inkRaised,
                        unfocusedContainerColor = colors.inkRaised.copy(alpha = 0.85f),
                        focusedBorderColor = providerAccent,
                        unfocusedBorderColor = colors.mist.copy(alpha = 0.08f),
                        focusedTextColor = colors.mist,
                        unfocusedTextColor = colors.mist,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("discover_search_input"),
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(MediaKind.entries) { kind ->
                    val selected = state.selectedKind == kind
                    Surface(
                        shape = CircleShape,
                        color = if (selected) providerAccent else colors.inkRaised,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (selected) providerAccent else colors.mist.copy(alpha = 0.08f),
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .clickable { viewModel.selectKind(kind) },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 15.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = kind.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.ink else colors.mistMuted,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(DiscoverSort.entries) { sort ->
                    val selected = state.selectedSort == sort
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) colors.inkCardHover else Color.Transparent,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (selected) colors.mistMuted.copy(alpha = 0.45f) else colors.mist.copy(alpha = 0.08f),
                        ),
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.selectSort(sort) },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = sort.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) colors.mist else colors.mistDim,
                            )
                        }
                    }
                }
                items(DiscoverViewModel.GENRES) { genre ->
                    val selected = state.selectedGenre == genre
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) providerAccent.copy(alpha = 0.16f) else Color.Transparent,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (selected) providerAccent.copy(alpha = 0.55f) else colors.mist.copy(alpha = 0.08f),
                        ),
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.selectGenre(genre) },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = genre,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) providerAccent else colors.mistMuted,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedContent(
                targetState = state.activeProvider,
                transitionSpec = {
                    (fadeIn(tween(240)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240))) togetherWith
                        (fadeOut(tween(160)) + scaleOut(targetScale = 1.03f, animationSpec = tween(160)))
                },
                label = "discoverProviderMorph",
                modifier = Modifier.weight(1f),
            ) { _ ->
                when {
                    state.isLoading && state.items.isEmpty() -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 114.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 114.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            items(12) {
                                ShimmerBox(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.68f)
                                        .clip(RoundedCornerShape(16.dp)),
                                )
                            }
                        }
                    }

                    state.errorMessage != null && state.items.isEmpty() -> {
                        EmptyOrRetryCard(
                            title = "Couldn't load catalog",
                            subtitle = state.errorMessage ?: "Please try again.",
                            actionLabel = stringResource(R.string.retry),
                            onAction = viewModel::retry,
                        )
                    }

                    state.items.isEmpty() -> {
                        EmptyOrRetryCard(
                            title = "No matching titles",
                            subtitle = "Try clearing your search or switching formats.",
                            actionLabel = "Reset filters",
                            onAction = {
                                viewModel.updateQuery("")
                                viewModel.selectKind(MediaKind.ALL)
                                viewModel.selectGenre("All")
                            },
                        )
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 114.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 114.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(state.items, key = { _, item -> item.id }) { index, media ->
                                if (index >= state.items.lastIndex - 3 && state.canLoadMore) {
                                    LaunchedEffect(state.items.size) {
                                        viewModel.loadMore()
                                    }
                                }
                                MangaPosterCard(
                                    media = media,
                                    accentOverride = providerAccent,
                                    onClick = { onOpenDetails(media.id, media.provider, media.originalId) },
                                )
                            }

                            if (state.isLoadingMore) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            color = providerAccent,
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 2.5.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
