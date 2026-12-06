package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.domain.model.MangaMedia
import com.example.domain.model.MediaKind
import com.example.ui.theme.Amber
import com.example.ui.theme.Coral
import com.example.ui.theme.LocalFlowbornColors
import com.example.ui.theme.Mint
import com.example.ui.theme.Sky
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun kindAccentColor(kind: MediaKind): Color {
    val colors = LocalFlowbornColors.current
    return when (kind) {
        MediaKind.MANGA -> colors.accent
        MediaKind.MANHWA -> Sky
        MediaKind.MANHUA -> Amber
        MediaKind.LIGHT_NOVEL -> Coral
        MediaKind.ALL -> Mint
    }
}

fun statusDotColor(status: String?): Color = when (status?.uppercase()) {
    "RELEASING" -> Color(0xFF4ADE80)
    "FINISHED" -> Sky
    "HIATUS" -> Amber
    "CANCELLED" -> Coral
    else -> Color(0xFF94A3B8)
}

@Composable
fun KindBadge(
    kind: MediaKind,
    modifier: Modifier = Modifier,
) {
    val accent = kindAccentColor(kind)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xBD07090D),
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier,
    ) {
        Text(
            text = kind.badge,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            ),
            color = accent,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
        )
    }
}

/**
 * Animated Flowborn brand emblem + flowing gradient Syne wordmark for the top bar.
 */
