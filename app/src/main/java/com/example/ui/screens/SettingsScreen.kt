package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.ApiProvider
import com.example.domain.model.ProviderAuthState
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderHealthInfo
import com.example.domain.model.ReaderMode
import com.example.ui.components.ConnectTrackerDialog
import com.example.ui.components.ProviderLogoMark
import com.example.ui.components.ProviderSwitcherToolbarButton
import com.example.ui.components.brandAccent
import com.example.ui.components.statusColor
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.LocalFlowbornColors
import com.example.ui.theme.Mint
import com.example.ui.theme.ThemeMode
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenProviderSwitcher: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val activeProvider by viewModel.activeProvider.collectAsStateWithLifecycle()
    val preferredProvider by viewModel.preferredProvider.collectAsStateWithLifecycle()
    val autoFallback by viewModel.autoFallbackEnabled.collectAsStateWithLifecycle()
    val healthMap by viewModel.healthMap.collectAsStateWithLifecycle()
    val authStateMap by viewModel.authStateMap.collectAsStateWithLifecycle()
    val syncStatus by viewModel.trackerSyncStatus.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val testingProvider by viewModel.testingProvider.collectAsStateWithLifecycle()
    val isSigningIn by viewModel.isSigningIn.collectAsStateWithLifecycle()
    val isConnectingTracker by viewModel.isConnectingTracker.collectAsStateWithLifecycle()

    val colors = LocalFlowbornColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var connectDialogProvider by remember { mutableStateOf<ApiProvider?>(null) }

    LaunchedEffect(banner) {
        banner?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissBanner()
        }
    }

    Scaffold(
        containerColor = colors.ink,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 114.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.mist,
                        )
                        Text(
                            text = stringResource(R.string.settings_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mistMuted,
                        )
                    }
                    ProviderSwitcherToolbarButton(
                        activeProvider = activeProvider,
                        health = healthMap[activeProvider],
                        onClick = onOpenProviderSwitcher,
                    )
                }
            }

            // 1. Tracker Accounts & Bi-Directional Auto-Sync (AniList, MAL, Kitsu)
            item {
                SettingsSection(
                    eyebrow = "AniList · MyAnimeList · Kitsu",
                    title = "Tracker Accounts & Two-Way Sync",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-Sync Progress (Here ↔ There)",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.mist,
                            )
                            Text(
                                text = "Automatically push chapters & reading status to connected trackers and pull updates on launch.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mistMuted,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.autoTrackerSync,
                            onCheckedChange = viewModel::setAutoTrackerSync,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.ink,
                                checkedTrackColor = colors.accent,
                            ),
                            modifier = Modifier.testTag("auto_tracker_sync_switch"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = viewModel::syncTrackersNow,
                            enabled = !syncStatus.isSyncing,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.ink,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_sync_now_button"),
                        ) {
                            if (syncStatus.isSyncing) {
                                CircularProgressIndicator(
                                    color = colors.ink,
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = if (syncStatus.isSyncing) "Syncing Trackers…" else "Sync All Trackers Now",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    val lastSyncedLabel = remember(syncStatus.lastSyncMs, syncStatus.lastSummary) {
                        syncStatus.lastSummary ?: if (syncStatus.lastSyncMs > 0L) {
                            "Last synced at " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(syncStatus.lastSyncMs))
                        } else {
                            "Connect one or more accounts below to enable two-way library & chapter sync."
                        }
                    }
                    Text(
                        text = lastSyncedLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (syncStatus.isError) colors.coral else colors.mistMuted,
                    )

                    HorizontalDivider(color = colors.mist.copy(alpha = 0.08f))

                    ApiProvider.entries.forEachIndexed { idx, provider ->
                        val auth = authStateMap[provider]
                        val isConnected = auth?.isAuthenticated == true
                        val brand = provider.brandAccent()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .testTag("tracker_account_row_${provider.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ProviderLogoMark(provider = provider, size = 38.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = provider.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.mist,
                                    )
                                    if (isConnected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Connected",
                                            tint = Mint,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = if (isConnected) {
                                        "Connected as ${auth?.username ?: "Account"}"
                                    } else {
                                        "Not connected — tap Connect to sync"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isConnected) Mint else colors.mistMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isConnected) {
                                OutlinedButton(
                                    onClick = { viewModel.disconnectProviderAuth(provider) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(0.75.dp, colors.coral.copy(alpha = 0.45f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("disconnect_tracker_${provider.id}"),
                                ) {
                                    Text("Disconnect", color = colors.coral, style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                Button(
                                    onClick = { connectDialogProvider = provider },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = brand.copy(alpha = 0.16f),
                                        contentColor = brand,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("connect_tracker_${provider.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = stringResource(R.string.connect_account),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        if (idx < ApiProvider.entries.lastIndex) {
                            HorizontalDivider(color = colors.mist.copy(alpha = 0.06f))
                        }
                    }
                }
            }

            // 2. Cloud Backup & Google Account
            item {
                SettingsSection(
                    eyebrow = "Firebase Cloud Backup",
                    title = "Google Account Sync",
                ) {
                    if (currentUser != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = "Cloud sync active",
                                tint = Mint,
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser?.displayName?.ifBlank { null } ?: "Signed-in Reader",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.mist,
                                )
                                Text(
                                    text = currentUser?.email ?: "Syncing provider prefs & reading progress",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mistMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = viewModel::signOutGoogle,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.14f)),
                                modifier = Modifier.testTag("google_signout_button"),
                            ) {
                                Text("Sign Out", color = colors.mist)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(30.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Back up Library & Preferences",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.mist,
                                )
                                Text(
                                    text = "Sign in to sync bookmarks, history, and settings across devices.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mistMuted,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { viewModel.signInWithGoogle(context) },
                                enabled = !isSigningIn,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.ink,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("google_signin_button"),
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(
                                        color = colors.ink,
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text("Google", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    val activity = context as? android.app.Activity
                                    if (activity != null) viewModel.signInWithGitHub(activity)
                                },
                                enabled = !isSigningIn,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.2f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("github_signin_button"),
                            ) {
                                Text("GitHub", color = colors.mist, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 3. Catalog Provider Routing & Health
            item {
                SettingsSection(
                    eyebrow = "Catalog Routing",
                    title = "Metadata Providers & Failover",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            ProviderLogoMark(provider = activeProvider, size = 34.dp)
                            Column {
                                Text(
                                    text = "Active: ${activeProvider.displayName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.mist,
                                )
                                Text(
                                    text = "Manga, Manhwa, Manhua & Novels",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mistMuted,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = viewModel::restoreDefaultProvider,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.14f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("restore_default_provider_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Default", color = colors.accent, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Text(
                        text = "Startup Provider",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.mist,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ApiProvider.entries.forEach { provider ->
                            val selected = preferredProvider == provider
                            SettingsPillChip(
                                label = provider.displayName,
                                selected = selected,
                                accent = colors.accent,
                                onClick = { viewModel.setPreferredProvider(provider) },
                                modifier = Modifier.testTag("default_provider_chip_${provider.id}"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Automatic Outage Fallback",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.mist,
                            )
                            Text(
                                text = "Fail over (AniList → MAL → Kitsu) automatically if the primary catalog goes down.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mistMuted,
                            )
                        }
                        Switch(
                            checked = autoFallback,
                            onCheckedChange = viewModel::setAutoFallbackEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.ink,
                                checkedTrackColor = colors.accent,
                            ),
                            modifier = Modifier.testTag("auto_fallback_switch"),
                        )
                    }

                    ApiProvider.entries.forEach { provider ->
                        ProviderStatusDetailCard(
                            provider = provider,
                            isActive = provider == activeProvider,
                            health = healthMap[provider],
                            authState = authStateMap[provider],
                            isTesting = testingProvider == provider,
                            onActivate = { viewModel.switchActiveProvider(provider) },
                            onTestConnection = { viewModel.testProviderConnection(provider) },
                            onRetry = { viewModel.retryProviderConnection(provider) },
                        )
                    }
                }
            }

            // 4. Appearance
            item {
                SettingsSection(
                    eyebrow = "Visual Style",
                    title = "Appearance",
                ) {
                    Text(
                        text = "Theme Surface",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.mist,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            SettingsPillChip(
                                label = mode.label,
                                selected = settings.themeMode == mode,
                                accent = colors.accent,
                                onClick = { viewModel.setThemeMode(mode) },
                            )
                        }
                    }

                    Text(
                        text = "Accent Color",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.mist,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = settings.accentPreset == preset
                            Surface(
                                shape = CircleShape,
                                color = preset.darkAccent,
                                border = BorderStroke(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) colors.mist else colors.mist.copy(alpha = 0.2f),
                                ),
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { viewModel.setAccentPreset(preset) },
                            ) {}
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Material You Dynamic Color",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.mist,
                            )
                            Text(
                                text = "Blend system wallpaper palette on Android 12+",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mistMuted,
                            )
                        }
                        Switch(
                            checked = settings.useDynamicColor,
                            onCheckedChange = viewModel::setDynamicColor,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.ink,
                                checkedTrackColor = colors.accent,
                            ),
                        )
                    }
                }
            }

            // 5. Reader Preferences
            item {
                SettingsSection(
                    eyebrow = "Reading Engine",
                    title = "Manga & Manhwa Reader",
                ) {
                    Text(
                        text = "Default Reading Layout",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.mist,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReaderMode.entries.forEach { mode ->
                            SettingsPillChip(
                                label = mode.label,
                                selected = settings.readerMode == mode,
                                accent = colors.accent,
                                onClick = { viewModel.setReaderMode(mode) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Fast Data-Saver Pages",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.mist,
                            )
                            Text(
                                text = "Loads optimized chapter images much faster with lower data usage",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mistMuted,
                            )
                        }
                        Switch(
                            checked = settings.dataSaver,
                            onCheckedChange = viewModel::setDataSaver,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.ink,
                                checkedTrackColor = colors.accent,
                            ),
                        )
                    }
                }
            }

            // 6. Storage & Cache
            item {
                SettingsSection(
                    eyebrow = "Maintenance",
                    title = "Storage & Cache",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::clearCaches,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.14f)),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Clear Cache", color = colors.mist)
                        }
                        OutlinedButton(
                            onClick = viewModel::clearHistory,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.75.dp, colors.coral.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Clear History", color = colors.coral)
                        }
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
            isBusy = isConnectingTracker,
            onSaveClientId = { cid -> viewModel.saveCustomClientId(provider, cid) },
            onConnectKitsuCredentials = { user, pass ->
                viewModel.signInKitsu(user, pass) { connectDialogProvider = null }
            },
            onConnectTokenOrUrl = { raw ->
                viewModel.connectWithInput(provider, raw) { connectDialogProvider = null }
            },
            onDismiss = { connectDialogProvider = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderStatusDetailCard(
    provider: ApiProvider,
    isActive: Boolean,
    health: ProviderHealthInfo?,
    authState: ProviderAuthState?,
    isTesting: Boolean,
    onActivate: () -> Unit,
    onTestConnection: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    val status = health?.status ?: ProviderConnectionStatus.ONLINE
    val statusColor = status.statusColor()
    val lastConnectedText = remember(health?.lastConnectedMs) {
        health?.lastConnectedMs?.let { ts ->
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
        } ?: "Not tested yet"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.inkCard.copy(alpha = 0.72f),
        border = BorderStroke(
            width = if (isActive) 1.dp else 0.75.dp,
            color = if (isActive) colors.accent.copy(alpha = 0.55f) else colors.mist.copy(alpha = 0.08f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_provider_card_${provider.id}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProviderLogoMark(provider = provider, size = 32.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = provider.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.mist,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = statusColor.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = buildString {
                                    append(status.label)
                                    health?.latencyMs?.let { append(" ${it}ms") }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "Last OK: $lastConnectedText · ${authState?.authMethodLabel ?: "Public"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mistMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!isActive) {
                    OutlinedButton(
                        onClick = onActivate,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.75.dp, colors.accent.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Use Now", color = colors.accent, style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedButton(
                    onClick = if (status == ProviderConnectionStatus.OFFLINE) onRetry else onTestConnection,
                    enabled = !isTesting,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.12f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("test_provider_${provider.id}"),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            color = colors.accent,
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = colors.mist,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (status == ProviderConnectionStatus.OFFLINE) "Retry" else "Test Ping",
                        color = colors.mist,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsPillChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    Surface(
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.18f) else colors.inkCard,
        border = BorderStroke(
            0.75.dp,
            if (selected) accent else colors.mist.copy(alpha = 0.10f),
        ),
        modifier = modifier
            .height(36.dp)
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
                color = if (selected) accent else colors.mistMuted,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SettingsSection(
    eyebrow: String,
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.inkRaised,
        border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                    color = colors.accent,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.mist,
                )
            }
            content()
        }
    }
}
