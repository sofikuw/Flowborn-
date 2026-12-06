package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.HistoryEntity
import com.example.data.provider.MediaDataNormalizer
import com.example.domain.model.ApiProvider
import com.example.domain.model.ChapterInfo
import com.example.domain.model.MangaMedia
import com.example.domain.model.MangaRelation
import com.example.domain.model.MangaTrailer
import com.example.domain.model.MediaKind
import com.example.domain.model.ProviderHealthInfo
import com.example.domain.model.ReadingStatus
import com.example.domain.model.SourceExtension
import com.example.ui.components.EmptyOrRetryCard
import com.example.ui.components.KindBadge
import com.example.ui.components.MangaPosterCard
import com.example.ui.components.ProviderLogoMark
import com.example.ui.components.ProviderSwitcherToolbarButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerBox
import com.example.ui.components.brandAccent
import com.example.ui.theme.Amber
import com.example.ui.theme.LocalFlowbornColors

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    viewModel: DetailsViewModel,
    onBack: () -> Unit,
    onOpenReader: (MangaMedia, HistoryEntity?, ChapterInfo?) -> Unit,
    onOpenRecommendation: (Int, ApiProvider, String) -> Unit,
    onOpenProviderSwitcher: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalFlowbornColors.current
    val providerAccent by animateColorAsState(
        targetValue = state.activeProvider.brandAccent(),
        animationSpec = tween(420),
        label = "detailsProviderAccent",
    )

    var activeTrailer by remember { mutableStateOf<MangaTrailer?>(null) }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var showStatusMenu by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ink)
            .testTag("details_screen"),
    ) {
        when {
            state.isLoading && state.media == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = colors.mist,
                        )
                    }
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(20.dp)),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                }
            }

            state.errorMessage != null && state.media == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = colors.mist,
                        )
                    }
                    EmptyOrRetryCard(
                        title = "Unable to open entry",
                        subtitle = state.errorMessage ?: "Please try again.",
                        actionLabel = stringResource(R.string.retry),
                        onAction = viewModel::retry,
                    )
                }
            }

            state.media != null -> {
                val media = state.media!!
                val isNovel = media.kind == MediaKind.LIGHT_NOVEL

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // 1. Immersive Banner + Cover Header
                    item {
                        DetailsHeroHeader(
                            media = media,
                            activeProvider = state.activeProvider,
                            activeHealth = state.activeHealth,
                            accentColor = providerAccent,
                            onBack = onBack,
                            isSaved = state.isSaved,
                            onToggleSave = viewModel::toggleSave,
                            onOpenProviderSwitcher = onOpenProviderSwitcher,
                        )
                    }

                    // 2. Primary Read CTA (works natively for Manga, Manhwa, Manhua, AND Light Novels!) + Reading Status
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val resumeLabel = when {
                                    state.history != null -> "Continue • ${state.history!!.chapterLabel}"
                                    isNovel -> stringResource(R.string.read_novel)
                                    else -> stringResource(R.string.read_now)
                                }
                                val targetChapter = state.history?.let { hist ->
                                    state.chapters.firstOrNull { it.id == hist.itemId }
                                } ?: state.chapters.lastOrNull()

                                Button(
                                    onClick = { onOpenReader(media, state.history, targetChapter) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = providerAccent,
                                        contentColor = colors.ink,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("details_read_button"),
                                ) {
                                    Icon(
                                        imageVector = if (isNovel) {
                                            Icons.AutoMirrored.Rounded.MenuBook
                                        } else {
                                            Icons.Rounded.AutoStories
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = resumeLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }

                                Box {
                                    OutlinedButton(
                                        onClick = { showStatusMenu = true },
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.14f)),
                                        modifier = Modifier.height(48.dp),
                                    ) {
                                        Text(
                                            text = if (state.isSaved) state.readingStatus.label else "Track",
                                            color = if (state.isSaved) providerAccent else colors.mist,
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showStatusMenu,
                                        onDismissRequest = { showStatusMenu = false },
                                    ) {
                                        ReadingStatus.entries.forEach { st ->
                                            DropdownMenuItem(
                                                text = { Text(st.label) },
                                                onClick = {
                                                    showStatusMenu = false
                                                    viewModel.updateReadingStatus(st)
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.connectedTrackers.isNotEmpty() || state.chaptersRead > 0) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.inkRaised.copy(alpha = 0.78f),
                                    border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            val trackerNames = if (state.connectedTrackers.isNotEmpty()) {
                                                state.connectedTrackers.joinToString(" · ") { it.shortBadge }
                                            } else {
                                                "No external tracker linked"
                                            }
                                            Text(
                                                text = "Progress: Ch. ${state.chaptersRead}${media.chapters?.let { " / $it" } ?: ""}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.mist,
                                            )
                                            Text(
                                                text = "Connected: $trackerNames",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.mistMuted,
                                            )
                                        }
                                        if (state.connectedTrackers.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = viewModel::syncCurrentToTrackers,
                                                enabled = !state.isSyncingTrackers,
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(0.75.dp, providerAccent.copy(alpha = 0.55f)),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.testTag("details_sync_trackers_button"),
                                            ) {
                                                if (state.isSyncingTrackers) {
                                                    CircularProgressIndicator(
                                                        color = providerAccent,
                                                        modifier = Modifier.size(14.dp),
                                                        strokeWidth = 2.dp,
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Sync,
                                                        contentDescription = null,
                                                        tint = providerAccent,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Sync",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = providerAccent,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Official Manga / Light Novel Trailer (ONLY when trailer exists)
                    media.trailer?.let { trailer ->
                        item {
                            TrailerFeatureCard(
                                trailer = trailer,
                                title = media.displayTitle,
                                accentColor = providerAccent,
                                onWatch = { activeTrailer = trailer },
                            )
                        }
                    }

                    // 4. Story Continuation / Sequel Highlight
                    if (media.continuations.isNotEmpty()) {
                        item {
                            ContinuationSection(
                                continuations = media.continuations,
                                accentColor = providerAccent,
                                onOpenEntry = { relId ->
                                    val (prov, origId) = MediaDataNormalizer.inferProviderAndOriginalId(relId)
                                    onOpenRecommendation(relId, prov, origId)
                                },
                            )
                        }
                    }

                    // 5. Synopsis & Genres
                    if (media.cleanDescription.isNotBlank() || media.genres.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (media.cleanDescription.isNotBlank()) {
                                    Text(
                                        text = "Synopsis",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.mist,
                                    )
                                    Text(
                                        text = media.cleanDescription,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.mistMuted,
                                        maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded },
                                    )
                                    if (media.cleanDescription.length > 180) {
                                        Text(
                                            text = if (synopsisExpanded) "Show less" else "Read more",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = providerAccent,
                                            modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded },
                                        )
                                    }
                                }

                                if (media.genres.isNotEmpty() || media.tags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        (media.genres + media.tags.take(4)).distinct().forEach { tag ->
                                            AssistChip(
                                                onClick = {},
                                                label = {
                                                    Text(
                                                        text = tag,
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                },
                                                colors = AssistChipDefaults.assistChipColors(
                                                    containerColor = colors.inkCard,
                                                    labelColor = colors.mistMuted,
                                                ),
                                                border = AssistChipDefaults.assistChipBorder(
                                                    enabled = true,
                                                    borderColor = colors.inkBorder,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 6. Related Manga & Light Novels
                    if (media.otherRelations.isNotEmpty()) {
                        item {
                            RelatedWorksSection(
                                relations = media.otherRelations,
                                accentColor = providerAccent,
                                onOpenEntry = { relId ->
                                    val (prov, origId) = MediaDataNormalizer.inferProviderAndOriginalId(relId)
                                    onOpenRecommendation(relId, prov, origId)
                                },
                            )
                        }
                    }

                    // 6b. In-App EverythingMoe Sources Strip (zero external links — switches in-app!)
                    if (state.everythingMoeSources.isNotEmpty()) {
                        item {
                            EverythingMoeSourcesStrip(
                                sources = state.everythingMoeSources,
                                activeSourceName = state.activeSourceName,
                                accentColor = providerAccent,
                                onSelectSource = viewModel::selectEverythingMoeSource,
                            )
                        }
                    }

                    // 7. Chapters Section (Unified for Visual Manga/Manhwa/Manhua & Light Novels!)
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isNovel) {
                                        "Novel Chapters (${state.chapters.size})"
                                    } else {
                                        "Chapters (${state.chapters.size})"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.mist,
                                )
                                val sub = buildString {
                                    append("Source: ${state.activeSourceName}")
                                    state.matchedSourceTitle?.let { append(" • $it") }
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mistMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { showSourceSheet = true },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, providerAccent.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("details_switch_source_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = "Switch Source",
                                        tint = providerAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Source",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = providerAccent,
                                    )
                                }
                                IconButton(onClick = viewModel::toggleSortOrder) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapVert,
                                        contentDescription = "Sort chapters",
                                        tint = providerAccent,
                                    )
                                }
                            }
                        }
                    }

                    if (state.isChaptersLoading) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = providerAccent,
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                )
                            }
                        }
                    } else if (state.chapters.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.inkRaised,
                                border = BorderStroke(1.dp, colors.inkBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "No English chapters matched on ${state.activeSourceName}. Switch to another native reader or EverythingMoe source to read in-app.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.mistMuted,
                                    )
                                    Button(
                                        onClick = { showSourceSheet = true },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = providerAccent,
                                            contentColor = colors.ink,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SwapHoriz,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Switch Source (${state.nativeSources.size + state.everythingMoeSources.size})")
                                    }
                                }
                            }
                        }
                    } else {
                        items(state.chapters.take(120), key = { it.id }) { chapter ->
                            val isCurrent = state.history?.itemId == chapter.id
                            ChapterRowItem(
                                chapter = chapter,
                                isLastRead = isCurrent,
                                accentColor = providerAccent,
                                onClick = { onOpenReader(media, state.history, chapter) },
                            )
                        }
                    }

                    // 8. Recommendations (Manga & Light Novels only)
                    if (media.recommendations.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SectionHeader(
                                    title = "Similar Reads",
                                    accent = providerAccent,
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(media.recommendations, key = { it.id }) { rec ->
                                        MangaPosterCard(
                                            media = rec,
                                            accentOverride = providerAccent,
                                            onClick = { onOpenRecommendation(rec.id, rec.provider, rec.originalId) },
                                            modifier = Modifier.width(122.dp),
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

    activeTrailer?.let { trailer ->
        TrailerPlayerDialog(
            trailer = trailer,
            onDismiss = { activeTrailer = null },
        )
    }

    if (showSourceSheet && state.media != null) {
        ModalBottomSheet(
            onDismissRequest = { showSourceSheet = false },
            containerColor = colors.inkRaised,
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        text = "Switch In-App Source",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.mist,
                    )
                    Text(
                        text = "Pick any native mirror or scraped EverythingMoe site — reads directly inside Flowborn",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mistMuted,
                    )
                }

                item {
                    Text(
                        text = "IN-APP NATIVE EXTRACTORS",
                        style = MaterialTheme.typography.labelMedium,
                        color = providerAccent,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                items(state.nativeSources, key = { it.id }) { src ->
                    val isSelected = src.id == state.activeSourceId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) providerAccent.copy(alpha = 0.14f) else colors.inkCard,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) providerAccent else colors.inkBorder,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSourceSheet = false
                                viewModel.selectNativeSource(src.id)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = src.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) providerAccent else colors.mist,
                                )
                                Text(
                                    text = src.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mistMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Active",
                                    tint = providerAccent,
                                )
                            }
                        }
                    }
                }

                if (state.everythingMoeSources.isNotEmpty()) {
                    item {
                        Text(
                            text = "EVERYTHINGMOE IN-APP SOURCES (${state.everythingMoeSources.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.sky,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(state.everythingMoeSources, key = { it.id }) { src ->
                        val isActive = state.activeSourceName.equals(src.name, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isActive) providerAccent.copy(alpha = 0.14f) else colors.inkCard,
                            border = BorderStroke(1.dp, if (isActive) providerAccent else colors.inkBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSourceSheet = false
                                    viewModel.selectEverythingMoeSource(src)
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    src.supportedKinds.firstOrNull()?.let { KindBadge(kind = it) }
                                    Column {
                                        Text(
                                            text = src.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isActive) providerAccent else colors.mist,
                                        )
                                        Text(
                                            text = src.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.mistMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.AutoStories,
                                    contentDescription = "Load in-app from ${src.name}",
                                    tint = providerAccent,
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
private fun DetailsHeroHeader(
    media: MangaMedia,
    activeProvider: ApiProvider,
    activeHealth: ProviderHealthInfo?,
    accentColor: Color,
    onBack: () -> Unit,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onOpenProviderSwitcher: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Box(modifier = Modifier.fillMaxWidth()) {
        AsyncImage(
            model = media.bestBanner,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            colors.ink.copy(alpha = 0.42f),
                            colors.ink.copy(alpha = 0.85f),
                            colors.ink,
                        )
                    )
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.inkRaised.copy(alpha = 0.85f),
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("details_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = colors.mist,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderSwitcherToolbarButton(
                        activeProvider = activeProvider,
                        health = activeHealth,
                        onClick = onOpenProviderSwitcher,
                    )
                    Surface(
                        shape = CircleShape,
                        color = colors.inkRaised.copy(alpha = 0.85f),
                    ) {
                        IconButton(
                            onClick = onToggleSave,
                            modifier = Modifier.testTag("details_save_button"),
                        ) {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "Save",
                                tint = if (isSaved) accentColor else colors.mist,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                AsyncImage(
                    model = media.bestCover,
                    contentDescription = media.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(116.dp)
                        .aspectRatio(0.69f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.inkCard),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KindBadge(kind = media.kind)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ProviderLogoMark(provider = media.provider, size = 16.dp)
                            Text(
                                text = media.provider.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = accentColor,
                            )
                        }
                        Text(
                            text = media.formattedStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mistMuted,
                        )
                    }

                    Text(
                        text = media.displayTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.mist,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (media.authors.isNotEmpty()) {
                        Text(
                            text = media.authors.first(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mistMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        media.formattedRating?.let { rating ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = Amber,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "$rating★",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.mist,
                                )
                            }
                        }
                        media.chapters?.let { ch ->
                            Text(
                                text = "$ch chapters",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.mistMuted,
                            )
                        }
                        media.volumes?.let { vol ->
                            Text(
                                text = "$vol vols",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.mistMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrailerFeatureCard(
    trailer: MangaTrailer,
    title: String,
    accentColor: Color,
    onWatch: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Promotional Trailer",
            style = MaterialTheme.typography.titleMedium,
            color = colors.mist,
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.inkRaised,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(174.dp)
                .clickable(onClick = onWatch)
                .testTag("details_trailer_card"),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = trailer.bestThumbnail,
                    contentDescription = "Official trailer for $title",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accentColor,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.watch_trailer),
                                tint = colors.ink,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.watch_trailer),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                        )
                        Text(
                            text = "Tap to play ${trailer.site.replaceFirstChar { it.uppercase() }} PV",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinuationSection(
    continuations: List<MangaRelation>,
    accentColor: Color,
    onOpenEntry: (Int) -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayCircle,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Story Continuation",
                style = MaterialTheme.typography.titleMedium,
                color = colors.mist,
            )
        }

        continuations.forEach { sequel ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.inkRaised,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenEntry(sequel.id) }
                    .testTag("continuation_card_${sequel.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(
                        model = sequel.coverUrl,
                        contentDescription = sequel.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(56.dp)
                            .height(82.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.inkCard),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            KindBadge(kind = sequel.kind)
                            Text(
                                text = "SEQUEL",
                                style = MaterialTheme.typography.labelSmall,
                                color = accentColor,
                            )
                        }
                        Text(
                            text = sequel.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.mist,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildList {
                            sequel.chapters?.let { add("$it ch") }
                            sequel.volumes?.let { add("$it vols") }
                            sequel.averageScore?.let { add("$it%") }
                        }.joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mistMuted,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Open continuation",
                        tint = accentColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun RelatedWorksSection(
    relations: List<MangaRelation>,
    accentColor: Color,
    onOpenEntry: (Int) -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.related_works_header),
            accent = accentColor,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(relations, key = { "${it.id}_${it.relationType}" }) { rel ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.inkRaised,
                    border = BorderStroke(1.dp, colors.inkBorder),
                    modifier = Modifier
                        .width(134.dp)
                        .clickable { onOpenEntry(rel.id) },
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.72f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.inkCard),
                        ) {
                            AsyncImage(
                                model = rel.coverUrl,
                                contentDescription = rel.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            KindBadge(
                                kind = rel.kind,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = rel.relationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = rel.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mist,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterRowItem(
    chapter: ChapterInfo,
    isLastRead: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isLastRead) accentColor.copy(alpha = 0.14f) else colors.inkRaised.copy(alpha = 0.72f),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isLastRead) accentColor.copy(alpha = 0.50f) else colors.mist.copy(alpha = 0.07f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("chapter_item_${chapter.id}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = chapter.displayLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.mist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildList {
                    chapter.scanlationGroup?.let { add(it) }
                    if (chapter.pagesCount > 0) {
                        add("${chapter.pagesCount} pages")
                    } else if (chapter.isNovel) {
                        add("Light Novel")
                    }
                    chapter.publishedAt?.let { add(it) }
                }.joinToString(" • ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mistMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isLastRead) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Last read",
                    tint = accentColor,
                )
            }
        }
    }
}

@Composable
private fun EverythingMoeSourcesStrip(
    sources: List<SourceExtension>,
    activeSourceName: String,
    accentColor: Color,
    onSelectSource: (SourceExtension) -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = "In-App EverythingMoe Sources",
            accent = accentColor,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(sources, key = { it.id }) { src ->
                val active = src.name.equals(activeSourceName, ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) accentColor.copy(alpha = 0.14f) else colors.inkRaised,
                    border = BorderStroke(1.dp, if (active) accentColor else colors.inkBorder),
                    modifier = Modifier
                        .clickable { onSelectSource(src) }
                        .testTag("em_source_chip_${src.id}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        src.supportedKinds.firstOrNull()?.let { kind ->
                            KindBadge(kind = kind)
                        }
                        Text(
                            text = src.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (active) accentColor else colors.mist,
                        )
                        Icon(
                            imageVector = if (active) Icons.Rounded.CheckCircle else Icons.Rounded.AutoStories,
                            contentDescription = "Read in-app on ${src.name}",
                            tint = accentColor,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TrailerPlayerDialog(
    trailer: MangaTrailer,
    onDismiss: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.inkRaised,
            border = BorderStroke(1.dp, colors.inkBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Official Promotional Trailer",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.mist,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close trailer",
                            tint = colors.mistMuted,
                        )
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            webChromeClient = WebChromeClient()
                            webViewClient = WebViewClient()
                            loadUrl(trailer.embedUrl)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(trailer.watchUrl))
                                )
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open in YouTube", color = colors.accent)
                    }
                }
            }
        }
    }
}
