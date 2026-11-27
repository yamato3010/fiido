package com.yamato3010.fiido

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowCompat

internal enum class ReaderBackground(val title: String) {
    Standard("標準"),
    Paper("ホワイト"),
    Dark("ダーク"),
    Sepia("セピア"),
    Sage("セージ")
}

@Composable
internal fun ReaderSystemBars(colors: ColorScheme) {
    val view = LocalView.current
    val darkIcons = colors.background.luminance() > 0.5f
    DisposableEffect(view, darkIcons) {
        val activity = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
        val controller = activity?.let { WindowCompat.getInsetsController(it.window, view) }
        val previousStatus = controller?.isAppearanceLightStatusBars ?: false
        val previousNavigation = controller?.isAppearanceLightNavigationBars ?: false
        controller?.isAppearanceLightStatusBars = darkIcons
        controller?.isAppearanceLightNavigationBars = darkIcons
        onDispose {
            controller?.isAppearanceLightStatusBars = previousStatus
            controller?.isAppearanceLightNavigationBars = previousNavigation
        }
    }
}

internal fun readerColorScheme(background: ReaderBackground, appColors: ColorScheme): ColorScheme =
    when (background) {
        ReaderBackground.Standard -> appColors
        ReaderBackground.Paper -> lightReaderColors(
            background = Color(0xFFFFFEFC), text = Color(0xFF292824),
            surface = Color(0xFFF5F4F0), raised = Color(0xFFECEBE6),
            muted = Color(0xFF595850), accent = Color(0xFF565E45),
            accentContainer = Color(0xFFE1E6D3), onAccentContainer = Color(0xFF252E19),
            outline = Color(0xFFCBCBC0)
        )
        ReaderBackground.Dark -> darkColorScheme(
            background = Color(0xFF151718), onBackground = Color(0xFFE4E5E2),
            surface = Color(0xFF151718), onSurface = Color(0xFFE4E5E2),
            surfaceContainerLow = Color(0xFF1C1F20), surfaceContainer = Color(0xFF232627),
            surfaceContainerHigh = Color(0xFF2C3031), onSurfaceVariant = Color(0xFFBBC5C5),
            primary = Color(0xFFA8D1CF), onPrimary = Color(0xFF103736),
            primaryContainer = Color(0xFF2D4D4C), onPrimaryContainer = Color(0xFFCBE9E7),
            secondary = Color(0xFFB5CBC9), onSecondary = Color(0xFF203635),
            secondaryContainer = Color(0xFF354B49), onSecondaryContainer = Color(0xFFD0E6E3),
            outline = Color(0xFF84918F), outlineVariant = Color(0xFF414B4A)
        )
        ReaderBackground.Sepia -> lightReaderColors(
            background = Color(0xFFF7EEDC), text = Color(0xFF45372A),
            surface = Color(0xFFF0E4CD), raised = Color(0xFFE9DCC2),
            muted = Color(0xFF6D5B47), accent = Color(0xFF80532F),
            accentContainer = Color(0xFFEED5B5), onAccentContainer = Color(0xFF3C2917),
            outline = Color(0xFFCDBB9E)
        )
        ReaderBackground.Sage -> lightReaderColors(
            background = Color(0xFFEDF3E8), text = Color(0xFF2D392C),
            surface = Color(0xFFE2EBDC), raised = Color(0xFFD8E4D1),
            muted = Color(0xFF53634E), accent = Color(0xFF46653C),
            accentContainer = Color(0xFFCEDEBF), onAccentContainer = Color(0xFF263D20),
            outline = Color(0xFFB4C5AB)
        )
    }

private fun lightReaderColors(
    background: Color,
    text: Color,
    surface: Color,
    raised: Color,
    muted: Color,
    accent: Color,
    accentContainer: Color,
    onAccentContainer: Color,
    outline: Color
) = lightColorScheme(
    background = background, onBackground = text,
    surface = background, onSurface = text,
    surfaceContainerLow = surface, surfaceContainer = surface, surfaceContainerHigh = raised,
    onSurfaceVariant = muted,
    primary = accent, onPrimary = Color.White,
    primaryContainer = accentContainer, onPrimaryContainer = onAccentContainer,
    secondary = accent, onSecondary = Color.White,
    secondaryContainer = accentContainer, onSecondaryContainer = onAccentContainer,
    outline = muted, outlineVariant = outline
)
