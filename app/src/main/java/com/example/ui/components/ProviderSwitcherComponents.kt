package com.example.ui.components

import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.provider.ProviderUiToast
import com.example.domain.model.ApiProvider
import com.example.domain.model.CrossProviderMatchCandidate
import com.example.domain.model.CrossProviderResolution
import com.example.domain.model.ProviderConnectionStatus
import com.example.domain.model.ProviderHealthInfo
import com.example.domain.model.ProviderSwitchPhase
import com.example.ui.theme.Amber
import com.example.ui.theme.Coral
import com.example.ui.theme.LocalFlowbornColors
import com.example.ui.theme.Mint
import kotlinx.coroutines.delay

@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        !ValueAnimator.areAnimatorsEnabled() || scale == 0f
    }
}

fun ApiProvider.brandAccent(): Color = when (this) {
    ApiProvider.ANILIST -> Color(0xFF02A9FF)
    ApiProvider.MAL -> Color(0xFF4C7EFF)
    ApiProvider.KITSU -> Color(0xFFF75239)
}

fun ApiProvider.brandSecondary(): Color = when (this) {
    ApiProvider.ANILIST -> Color(0xFF0B1622)
    ApiProvider.MAL -> Color(0xFF1A2D63)
    ApiProvider.KITSU -> Color(0xFF3E2235)
}

fun ProviderConnectionStatus.statusColor(): Color = when (this) {
    ProviderConnectionStatus.ONLINE -> Mint
    ProviderConnectionStatus.SLOW -> Amber
    ProviderConnectionStatus.OFFLINE -> Coral
}

@Composable
fun ProviderLogoMark(
    provider: ApiProvider,
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
) {
    val primary = provider.brandAccent()
    val secondary = provider.brandSecondary()
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.30f))
            .background(
                Brush.linearGradient(
                    colors = listOf(primary.copy(alpha = 0.28f), secondary.copy(alpha = 0.94f))
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                color = primary.copy(alpha = 0.62f),
                style = Stroke(width = (size.toPx() * 0.05f).coerceAtLeast(1.2f)),
            )
        }
        when (provider) {
            ApiProvider.ANILIST -> Text(
                text = "AL",
                color = primary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.38f).sp,
                letterSpacing = (-0.5).sp,
            )
            ApiProvider.MAL -> Text(
                text = "MAL",
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.28f).sp,
                letterSpacing = (-0.4).sp,
            )
            ApiProvider.KITSU -> Text(
                text = "K",
                color = primary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.42f).sp,
            )
        }
    }
}

@Composable
fun ProviderSwitcherToolbarButton(
    activeProvider: ApiProvider,
    health: ProviderHealthInfo?,
    badgeCount: Int? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotionEnabled()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
        label = "providerBtnPress",
    )

    val statusColor = (health?.status ?: ProviderConnectionStatus.ONLINE).statusColor()
    val brandAccent by animateColorAsState(
        targetValue = activeProvider.brandAccent(),
        animationSpec = tween(380),
        label = "providerOrbAccent",
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "Switch metadata provider, currently ${activeProvider.displayName}",
                onClick = onClick,
            )
            .testTag("provider_switcher_button"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = colors.inkRaised.copy(alpha = 0.85f),
            border = BorderStroke(1.2.dp, brandAccent.copy(alpha = 0.60f)),
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = activeProvider,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(80)) togetherWith fadeOut(tween(80))
                        } else {
                            (fadeIn(tween(240)) + scaleIn(initialScale = 0.65f)) togetherWith
                                (fadeOut(tween(150)) + scaleOut(targetScale = 1.25f))
                        }
                    },
                    label = "providerLogoMorph",
                ) { prov ->
                    ProviderLogoMark(provider = prov, size = 30.dp)
                }
            }
        }

        if (badgeCount != null && badgeCount > 0) {
            Surface(
                shape = CircleShape,
                color = Coral,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(1.dp),
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .align(Alignment.BottomEnd)
                    .padding(1.dp)
                    .clip(CircleShape)
                    .background(colors.ink)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderSwitcherPanel(
    visible: Boolean,
    activeProvider: ApiProvider,
    healthMap: Map<ApiProvider, ProviderHealthInfo>,
    onSelectProvider: (ApiProvider) -> Unit,
    onRefreshHealth: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val colors = LocalFlowbornColors.current

    BoxWithConstraints {
        val useFloatingDialog = maxWidth >= 720.dp
        if (useFloatingDialog) {
            Dialog(onDismissRequest = onDismiss) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.inkRaised,
                    border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.1f)),
                    tonalElevation = 12.dp,
                    modifier = Modifier
                        .widthIn(min = 360.dp, max = 500.dp)
                        .testTag("provider_switcher_panel"),
                ) {
                    ProviderPanelBody(
                        activeProvider = activeProvider,
                        healthMap = healthMap,
                        onSelectProvider = onSelectProvider,
                        onRefreshHealth = onRefreshHealth,
                        onDismiss = onDismiss,
                    )
                }
            }
        } else {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                sheetState = sheetState,
                containerColor = colors.inkRaised,
                contentColor = colors.mist,
                modifier = Modifier.testTag("provider_switcher_panel"),
            ) {
                ProviderPanelBody(
                    activeProvider = activeProvider,
                    healthMap = healthMap,
                    onSelectProvider = onSelectProvider,
                    onRefreshHealth = onRefreshHealth,
                    onDismiss = onDismiss,
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        }
    }
}

