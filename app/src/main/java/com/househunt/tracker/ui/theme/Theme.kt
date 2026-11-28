package com.househunt.tracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Pine = Color(0xFF1B4D45)
private val PineDark = Color(0xFF8FCBB8)
private val Sand = Color(0xFF8C5E34)
private val Paper = Color(0xFFF7F4EF)
private val Ink = Color(0xFF1C1B19)
private val Card = Color(0xFFFFFCF8)

private val LightColors = lightColorScheme(
    primary = Pine,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E8E2),
    onPrimaryContainer = Color(0xFF06241E),
    secondary = Sand,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E2CF),
    onSecondaryContainer = Color(0xFF3D250E),
    background = Paper,
    onBackground = Ink,
    surface = Card,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE7EFEA),
    onSurfaceVariant = Color(0xFF3E4A46),
    outline = Color(0xFF6F7C77),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = PineDark,
    onPrimary = Color(0xFF08332B),
    primaryContainer = Color(0xFF1B4D45),
    onPrimaryContainer = Color(0xFFD5E8E2),
    secondary = Color(0xFFE6C3A1),
    onSecondary = Color(0xFF43280D),
    background = Color(0xFF141413),
    onBackground = Color(0xFFF3EFE8),
    surface = Color(0xFF1E1E1C),
    onSurface = Color(0xFFF3EFE8),
    surfaceVariant = Color(0xFF2A3330),
    onSurfaceVariant = Color(0xFFC5D0CB),
    outline = Color(0xFF8A9994),
)

@Composable
fun HouseHuntTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