@Composable
fun AnimatedFlowbornLogo(
    accentColor: Color,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(420),
        label = "logoAccent",
    )
    val reducedMotion = rememberReducedMotionEnabled()
    val infiniteTransition = rememberInfiniteTransition(label = "FlowbornLogoLoop")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavePhase",
    )
    val shimmerX by infiniteTransition.animateFloat(
        initialValue = -160f,
        targetValue = 520f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wordmarkShimmer",
    )

    val phase = if (reducedMotion) 0f else wavePhase
    val titleBrush = Brush.linearGradient(
        colors = listOf(colors.mist, animatedAccent, colors.mist),
        start = Offset(shimmerX, 0f),
        end = Offset(shimmerX + 240f, 0f),
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.inkRaised.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, animatedAccent.copy(alpha = 0.36f)),
            modifier = Modifier.size(36.dp),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
            ) {
                val w = size.width
                val h = size.height

                val spinePath = Path().apply {
                    moveTo(w * 0.22f, h * 0.18f)
                    lineTo(w * 0.80f, h * 0.18f)
                    moveTo(w * 0.22f, h * 0.18f)
                    lineTo(w * 0.22f, h * 0.86f)
                }
                drawPath(
                    path = spinePath,
                    color = colors.mist,
                    style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                val wave1 = Path().apply {
                    val steps = 16
                    for (i in 0..steps) {
                        val t = i / steps.toFloat()
                        val x = w * (0.24f + t * 0.62f)
                        val y = h * 0.50f + sin(phase + t * 4.4f) * (h * 0.08f)
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                val wave2 = Path().apply {
                    val steps = 16
                    for (i in 0..steps) {
                        val t = i / steps.toFloat()
                        val x = w * (0.24f + t * 0.50f)
                        val y = h * 0.76f + sin(phase + 1.5f + t * 4.4f) * (h * 0.06f)
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                drawPath(
                    path = wave1,
                    brush = Brush.horizontalGradient(listOf(animatedAccent, Sky)),
                    style = Stroke(width = w * 0.11f, cap = StrokeCap.Round),
                )
                drawPath(
                    path = wave2,
                    color = animatedAccent.copy(alpha = 0.78f),
                    style = Stroke(width = w * 0.09f, cap = StrokeCap.Round),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "Flowborn",
                style = MaterialTheme.typography.titleLarge.copy(
                    brush = titleBrush,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                ),
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.mistMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    accent: Color = LocalFlowbornColors.current.accent,
    eyebrow: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = accent,
                    maxLines = 1,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.mist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onActionClick != null) {
            IconButton(
                onClick = onActionClick,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = actionLabel ?: "See all $title",
                    tint = colors.mistMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * Editorial portrait poster card:
 * - Clean full-bleed rounded 16.dp cover artwork with subtle hairline glaze
 * - Translucent glass top-right rating chip (no neon overlap)
 * - Subtle status indicator dot & format tag only when needed
 * - Crisp title + readable monospaced chapter/type summary
 */
@Composable
fun MangaPosterCard(
    media: MangaMedia,
    onClick: () -> Unit,
    accentOverride: Color? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    val pillAccent = accentOverride ?: colors.accent
    val dotColor = statusDotColor(media.status)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("manga_card_${media.id}"),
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
                    model = media.bestThumbCover,
                    contentDescription = media.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                            )
                        ),
                )

                if (media.kind == MediaKind.LIGHT_NOVEL || media.kind == MediaKind.MANHWA) {
                    KindBadge(
                        kind = media.kind,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(7.dp),
                    )
                }

                media.formattedRating?.let { rating ->
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = Color(0xBD07090D),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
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

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    media.chapters?.let { ch ->
                        Text(
                            text = "${ch}ch",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.90f),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = media.displayTitle,
            style = MaterialTheme.typography.titleSmall,
            color = colors.mist,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(2.dp))

        val subText = buildList {
            add(media.kind.label)
            media.chapters?.let { add("$it ch") } ?: media.volumes?.let { add("$it vol") }
        }.joinToString(" · ")

        Text(
            text = subText,
            style = MaterialTheme.typography.labelSmall,
            color = pillAccent.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Editorial asymmetrical portal card with atmospheric right-bleeding artwork & crisp typography.
 */
@Composable
fun CategoryBannerCard(
    title: String,
    eyebrow: String,
    imageUrl: String?,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.inkRaised,
        border = BorderStroke(0.75.dp, accentColor.copy(alpha = 0.24f)),
        modifier = modifier
            .height(82.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .fillMaxHeight()
                        .align(Alignment.CenterEnd),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                colors.inkRaised,
                                colors.inkRaised.copy(alpha = 0.92f),
                                colors.inkRaised.copy(alpha = 0.42f),
                            )
                        )
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.1.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = accentColor,
                    maxLines = 1,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.mist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Refined circular spotlight avatar with dual-tone hairline arc ring.
 */
@Composable
fun CircularSpotlightRingItem(
    title: String,
    imageUrl: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    Column(
        modifier = modifier
            .width(76.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier.size(64.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 2.dp.toPx()
                val brush = Brush.sweepGradient(listOf(accentColor, Sky, accentColor))
                repeat(3) { idx ->
                    drawArc(
                        brush = brush,
                        startAngle = idx * 120f + 12f,
                        sweepAngle = 92f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }
            }
            AsyncImage(
                model = imageUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(colors.inkCard),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = colors.mistMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun ShimmerBox(modifier: Modifier = Modifier) {
    val colors = LocalFlowbornColors.current
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_x",
    )
    val startX = -300f + progress * 900f
    val brush = Brush.linearGradient(
        colors = listOf(colors.inkCard, colors.inkCardHover, colors.inkCard),
        start = Offset(startX, 0f),
        end = Offset(startX + 300f, 300f),
    )
    Box(modifier = modifier.background(brush))
}

@Composable
fun HomeLoadingSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(228.dp)
                .clip(RoundedCornerShape(24.dp)),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            repeat(2) {
                ShimmerBox(
                    modifier = Modifier
                        .weight(1f)
                        .height(82.dp)
                        .clip(RoundedCornerShape(18.dp)),
                )
            }
        }
        repeat(2) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ShimmerBox(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(150.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(4) {
                        ShimmerBox(
                            modifier = Modifier
                                .width(124.dp)
                                .height(182.dp)
                                .clip(RoundedCornerShape(16.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyOrRetryCard(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFlowbornColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.inkRaised,
        border = BorderStroke(0.75.dp, colors.mist.copy(alpha = 0.08f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoStories,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.mist,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mistMuted,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.ink,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(actionLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
