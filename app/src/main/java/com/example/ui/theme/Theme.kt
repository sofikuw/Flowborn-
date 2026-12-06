package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Immutable
data class FlowbornColors(
    val ink: Color = Ink,
    val inkRaised: Color = InkRaised,
    val inkCard: Color = InkCard,
    val inkCardHover: Color = InkCardHover,
    val inkBorder: Color = InkBorder,
    val mist: Color = Mist,
    val mistMuted: Color = MistMuted,
    val mistDim: Color = MistDim,
    val accent: Color = Mint,
    val accentDark: Color = MintDark,
    val accentGlow: Color = MintGlow,
    val coral: Color = Coral,
    val amber: Color = Amber,
    val sky: Color = Sky,
    val isLight: Boolean = false,
)

val LocalFlowbornColors = staticCompositionLocalOf { FlowbornColors() }

val FlowbornShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FlowbornTheme(
    themeMode: ThemeMode = ThemeMode.FLOWBORN_DARK,
    accentPreset: AccentPreset = AccentPreset.MINT,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isLight = themeMode == ThemeMode.LIGHT

    val accentColor = if (isLight) accentPreset.lightAccent else accentPreset.darkAccent
    val accentGlow = accentColor.copy(alpha = 0.20f)
    val accentDark = if (accentPreset == AccentPreset.MINT && !isLight) MintDark else accentColor.copy(alpha = 0.78f)

    val customColors = when (themeMode) {
        ThemeMode.FLOWBORN_DARK -> FlowbornColors(
            ink = Ink,
            inkRaised = InkRaised,
            inkCard = InkCard,
            inkCardHover = InkCardHover,
            inkBorder = InkBorder,
            mist = Mist,
            mistMuted = MistMuted,
            mistDim = MistDim,
            accent = accentColor,
            accentDark = accentDark,
            accentGlow = accentGlow,
            isLight = false,
        )
        ThemeMode.AMOLED -> FlowbornColors(
            ink = AmoledBlack,
            inkRaised = AmoledRaised,
            inkCard = AmoledCard,
            inkCardHover = InkCard,
            inkBorder = Color(0xFF1D2733),
            mist = Mist,
            mistMuted = MistMuted,
            mistDim = MistDim,
            accent = accentColor,
            accentDark = accentDark,
            accentGlow = accentGlow,
            isLight = false,
        )
        ThemeMode.LIGHT -> FlowbornColors(
            ink = CloudBg,
            inkRaised = CloudSurface,
            inkCard = CloudCard,
            inkCardHover = Color(0xFFDDE6EF),
            inkBorder = CloudBorder,
            mist = CloudText,
            mistMuted = CloudTextMuted,
            mistDim = Color(0xFF7B8C9E),
            accent = accentColor,
            accentDark = accentDark,
            accentGlow = accentGlow,
            isLight = true,
        )
    }

    val colorScheme: ColorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (isLight) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
        dyn.copy(
            background = customColors.ink,
            surface = customColors.inkRaised,
            surfaceVariant = customColors.inkCard,
            onBackground = customColors.mist,
            onSurface = customColors.mist,
            onSurfaceVariant = customColors.mistMuted,
            outline = customColors.inkBorder,
            error = Coral,
        )
    } else if (isLight) {
        lightColorScheme(
            primary = customColors.accent,
            onPrimary = Color.White,
            primaryContainer = customColors.accentGlow,
            onPrimaryContainer = customColors.ink,
            secondary = Sky,
            tertiary = Amber,
            background = customColors.ink,
            onBackground = customColors.mist,
            surface = customColors.inkRaised,
            onSurface = customColors.mist,
            surfaceVariant = customColors.inkCard,
            onSurfaceVariant = customColors.mistMuted,
            outline = customColors.inkBorder,
            error = Color(0xFFC24333),
            onError = Color.White,
        )
    } else {
        darkColorScheme(
            primary = customColors.accent,
            onPrimary = Ink,
            primaryContainer = customColors.accentGlow,
            onPrimaryContainer = customColors.accent,
            secondary = Sky,
            onSecondary = Ink,
            tertiary = Amber,
            onTertiary = Ink,
            background = customColors.ink,
            onBackground = customColors.mist,
            surface = customColors.inkRaised,
            onSurface = customColors.mist,
            surfaceVariant = customColors.inkCard,
            onSurfaceVariant = customColors.mistMuted,
            outline = customColors.inkBorder,
            error = Coral,
            onError = Ink,
        )
    }

    CompositionLocalProvider(LocalFlowbornColors provides customColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FlowbornTypography,
            shapes = FlowbornShapes,
            content = content,
        )
    }
}
