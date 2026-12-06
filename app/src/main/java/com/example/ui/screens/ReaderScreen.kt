package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.domain.model.NovelReaderTheme
import com.example.domain.model.ReaderContentType
import com.example.domain.model.ReaderMode
import com.example.ui.components.KindBadge
import com.example.ui.theme.LocalFlowbornColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalFlowbornColors.current

    var hudVisible by remember { mutableStateOf(true) }
    var showChapterSheet by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }

    val novelBg = when (state.novelTheme) {
        NovelReaderTheme.DARK -> colors.ink
        NovelReaderTheme.SEPIA -> Color(0xFFF4ECD8)
        NovelReaderTheme.LIGHT -> Color(0xFFFAFAFA)
    }
    val novelTextColor = when (state.novelTheme) {
        NovelReaderTheme.DARK -> colors.mist
        NovelReaderTheme.SEPIA -> Color(0xFF3A2D1F)
        NovelReaderTheme.LIGHT -> Color(0xFF181A1F)
    }
    val novelSubColor = when (state.novelTheme) {
        NovelReaderTheme.DARK -> colors.mistMuted
        NovelReaderTheme.SEPIA -> Color(0xFF6B5A45)
        NovelReaderTheme.LIGHT -> Color(0xFF5A6170)
    }

    val canvasBackground = if (state.contentType == ReaderContentType.NOVEL_TEXT) novelBg else Color.Black

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasBackground)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { hudVisible = !hudVisible }
            .testTag("reader_screen"),
    ) {
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = colors.accent)
                        Text(
                            text = if (state.isNovel) {
                                "Extracting novel chapter from ${state.activeSourceName}…"
                            } else {
                                "Loading pages from ${state.activeSourceName}…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.contentType == ReaderContentType.NOVEL_TEXT) novelSubColor else colors.mistMuted,
                        )
                    }
                }
            }

            state.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.inkRaised,
                        border = BorderStroke(1.dp, colors.inkBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = if (state.isNovel) "Novel chapter unavailable" else "Pages unavailable",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.mist,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = state.errorMessage ?: "Could not load chapter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mistMuted,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::retry,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colors.inkBorder),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = colors.mist,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.retry), color = colors.mist)
                                }
                                Button(
                                    onClick = { showSourceSheet = true },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accent,
                                        contentColor = colors.ink,
                                    ),
                                    modifier = Modifier.testTag("reader_error_switch_source"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Switch Source")
                                }
                            }
                        }
                    }
                }
            }

            state.contentType == ReaderContentType.NOVEL_TEXT -> {
                key(state.currentChapter?.id, state.activeSourceId) {
                    val startIdx = state.initialScrollIndex.coerceIn(
                        0,
                        (state.novelParagraphs.size - 1).coerceAtLeast(0),
                    )
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIdx)
                    LaunchedEffect(listState.firstVisibleItemIndex) {
                        val paragraphIndex = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                        viewModel.onPageVisible(paragraphIndex)
                    }
                    val fontFamily = if (state.novelSerif) FontFamily.Serif else FontFamily.SansSerif

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 92.dp, bottom = 148.dp, start = 20.dp, end = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("novel_reader_list"),
                    ) {
                        item(key = "novel_header") {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 680.dp)
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = state.chapterTitle.ifBlank {
                                        state.currentChapter?.displayLabel ?: state.title
                                    },
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = fontFamily,
                                    ),
                                    color = novelTextColor,
                                )
                                Text(
                                    text = "${state.activeSourceName} • ~${state.estimatedMinutes.coerceAtLeast(1)} min read • ${state.novelParagraphs.size} paragraphs",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = novelSubColor,
                                )
                            }
                        }

                        if (state.novelImages.isNotEmpty()) {
                            itemsIndexed(state.novelImages, key = { idx, url -> "ill_${idx}_$url" }) { idx, url ->
                                ReaderPageImage(
                                    url = url,
                                    pageNumber = idx + 1,
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier
                                        .widthIn(max = 640.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp)),
                                )
                            }
                        }

                        itemsIndexed(
                            state.novelParagraphs,
                            key = { idx, _ -> "p_$idx" },
                        ) { _, paragraph ->
                            Text(
                                text = paragraph,
                                color = novelTextColor,
                                fontSize = state.novelFontSizeSp.sp,
                                lineHeight = (state.novelFontSizeSp * 1.65f).sp,
                                fontFamily = fontFamily,
                                modifier = Modifier
                                    .widthIn(max = 680.dp)
                                    .fillMaxWidth(),
                            )
                        }

                        item(key = "novel_footer_nav") {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 680.dp)
                                    .fillMaxWidth()
                                    .padding(top = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::openPreviousChapter,
                                    border = BorderStroke(1.dp, novelSubColor.copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Previous", color = novelTextColor)
                                }
                                Button(
                                    onClick = viewModel::openNextChapter,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accent,
                                        contentColor = colors.ink,
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Next Chapter", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            state.readerMode == ReaderMode.WEBTOON -> {
                key(state.currentChapter?.id, state.activeSourceId) {
                    val startIdx = state.initialScrollIndex.coerceIn(
                        0,
                        (state.pageUrls.size - 1).coerceAtLeast(0),
                    )
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIdx)
                    LaunchedEffect(listState.firstVisibleItemIndex) {
                        viewModel.onPageVisible(listState.firstVisibleItemIndex)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(state.pageUrls, key = { idx, url -> "${idx}_$url" }) { idx, url ->
                            ReaderPageImage(
                                url = url,
                                pageNumber = idx + 1,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            else -> {
                key(state.currentChapter?.id, state.activeSourceId) {
                    val startPage = state.initialScrollIndex.coerceIn(
                        0,
                        (state.pageUrls.size - 1).coerceAtLeast(0),
                    )
                    val pagerState = rememberPagerState(
                        initialPage = startPage,
                        pageCount = { state.pageUrls.size },
                    )
                    LaunchedEffect(pagerState.currentPage) {
                        viewModel.onPageVisible(pagerState.currentPage)
                    }
                    HorizontalPager(
                        state = pagerState,
                        reverseLayout = state.readerMode == ReaderMode.RTL_MANGA,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        ReaderPageImage(
                            url = state.pageUrls[page],
                            pageNumber = page + 1,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        // Top Floating HUD
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = colors.ink.copy(alpha = 0.92f),
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("reader_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = colors.mist,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.mist,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = state.currentChapter?.displayLabel ?: state.activeSourceName,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.accentGlow,
                        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clickable { showSourceSheet = true }
                            .testTag("reader_source_switcher"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Switch Source",
                                tint = colors.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = state.activeSourceName,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                                maxLines = 1,
                            )
                        }
                    }
                    if (!state.isNovel && state.contentType != ReaderContentType.NOVEL_TEXT) {
                        IconButton(onClick = viewModel::toggleDataSaver) {
                            Icon(
                                imageVector = Icons.Rounded.DataSaverOn,
                                contentDescription = "Toggle Data Saver",
                                tint = if (state.dataSaver) colors.accent else colors.mistMuted,
                            )
                        }
                    }
                    IconButton(onClick = { showChapterSheet = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.List,
                            contentDescription = "Chapters",
                            tint = colors.mist,
                        )
                    }
                }
            }
        }

        // Bottom Floating HUD
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = colors.ink.copy(alpha = 0.94f),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = viewModel::openPreviousChapter) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Previous chapter",
                                tint = colors.mist,
                            )
                        }
                        val progressText = when {
                            state.contentType == ReaderContentType.NOVEL_TEXT && state.novelParagraphs.isNotEmpty() -> {
                                "¶ ${state.currentPageIndex + 1} / ${state.novelParagraphs.size} • ~${state.estimatedMinutes.coerceAtLeast(1)}m"
                            }
                            state.pageUrls.isNotEmpty() -> {
                                "Page ${state.currentPageIndex + 1} / ${state.pageUrls.size}"
                            }
                            else -> state.currentChapter?.displayLabel ?: ""
                        }
                        Text(
                            text = progressText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.mist,
                        )
                        IconButton(onClick = viewModel::openNextChapter) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Next chapter",
                                tint = colors.mist,
                            )
                        }
                    }

                    if (state.isNovel || state.contentType == ReaderContentType.NOVEL_TEXT) {
                        // Light Novel Typography & Theme Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = { viewModel.adjustNovelFontSize(-1.5f) },
                                label = { Text("A-", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.inkRaised,
                                    labelColor = colors.mist,
                                ),
                            )
                            FilterChip(
                                selected = false,
                                onClick = { viewModel.adjustNovelFontSize(1.5f) },
                                label = { Text("A+", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.inkRaised,
                                    labelColor = colors.mist,
                                ),
                            )
                            FilterChip(
                                selected = state.novelSerif,
                                onClick = viewModel::toggleNovelSerif,
                                label = {
                                    Text(
                                        text = if (state.novelSerif) "Serif" else "Sans",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accentGlow,
                                    selectedLabelColor = colors.accent,
                                    containerColor = colors.inkRaised,
                                    labelColor = colors.mistMuted,
                                ),
                            )
                            NovelReaderTheme.entries.forEach { theme ->
                                val selected = state.novelTheme == theme
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setNovelTheme(theme) },
                                    label = { Text(theme.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.accentGlow,
                                        selectedLabelColor = colors.accent,
                                        containerColor = colors.inkRaised,
                                        labelColor = colors.mistMuted,
                                    ),
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        ) {
                            ReaderMode.entries.forEach { mode ->
                                val selected = state.readerMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setReaderMode(mode) },
                                    label = {
                                        Text(
                                            text = when (mode) {
                                                ReaderMode.WEBTOON -> "Webtoon"
                                                ReaderMode.RTL_MANGA -> "RTL Manga"
                                                ReaderMode.LTR_PAGED -> "LTR Paged"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.accentGlow,
                                        selectedLabelColor = colors.accent,
                                        containerColor = colors.inkRaised,
                                        labelColor = colors.mistMuted,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChapterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showChapterSheet = false },
            containerColor = colors.inkRaised,
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.chapters, key = { it.id }) { ch ->
                    val current = ch.id == state.currentChapter?.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (current) colors.accentGlow else colors.inkCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showChapterSheet = false
                                viewModel.selectChapter(ch)
                            },
                    ) {
                        Text(
                            text = ch.displayLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (current) colors.accent else colors.mist,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
        }
    }

    if (showSourceSheet) {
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
                        text = "Every native mirror and EverythingMoe site extracts directly inside Flowborn",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mistMuted,
                    )
                }

                item {
                    Text(
                        text = "IN-APP NATIVE READERS (${state.nativeSources.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                items(state.nativeSources, key = { it.id }) { src ->
                    val isSelected = src.id == state.activeSourceId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) colors.accentGlow else colors.inkCard,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) colors.accent else colors.inkBorder,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSourceSheet = false
                                viewModel.switchSource(src.id)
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
                                    color = if (isSelected) colors.accent else colors.mist,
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
                                    tint = colors.accent,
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
                            color = if (isActive) colors.accentGlow else colors.inkCard,
                            border = BorderStroke(1.dp, if (isActive) colors.accent else colors.inkBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSourceSheet = false
                                    viewModel.switchEverythingMoeSource(src)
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
                                            color = if (isActive) colors.accent else colors.mist,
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
                                    contentDescription = "Switch to ${src.name}",
                                    tint = colors.accent,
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
private fun ReaderPageImage(
    url: String,
    pageNumber: Int,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    SubcomposeAsyncImage(
        model = url,
        contentDescription = "Page $pageNumber",
        contentScale = contentScale,
        loading = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .background(colors.ink),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = colors.accent,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(colors.inkRaised),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Page $pageNumber failed to decode • Try Switch Source",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mistMuted,
                )
            }
        },
        modifier = modifier,
    )
}
