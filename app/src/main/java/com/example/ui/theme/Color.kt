package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Warm Culinary Editorial Palette (Emerald Olive + Saffron Gold + Warm Parchment)
val EmeraldPrimary = Color(0xFF1B5E3A)
val EmeraldOnPrimary = Color(0xFFFFFFFF)
val EmeraldContainer = Color(0xFFD5F0DF)
val EmeraldOnContainer = Color(0xFF0A3820)

val SaffronSecondary = Color(0xFFC87A28)
val SaffronOnSecondary = Color(0xFFFFFFFF)
val SaffronContainer = Color(0xFFFBE7CE)
val SaffronOnContainer = Color(0xFF4F2B04)

val TealTertiary = Color(0xFF286972)
val TealContainer = Color(0xFFCDEEF2)
val TealOnContainer = Color(0xFF0A363C)

val ParchmentBg = Color(0xFFFBF8F3)
val CreamSurface = Color(0xFFFFFFFF)
val LinenSurfaceVariant = Color(0xFFF2ECE1)
val EspressoInk = Color(0xFF1F1C18)
val MutedInk = Color(0xFF635C52)
val WarmOutline = Color(0xFFE0D7C7)

// Dark Theme Equivalents
val DarkEmeraldPrimary = Color(0xFF72D69E)
val DarkEmeraldOnPrimary = Color(0xFF00391D)
val DarkEmeraldContainer = Color(0xFF124F2F)
val DarkEmeraldOnContainer = Color(0xFFD5F0DF)

val DarkSaffronSecondary = Color(0xFFF2AE63)
val DarkSaffronContainer = Color(0xFF5A3408)
val DarkSaffronOnContainer = Color(0xFFFBE7CE)

val DarkEspressoBg = Color(0xFF141210)
val DarkStoneSurface = Color(0xFF1F1C18)
val DarkSurfaceVariant = Color(0xFF2C2721)
val DarkWarmInk = Color(0xFFF4EFE6)
val DarkMutedInk = Color(0xFFB5ACA0)
val DarkOutline = Color(0xFF423B32)

// Semantic culinary status colours. Each has a light and a dark version; the getters below
// pick the one that matches the current theme, so pale badges never glare on dark screens.
val HalalGreenLight = Color(0xFF1A7A49)
val HalalGreenBgLight = Color(0xFFE1F5EA)
val AmberLight = Color(0xFFB85D19)
val AmberBgLight = Color(0xFFFFF0DE)
val RedLight = Color(0xFFBA2D25)
val RedBgLight = Color(0xFFFCE6E4)

val HalalGreenDark = Color(0xFF86DBA9)
val HalalGreenBgDark = Color(0xFF16301F)
val AmberDark = Color(0xFFF3B872)
val AmberBgDark = Color(0xFF382813)
val RedDark = Color(0xFFFFA097)
val RedBgDark = Color(0xFF3A1D1A)

private val isDarkTheme: Boolean
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background.luminance() < 0.5f

val HalalBadgeGreen: Color @Composable @ReadOnlyComposable get() = if (isDarkTheme) HalalGreenDark else HalalGreenLight
val HalalBadgeBg: Color @Composable @ReadOnlyComposable get() = if (isDarkTheme) HalalGreenBgDark else HalalGreenBgLight
val WarningAmber: Color @Composable @ReadOnlyComposable get() = if (isDarkTheme) AmberDark else AmberLight
val WarningAmberBg: Color @Composable @ReadOnlyComposable get() = if (isDarkTheme) AmberBgDark else AmberBgLight
val DangerRed: Color @Composable @ReadOnlyComposable get() = if (isDarkTheme) RedDark else RedLight
val DangerRedBg: Color @Composable @ReadOnlyComposable get() = if (isDarkTheme) RedBgDark else RedBgLight