@Composable
private fun ProviderPanelBody(
    activeProvider: ApiProvider,
    healthMap: Map<ApiProvider, ProviderHealthInfo>,
    onSelectProvider: (ApiProvider) -> Unit,
    onRefreshHealth: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Catalog Source",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.mist,
                )
                Text(
                    text = "Switch AniList, MAL, or Kitsu live without losing progress",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mistMuted,
                )
            }
            IconButton(onClick = onRefreshHealth) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Test provider health",
                    tint = colors.accent,
                )
            }
        }

        ApiProvider.entries.forEach { provider ->
            val isSelected = provider == activeProvider
            val health = healthMap[provider]
            ProviderSelectionCard(
                provider = provider,
                health = health,
                isSelected = isSelected,
                onClick = {
                    onDismiss()
                    onSelectProvider(provider)
                },
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun ProviderSelectionCard(
    provider: ApiProvider,
    health: ProviderHealthInfo?,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotionEnabled()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "cardPress",
    )

    val brandColor = provider.brandAccent()
    val status = health?.status ?: ProviderConnectionStatus.ONLINE
    val statusColor = status.statusColor()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) brandColor.copy(alpha = 0.12f) else colors.inkCard.copy(alpha = 0.65f),
        border = BorderStroke(
            width = if (isSelected) 1.25.dp else 0.75.dp,
            color = if (isSelected) brandColor else colors.mist.copy(alpha = 0.08f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .testTag("provider_option_${provider.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProviderLogoMark(provider = provider, size = 40.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = provider.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.mist,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = statusColor.copy(alpha = 0.14f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                            )
                            Text(
                                text = buildString {
                                    append(status.label)
                                    health?.latencyMs?.let { append(" ${it}ms") }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                            )
                        }
                    }
                }
                Text(
                    text = provider.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mistMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Active provider",
                    tint = brandColor,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "Switch to ${provider.displayName}",
                    tint = colors.mistDim,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * Unified Account Connection Dialog supporting AniList, MyAnimeList, and Kitsu.
 */
@Composable
fun ConnectTrackerDialog(
    provider: ApiProvider,
    initialClientId: String,
    builtInOAuthUrl: (String?) -> String?,
    isBusy: Boolean,
    onSaveClientId: (String) -> Unit,
    onConnectKitsuCredentials: (String, String) -> Unit,
    onConnectTokenOrUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalFlowbornColors.current
    val context = LocalContext.current
    val accent = provider.brandAccent()

    var kitsuUser by remember { mutableStateOf("") }
    var kitsuPass by remember { mutableStateOf("") }
    var tokenInput by remember { mutableStateOf("") }
    var customClientId by remember(provider, initialClientId) { mutableStateOf(initialClientId) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.inkRaised,
            border = BorderStroke(0.75.dp, accent.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .testTag("connect_tracker_dialog_${provider.id}"),
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ProviderLogoMark(provider = provider, size = 36.dp)
                        Column {
                            Text(
                                text = "Connect ${provider.displayName}",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.mist,
                            )
                            Text(
                                text = "Two-way reading list & chapter progress sync",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mistMuted,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.mistMuted)
                    }
                }

                if (provider == ApiProvider.KITSU) {
                    OutlinedTextField(
                        value = kitsuUser,
                        onValueChange = { kitsuUser = it },
                        label = { Text("Kitsu Email or Username") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            focusedLabelColor = accent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kitsu_username_input"),
                    )
                    OutlinedTextField(
                        value = kitsuPass,
                        onValueChange = { kitsuPass = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            focusedLabelColor = accent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kitsu_password_input"),
                    )
                    Button(
                        onClick = { onConnectKitsuCredentials(kitsuUser, kitsuPass) },
                        enabled = !isBusy && kitsuUser.isNotBlank() && kitsuPass.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("kitsu_submit_button"),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Sign in to Kitsu", fontWeight = FontWeight.Bold)
                    }
                } else {
                    // AniList or MyAnimeList Browser OAuth + Direct Token Connection
                    val devPortalUrl = if (provider == ApiProvider.ANILIST) {
                        "https://anilist.co/settings/developer"
                    } else {
                        "https://myanimelist.net/apiconfig"
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.inkCard,
                        border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Option 1 · Browser OAuth Sign-In",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.mist,
                            )
                            Text(
                                text = "Redirect URI for your ${provider.displayName} API client: flowborn://oauth/callback",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mistMuted,
                            )
                            OutlinedTextField(
                                value = customClientId,
                                onValueChange = {
                                    customClientId = it
                                    onSaveClientId(it)
                                },
                                label = { Text("${provider.displayName} Client ID") },
                                placeholder = { Text("Enter Client ID") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accent,
                                    focusedLabelColor = accent,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tracker_client_id_input"),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(devPortalUrl)))
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colors.inkBorder),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(15.dp), tint = colors.mist)
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Get Client ID", color = colors.mist, style = MaterialTheme.typography.labelMedium)
                                }
                                Button(
                                    onClick = {
                                        onSaveClientId(customClientId)
                                        val authUrl = builtInOAuthUrl(customClientId.ifBlank { null })
                                        if (!authUrl.isNullOrBlank()) {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)))
                                            }
                                        }
                                    },
                                    enabled = customClientId.isNotBlank() || !builtInOAuthUrl(null).isNullOrBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("tracker_open_oauth_button"),
                                ) {
                                    Icon(Icons.Rounded.Link, null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Open Login", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colors.mist.copy(alpha = 0.08f))

                    Text(
                        text = "Option 2 · Paste Token or Callback URL",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.mist,
                    )
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("Access Token or flowborn://oauth/callback...") },
                        leadingIcon = { Icon(Icons.Rounded.Key, null, tint = accent) },
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            focusedLabelColor = accent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tracker_token_input"),
                    )

                    Button(
                        onClick = { onConnectTokenOrUrl(tokenInput) },
                        enabled = !isBusy && tokenInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("tracker_verify_token_button"),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Verify & Connect ${provider.displayName}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ProviderSwitchOverlay(
    phase: ProviderSwitchPhase,
    modifier: Modifier = Modifier,
) {
    val connecting = phase as? ProviderSwitchPhase.Connecting
    val reducedMotion = rememberReducedMotionEnabled()

    AnimatedVisibility(
        visible = connecting != null,
        enter = if (reducedMotion) fadeIn(tween(80)) else fadeIn(tween(220)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = tween(240, easing = FastOutSlowInEasing),
        ),
        exit = if (reducedMotion) fadeOut(tween(80)) else fadeOut(tween(200)) + scaleOut(
            targetScale = 0.95f,
            animationSpec = tween(200),
        ),
        modifier = modifier,
    ) {
        if (connecting == null) return@AnimatedVisibility
        val colors = LocalFlowbornColors.current
        val targetColor = connecting.toProvider.brandAccent()

        val oldScale = remember(connecting.toProvider) { Animatable(1f) }
        val newSlideX = remember(connecting.toProvider) { Animatable(if (reducedMotion) 0f else 64f) }
        val newScale = remember(connecting.toProvider) { Animatable(if (reducedMotion) 1f else 0.68f) }
        val shockwaveProgress = remember(connecting.toProvider) { Animatable(0f) }

        LaunchedEffect(connecting.toProvider, reducedMotion) {
            if (!reducedMotion) {
                shockwaveProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                oldScale.animateTo(0.60f, tween(180, easing = FastOutSlowInEasing))
                newSlideX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 360f))
                newScale.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 360f))
            }
        }

        val pulseTransition = rememberInfiniteTransition(label = "connectPulse")
        val haloAlpha by pulseTransition.animateFloat(
            initialValue = 0.16f,
            targetValue = 0.36f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "haloAlpha",
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.ink.copy(alpha = 0.88f))
                .testTag("provider_switch_overlay"),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = colors.inkRaised,
                border = BorderStroke(1.dp, targetColor.copy(alpha = 0.45f)),
                tonalElevation = 16.dp,
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(min = 270.dp, max = 360.dp),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier.size(98.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        targetColor.copy(alpha = if (reducedMotion) 0.22f else haloAlpha),
                                        Color.Transparent,
                                    ),
                                    center = Offset(size.width / 2f, size.height / 2f),
                                    radius = size.minDimension / 2f,
                                ),
                            )
                            if (!reducedMotion && shockwaveProgress.value < 1f) {
                                drawCircle(
                                    color = targetColor.copy(alpha = (1f - shockwaveProgress.value) * 0.7f),
                                    radius = (size.minDimension / 2f) * shockwaveProgress.value,
                                    style = Stroke(width = 3.dp.toPx()),
                                )
                            }
                        }
                        if (!reducedMotion && oldScale.value > 0.72f) {
                            ProviderLogoMark(
                                provider = connecting.fromProvider,
                                size = 44.dp,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = oldScale.value
                                    scaleY = oldScale.value
                                    alpha = ((oldScale.value - 0.60f) / 0.40f).coerceIn(0f, 1f)
                                },
                            )
                        }
                        ProviderLogoMark(
                            provider = connecting.toProvider,
                            size = 56.dp,
                            modifier = Modifier.graphicsLayer {
                                translationX = newSlideX.value
                                scaleX = newScale.value
                                scaleY = newScale.value
                            },
                        )
                    }

                    Text(
                        text = "Connecting to ${connecting.toProvider.displayName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.mist,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Text(
                        text = if (connecting.isAutoFallback) {
                            "Failing over cleanly while preserving your reading progress…"
                        } else {
                            "Syncing catalog metadata & preserving your library…"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mistMuted,
                    )

                    LinearProgressIndicator(
                        color = targetColor,
                        trackColor = colors.inkCard,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
fun ProviderToastBanner(
    toast: ProviderUiToast?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(toast?.id) {
        if (toast != null) {
            delay(3200)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = toast != null,
        enter = slideInVertically { -it } + fadeIn(tween(200)),
        exit = slideOutVertically { -it } + fadeOut(tween(180)),
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (toast == null) return@AnimatedVisibility
        val colors = LocalFlowbornColors.current
        val tint = if (toast.isError) Coral else Mint
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.inkRaised.copy(alpha = 0.96f),
            border = BorderStroke(0.75.dp, tint.copy(alpha = 0.45f)),
            tonalElevation = 10.dp,
            modifier = Modifier
                .widthIn(max = 520.dp)
                .testTag("provider_toast_banner"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (toast.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = toast.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.mist,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss notification",
                        tint = colors.mistMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun CrossProviderMatchDialog(
    confirmation: CrossProviderResolution.NeedsConfirmation?,
    onSelectCandidate: (CrossProviderMatchCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    if (confirmation == null) return
    val colors = LocalFlowbornColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.inkRaised,
        titleContentColor = colors.mist,
        textContentColor = colors.mistMuted,
        title = { Text("Confirm ${confirmation.targetProvider.displayName} Match") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Multiple possible matches found for \"${confirmation.sourceMedia.displayTitle}\". Choose the correct entry:",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mistMuted,
                )
                confirmation.candidates.forEach { candidate ->
                    val pct = (candidate.confidence * 100).toInt()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.inkCard,
                        border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectCandidate(candidate) },
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AsyncImage(
                                model = candidate.media.bestCover,
                                contentDescription = candidate.media.displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 44.dp, height = 62.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.ink),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = candidate.media.displayTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.mist,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${pct}% match • ${candidate.reason}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.mistMuted)
            }
        },
    )
}
