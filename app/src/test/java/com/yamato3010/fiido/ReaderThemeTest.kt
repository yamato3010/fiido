package com.yamato3010.fiido

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderThemeTest {
    @Test
    fun standardFollowsTheAppAndCustomThemesRemainIndependent() {
        val light = lightColorScheme()
        val dark = darkColorScheme()
        assertSame(light, readerColorScheme(ReaderBackground.Standard, light))
        assertSame(dark, readerColorScheme(ReaderBackground.Standard, dark))
        ReaderBackground.entries.filter { it != ReaderBackground.Standard }.forEach { theme ->
            val fromLight = readerColorScheme(theme, light)
            val fromDark = readerColorScheme(theme, dark)
            assertTrue("$theme follows app background", fromLight.background == fromDark.background)
            assertTrue("$theme follows app text", fromLight.onBackground == fromDark.onBackground)
        }
    }

    @Test
    fun readerThemesKeepTextReadableAgainstTheirSurfaces() {
        ReaderBackground.entries.forEach { theme ->
            val colors = readerColorScheme(theme, lightColorScheme())
            listOf(
                colors.onBackground to colors.background,
                colors.onSurface to colors.surfaceContainerLow,
                colors.onSurfaceVariant to colors.surfaceContainerHigh,
                colors.primary to colors.background,
                colors.onPrimary to colors.primary,
                colors.onPrimaryContainer to colors.primaryContainer,
                colors.onSecondaryContainer to colors.secondaryContainer
            ).forEach { (text, background) ->
                assertTrue("$theme has insufficient text contrast", contrast(text, background) >= 4.5f)
            }
        }
    }

    private fun contrast(first: Color, second: Color): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }
}
