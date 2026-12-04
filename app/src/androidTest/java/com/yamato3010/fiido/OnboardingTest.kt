package com.yamato3010.fiido

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yamato3010.fiido.ui.theme.FiidoTheme
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingTest {
    @get:Rule val compose = createComposeRule()

    private fun isolatedContext(): Context {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "onboarding-test-${UUID.randomUUID()}"
        return object : ContextWrapper(base) {
            override fun getSharedPreferences(ignored: String, mode: Int) = base.getSharedPreferences(name, mode)
        }
    }

    @Test
    fun pagesRestorePositionAndFinishOnlyAtTheEnd() {
        var finished = false
        val restoration = StateRestorationTester(compose)
        restoration.setContent { FiidoTheme { OnboardingScreen { finished = true } } }
        compose.onNodeWithText("好きな情報を、\nひとつに。").assertIsDisplayed()
        compose.onNodeWithText("次へ").performClick()
        compose.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("気になる、から\nはじめよう。").assertIsDisplayed()
        compose.onNodeWithContentDescription("戻る").performClick()
        compose.onNodeWithText("好きな情報を、\nひとつに。").assertIsDisplayed()
        compose.onNodeWithText("次へ").performClick()
        compose.onNodeWithText("次へ").performClick()
        compose.onNodeWithText("読む時間を、\nあなたらしく。").assertIsDisplayed()
        compose.runOnIdle { assertFalse(finished) }
        compose.onNodeWithText("はじめる").performClick()
        compose.runOnIdle { assertTrue(finished) }
    }

    @Test
    fun skippingPersistsAndReopeningPreservesReaderState() {
        val context = isolatedContext()
        var generation by mutableIntStateOf(0)
        try {
            compose.setContent {
                CompositionLocalProvider(LocalContext provides context) {
                    FiidoTheme {
                        key(generation) {
                            OnboardingGate { showIntroduction ->
                                var count by rememberSaveable { mutableIntStateOf(0) }
                                Column {
                                    Button(onClick = { count++ }) { Text("ホーム $count") }
                                    Button(onClick = showIntroduction) { Text("案内を再表示") }
                                }
                            }
                        }
                    }
                }
            }
            compose.onNodeWithText("スキップ").performClick()
            compose.runOnIdle { assertTrue(OnboardingPreferences(context).completed) }
            // A fresh gate reads the persisted completion and opens the reader directly.
            compose.runOnIdle { generation++ }
            compose.onNodeWithText("ホーム 0").assertExists().performClick()
            compose.onNodeWithText("案内を再表示").performClick()
            compose.onNodeWithText("好きな情報を、\nひとつに。").assertIsDisplayed()
            compose.onNodeWithText("スキップ").performClick()
            compose.onNodeWithText("ホーム 1").assertExists()
        } finally {
            context.getSharedPreferences("onboarding", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }
}
