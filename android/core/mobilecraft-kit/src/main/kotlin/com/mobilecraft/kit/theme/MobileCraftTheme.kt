package com.mobilecraft.kit.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CraftCrimson = Color(0xFFB70228)
val CraftCrimsonDeep = Color(0xFF8A011E)
val CraftCrimsonSoft = Color(0xFFFFD9DE)
val CraftInkDark = Color(0xFF3E000C)

private val LightColors = lightColorScheme(
    primary = CraftCrimson,
    onPrimary = Color.White,
    primaryContainer = CraftCrimsonSoft,
    onPrimaryContainer = CraftInkDark,
    secondary = Color(0xFF5D3F43),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3DDE0),
    onSecondaryContainer = Color(0xFF281619),
    background = Color(0xFFFAF8F8),
    onBackground = Color(0xFF1E1A1B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1E1A1B),
    surfaceVariant = Color(0xFFF1EAEB),
    onSurfaceVariant = Color(0xFF524345),
    outlineVariant = Color(0xFFE0D5D7),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB2BC),
    onPrimary = Color(0xFF670016),
    primaryContainer = CraftCrimsonDeep,
    onPrimaryContainer = CraftCrimsonSoft,
    secondary = Color(0xFFE5BDC2),
    onSecondary = Color(0xFF43292D),
    secondaryContainer = Color(0xFF5B3F43),
    onSecondaryContainer = Color(0xFFFFD9DE),
    background = Color(0xFF141112),
    onBackground = Color(0xFFECE0E1),
    surface = Color(0xFF1C1819),
    onSurface = Color(0xFFECE0E1),
    surfaceVariant = Color(0xFF2B2325),
    onSurfaceVariant = Color(0xFFD5C2C4),
    outlineVariant = Color(0xFF4D3E41),
)

@Composable
fun MobileCraftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
