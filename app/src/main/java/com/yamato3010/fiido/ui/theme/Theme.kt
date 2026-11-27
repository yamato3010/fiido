package com.yamato3010.fiido.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF5040A4), onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DEFF), onPrimaryContainer = Color(0xFF211052),
    secondary = Color(0xFF655080), onSecondary = Color.White,
    tertiary = Color(0xFF8A481F), onTertiary = Color.White,
    secondaryContainer = Color(0xFFECE3FF), onSecondaryContainer = Color(0xFF30224D),
    tertiaryContainer = Color(0xFFFFDAB9), onTertiaryContainer = Color(0xFF4A2612),
    background = Color(0xFFF8F5FF), onBackground = Color(0xFF211B2E), surface = Color(0xFFF8F5FF),
    onSurface = Color(0xFF211B2E), onSurfaceVariant = Color(0xFF514960),
    surfaceContainerLow = Color(0xFFF3EEFC),
    surfaceContainer = Color(0xFFEEE8F7), surfaceContainerHigh = Color(0xFFE8E0F3),
    outlineVariant = Color(0xFFD7CDE4)
)

private val Dark = darkColorScheme(
    primary = Color(0xFFCCBFFF), onPrimary = Color(0xFF30206E),
    primaryContainer = Color(0xFF493794), onPrimaryContainer = Color(0xFFE8DEFF),
    secondary = Color(0xFFD9C2F6), onSecondary = Color(0xFF392550),
    tertiary = Color(0xFFFFB786), onTertiary = Color(0xFF512509),
    secondaryContainer = Color(0xFF413451), onSecondaryContainer = Color(0xFFEDE0FF),
    tertiaryContainer = Color(0xFF613D25), onTertiaryContainer = Color(0xFFFFDAB9),
    surface = Color(0xFF171321), background = Color(0xFF171321), onBackground = Color(0xFFEAE1F6),
    onSurface = Color(0xFFEAE1F6), onSurfaceVariant = Color(0xFFCFC3DB),
    surfaceContainerLow = Color(0xFF1E192A),
    surfaceContainer = Color(0xFF231E31), surfaceContainerHigh = Color(0xFF30283F),
    outlineVariant = Color(0xFF4D435A)
)

private val FiidoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun FiidoTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context.applicationContext) { ThemePreferences(context.applicationContext) }
    val dark = preferences.mode.isDark(isSystemInDarkTheme())
    val colors = when {
        preferences.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    CompositionLocalProvider(LocalThemePreferences provides preferences) {
        MaterialTheme(
            colorScheme = colors,
            typography = FiidoTypography,
            shapes = FiidoShapes,
            motionScheme = MotionScheme.expressive(),
            content = content
        )
    }
}
