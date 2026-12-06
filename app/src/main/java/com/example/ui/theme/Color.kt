package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Flowborn Obsidian Editorial Palette
val Ink = Color(0xFF07090D)
val InkRaised = Color(0xFF0E1219)
val InkCard = Color(0xFF141A24)
val InkCardHover = Color(0xFF1B2331)
val InkBorder = Color(0xFF202A3A)

val Mist = Color(0xFFF4F6FA)
val MistMuted = Color(0xFF97A4B8)
val MistDim = Color(0xFF606E82)

val Mint = Color(0xFF5EEAD4)
val MintDark = Color(0xFF14B8A6)
val MintGlow = Color(0x245EEAD4)

val Coral = Color(0xFFFB7185)
val Amber = Color(0xFFFBBF24)
val Sky = Color(0xFF60A5FA)

// AMOLED Pure Black surface variants
val AmoledBlack = Color(0xFF000000)
val AmoledRaised = Color(0xFF090C11)
val AmoledCard = Color(0xFF10141C)

// Light editorial variants
val CloudBg = Color(0xFFF6F8FB)
val CloudSurface = Color(0xFFFFFFFF)
val CloudCard = Color(0xFFECF1F7)
val CloudBorder = Color(0xFFD5DFEA)
val CloudText = Color(0xFF0B111A)
val CloudTextMuted = Color(0xFF536274)
val MintOnLight = Color(0xFF0D9488)

enum class AccentPreset(val key: String, val label: String, val darkAccent: Color, val lightAccent: Color) {
    MINT("mint", "Mint", Mint, MintOnLight),
    SKY("sky", "Sky", Sky, Color(0xFF1D4ED8)),
    AMBER("amber", "Amber", Amber, Color(0xFFB45309)),
    CORAL("coral", "Coral", Coral, Color(0xFFBE123C)),
}

enum class ThemeMode(val key: String, val label: String) {
    FLOWBORN_DARK("dark", "Obsidian"),
    AMOLED("amoled", "AMOLED"),
    LIGHT("light", "Daylight"),
}
