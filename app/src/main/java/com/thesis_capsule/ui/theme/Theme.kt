package com.thesis_capsule.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Green for a claim that came true. Material has no name for it; a wrong one uses the error colours. */
@Immutable
data class RightColors(val container: Color, val content: Color)

private val RightLight = RightColors(container = Color(0xFFB8F0C8), content = Color(0xFF0B5229))
private val RightDark = RightColors(container = Color(0xFF15512D), content = Color(0xFFB8F0C8))

private val LocalRightColors = staticCompositionLocalOf { RightLight }

val MaterialTheme.rightColors: RightColors
    @Composable get() = LocalRightColors.current

/** Android's own look, in the colours of the user's wallpaper. */
@Composable
fun ThesisCapsuleTheme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        isDark -> FallbackDark
        else -> FallbackLight
    }
    CompositionLocalProvider(LocalRightColors provides if (isDark) RightDark else RightLight) {
        MaterialTheme(colorScheme = colors, typography = Typography, content = content)
    }
}
