package com.yamato3010.fiido

import com.yamato3010.fiido.ui.theme.ThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test
    fun systemModeFollowsDeviceWhileExplicitModesOverrideIt() {
        assertFalse(ThemeMode.System.isDark(false))
        assertTrue(ThemeMode.System.isDark(true))
        assertFalse(ThemeMode.Light.isDark(false))
        assertFalse(ThemeMode.Light.isDark(true))
        assertTrue(ThemeMode.Dark.isDark(false))
        assertTrue(ThemeMode.Dark.isDark(true))
    }
}
