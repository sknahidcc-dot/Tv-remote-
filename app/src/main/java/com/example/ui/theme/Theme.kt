package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.ThemePreference

private val ObsidianDarkColorScheme = darkColorScheme(
    primary = MinisterCrimson,
    onPrimary = Color.White,
    primaryContainer = MinisterCrimsonGlow,
    onPrimaryContainer = Color(0xFFFFB4B2),
    secondary = BluetoothBlue,
    onSecondary = Color.White,
    secondaryContainer = BluetoothBlueContainer,
    onSecondaryContainer = Color(0xFFBFD7FF),
    tertiary = WifiEmerald,
    onTertiary = Color.White,
    tertiaryContainer = WifiEmeraldContainer,
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = ObsidianBg,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextSecondary,
    surfaceContainerLowest = Color(0xFF080A0F),
    surfaceContainerLow = Color(0xFF10151E),
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianKeycap,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF202938),
    error = Color(0xFFF87171),
    onError = Color(0xFF3F0A0A)
)

private val AlabasterLightColorScheme = lightColorScheme(
    primary = MinisterCrimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFEBEE),
    onPrimaryContainer = MinisterCrimsonDark,
    secondary = BluetoothBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0EEFF),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = WifiEmerald,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF065F46),
    background = AlabasterBg,
    onBackground = AlabasterTextPrimary,
    surface = AlabasterSurface,
    onSurface = AlabasterTextPrimary,
    surfaceVariant = AlabasterSurfaceHigh,
    onSurfaceVariant = AlabasterTextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = AlabasterSurface,
    surfaceContainerHigh = AlabasterSurfaceHigh,
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = AlabasterBorder,
    outlineVariant = Color(0xFFE2E8F0)
)

private val MinisterShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MinisterRemoteTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) ObsidianDarkColorScheme else AlabasterLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MinisterTypography,
        shapes = MinisterShapes,
        content = content
    )
}
