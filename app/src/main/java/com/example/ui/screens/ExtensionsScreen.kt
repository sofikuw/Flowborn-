package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.MediaKind
import com.example.ui.components.EmptyOrRetryCard
import com.example.ui.components.KindBadge
import com.example.ui.theme.LocalFlowbornColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtensionsScreen(viewModel: ExtensionsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalFlowbornColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ink)
            .testTag("extensions_screen"),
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
                    text = stringResource(R.string.extensions_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.mist,
                )
                Text(
                    text = if (state.scrapedCount > 0) {
                        "${state.scrapedCount} Manga, Manhwa & Light Novel sites scraped in-app"
                    } else {
                        stringResource(R.string.extensions_subtitle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mistMuted,
                    maxLines = 2,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = { viewModel.syncEverythingMoe(forceRefresh = true) },
                enabled = !state.isSyncing,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.ink,
                ),
                modifier = Modifier.testTag("sync_everythingmoe_button"),
            ) {
                if (state.isSyncing) {
                    CircularProgressIndicator(
                        color = colors.ink,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text("Sync", style = MaterialTheme.typography.labelLarge)
            }
        }

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::updateQuery,
            placeholder = {
                Text("Search scraped in-app sources…", color = colors.mistDim)
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.accent,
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
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.inkRaised,
                unfocusedContainerColor = colors.inkRaised.copy(alpha = 0.85f),
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = colors.mist.copy(alpha = 0.08f),
                focusedTextColor = colors.mist,
                unfocusedTextColor = colors.mist,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )

        val filterKinds = listOf(MediaKind.ALL, MediaKind.MANGA, MediaKind.MANHWA, MediaKind.LIGHT_NOVEL)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filterKinds) { kind ->
                val selected = state.selectedKind == kind
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectKind(kind) },
                    label = { Text(kind.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.accentGlow,
                        selectedLabelColor = colors.accent,
                        containerColor = colors.inkRaised,
                        labelColor = colors.mistMuted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = colors.inkBorder,
                        selectedBorderColor = colors.accent,
                    ),
                )
            }
        }

        if (state.sources.isEmpty()) {
            EmptyOrRetryCard(
                title = "No matching sources",
                subtitle = "Tap Sync to fetch Manga, Manhwa & Light Novel extractors.",
                actionLabel = "Sync Sources",
                onAction = { viewModel.syncEverythingMoe(forceRefresh = true) },
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.sources, key = { it.id }) { source ->
                    val health = state.healthMap[source.id]
                    val isChecking = state.checkingId == source.id

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.inkRaised,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (source.fromEverythingMoe) colors.mist.copy(alpha = 0.08f) else colors.accent.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        source.rank?.let { r ->
                                            Text(
                                                text = "#$r",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.accent,
                                            )
                                        }
                                        Text(
                                            text = source.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.mist,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = if (source.fromEverythingMoe) {
                                            "EverythingMoe • In-App Extractor"
                                        } else {
                                            "${source.language} • Native Built-in"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.mistMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Switch(
                                    checked = source.isEnabled,
                                    onCheckedChange = { viewModel.toggleSource(source.id, it) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.ink,
                                        checkedTrackColor = colors.accent,
                                    ),
                                )
                            }

                            Text(
                                text = source.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mistMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                source.supportedKinds.forEach { kind ->
                                    KindBadge(kind = kind)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (health != null) {
                                    Text(
                                        text = if (health.isReachable) {
                                            "Online • ${health.latencyMs} ms"
                                        } else {
                                            "Offline / Protected"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (health.isReachable) colors.accent else colors.amber,
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = colors.accentGlow,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoStories,
                                                contentDescription = null,
                                                tint = colors.accent,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = "In-App Reader",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.accent,
                                            )
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = { viewModel.testSource(source) },
                                    border = BorderStroke(1.dp, colors.inkBorder),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    if (isChecking) {
                                        CircularProgressIndicator(
                                            color = colors.accent,
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Speed,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Ping", style = MaterialTheme.typography.labelMedium, color = colors.mist)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
