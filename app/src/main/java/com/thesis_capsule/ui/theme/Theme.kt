package com.thesis_capsule.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = WaxLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF3D3D7),
    onPrimaryContainer = Color(0xFF4A0A14),
    secondary = InkLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3D3D7),
    onSecondaryContainer = Color(0xFF4A0A14),
    tertiary = Color(0xFF4A3470),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0D9EC),
    onTertiaryContainer = Color(0xFF4A3470),
    // Brown, so that an error does not look like wax.
    error = Color(0xFF864200),
    onError = Color.White,
    background = ScreenLight,
    onBackground = InkLight,
    surface = ScreenLight,
    onSurface = InkLight,
    surfaceVariant = Color(0xFFCFD7E0),
    onSurfaceVariant = MutedLight,
    surfaceTint = LetterLight,
    surfaceContainerLowest = LetterLight,
    surfaceContainerLow = LetterLight,
    surfaceContainer = LetterLight,
    surfaceContainerHigh = LetterLight,
    surfaceContainerHighest = Color(0xFFE3E8EE),
    outline = Color(0xFF657184),
    outlineVariant = LineLight,
)

private val DarkColors = darkColorScheme(
    primary = WaxTextDark,
    onPrimary = Color(0xFF3B0611),
    primaryContainer = Color(0xFF6A1F2C),
    onPrimaryContainer = Color(0xFFFFDADF),
    secondary = InkDark,
    onSecondary = ScreenDark,
    secondaryContainer = Color(0xFF6A1F2C),
    onSecondaryContainer = Color(0xFFFFDADF),
    tertiary = Color(0xFFD5C4F7),
    onTertiary = Color(0xFF2A1B47),
    tertiaryContainer = Color(0xFF3D3158),
    onTertiaryContainer = Color(0xFFD5C4F7),
    error = Color(0xFFFFB870),
    onError = Color(0xFF3F2000),
    background = ScreenDark,
    onBackground = InkDark,
    surface = ScreenDark,
    onSurface = InkDark,
    surfaceVariant = Color(0xFF323D50),
    onSurfaceVariant = MutedDark,
    surfaceTint = LetterDark,
    surfaceContainerLowest = LetterDark,
    surfaceContainerLow = LetterDark,
    surfaceContainer = LetterDark,
    surfaceContainerHigh = LetterDark,
    surfaceContainerHighest = Color(0xFF323D50),
    outline = Color(0xFF8D99AB),
    outlineVariant = LineDark,
)

/** Colours that Material has no name for. */
@Immutable
data class CapsuleColors(
    /** Main buttons and seals. White can be read on it in both modes. */
    val wax: Color,
    val right: Color,
    val rightContainer: Color,
    val wrong: Color,
    val wrongContainer: Color,
)

private val LightCapsuleColors = CapsuleColors(
    wax = WaxLight,
    right = Color(0xFF145442),
    rightContainer = Color(0xFFCBE3DA),
    wrong = Color(0xFF4A3470),
    wrongContainer = Color(0xFFE0D9EC),
)

private val DarkCapsuleColors = CapsuleColors(
    wax = WaxDark,
    right = Color(0xFF9BE3CB),
    rightContainer = Color(0xFF1B463A),
    wrong = Color(0xFFD5C4F7),
    wrongContainer = Color(0xFF3D3158),
)

private val LocalCapsuleColors = staticCompositionLocalOf { LightCapsuleColors }

val MaterialTheme.capsuleColors: CapsuleColors
    @Composable get() = LocalCapsuleColors.current

// Nearly square corners, like paper.
private val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

/** The same colours on every phone: the red wax is part of the app, so it does not follow the wallpaper. */
@Composable
fun ThesisCapsuleTheme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCapsuleColors provides if (isDark) DarkCapsuleColors else LightCapsuleColors) {
        MaterialTheme(
            colorScheme = if (isDark) DarkColors else LightColors,
            shapes = PaperShapes,
            typography = Typography,
            content = content,
        )
    }
}
