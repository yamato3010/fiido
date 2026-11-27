package com.yamato3010.fiido

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.yamato3010.fiido.ui.theme.FiidoTheme
import java.util.concurrent.atomic.AtomicReference
import androidx.compose.material3.ColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @SdkSuppress(minSdkVersion = 31)
    fun themeChangesApplyImmediatelyPersistAndReachTheStandardReader() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("app_theme", Context.MODE_PRIVATE)
        val original = preferences.all
        val generation = mutableIntStateOf(0)
        val observed = AtomicReference<ColorScheme>()
        try {
            preferences.edit().putString("mode", "Light").putBoolean("dynamic_color", true).commit()
            compose.setContent {
                key(generation.intValue) {
                    FiidoTheme {
                        val colors = MaterialTheme.colorScheme
                        SideEffect { observed.set(colors) }
                        SettingsScreen(remember { SnackbarHostState() }, false, null, {}, {})
                    }
                }
            }
            compose.onNodeWithTag("dynamic_color_switch").assertIsOn()
            compose.runOnIdle {
                assertEquals(dynamicLightColorScheme(context).primary, observed.get().primary)
            }
            compose.onNodeWithText("ダーク").performClick().assertIsSelected()
            compose.runOnIdle {
                val colors = observed.get()
                assertEquals(dynamicDarkColorScheme(context).background, colors.background)
                assertEquals(colors, readerColorScheme(ReaderBackground.Standard, colors))
                assertNotEquals(colors.background, readerColorScheme(ReaderBackground.Sepia, colors).background)
            }
            compose.onNodeWithTag("dynamic_color_switch").performClick().assertIsOff()
            val fixedDark = observed.get()
            compose.runOnIdle { generation.intValue++ }
            compose.onNodeWithText("ダーク").assertIsSelected()
            compose.onNodeWithTag("dynamic_color_switch").assertIsOff()
            compose.runOnIdle { assertEquals(fixedDark.primary, observed.get().primary) }
            compose.onNodeWithTag("dynamic_color_switch").performClick().assertIsOn()
            compose.runOnIdle { assertEquals(dynamicDarkColorScheme(context).primary, observed.get().primary) }
            compose.onNodeWithText("OPMLをインポート").performScrollTo()
        } finally {
            preferences.edit().apply {
                if (original.containsKey("mode")) putString("mode", original["mode"] as String) else remove("mode")
                if (original.containsKey("dynamic_color")) putBoolean("dynamic_color", original["dynamic_color"] as Boolean)
                else remove("dynamic_color")
            }.commit()
        }
    }
}
