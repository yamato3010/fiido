package com.yamato3010.fiido

import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yamato3010.fiido.ui.theme.FiidoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HapticsTest {
    @get:Rule val compose = createComposeRule()

    private class FeedbackRecorder : HapticFeedback {
        val events = mutableListOf<HapticFeedbackType>()
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            events += hapticFeedbackType
        }
    }

    @Test
    fun bookmarksVibrateForUserTogglesButNotRestoredState() {
        val feedback = FeedbackRecorder()
        var saved by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                FiidoTheme { BookmarkButton(saved) { saved = !saved } }
            }
        }
        compose.runOnIdle { saved = true }
        compose.runOnIdle { assertEquals(emptyList<HapticFeedbackType>(), feedback.events) }
        compose.onNodeWithContentDescription("保存を解除").performClick()
        compose.onNodeWithContentDescription("記事を保存").performClick()
        compose.runOnIdle { assertEquals(listOf(HapticFeedbackType.ToggleOff, HapticFeedbackType.ToggleOn), feedback.events) }
    }

    @Test
    fun pullFeedbackOnlyOccursOnThresholdCrossingsAndNotAutomaticRefresh() {
        val feedback = FeedbackRecorder()
        val state = PullToRefreshState()
        runBlocking { state.snapTo(1f) } // Restoring a visible indicator must be silent.
        var refreshing by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                PullRefreshHaptics(state, enabled, refreshing)
            }
        }
        fun snap(value: Float) {
            compose.runOnIdle { runBlocking { state.snapTo(value) } }
            compose.waitForIdle()
        }
        compose.runOnIdle { assertEquals(emptyList<HapticFeedbackType>(), feedback.events) }
        snap(0f)
        snap(.9f)
        snap(1f)
        snap(1.2f)
        compose.runOnIdle { assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), feedback.events) }
        snap(.8f)
        snap(1f)
        compose.runOnIdle { refreshing = true }
        snap(0f)
        snap(1f)
        compose.runOnIdle { refreshing = false }
        compose.waitForIdle()
        compose.runOnIdle { enabled = false }
        snap(0f)
        snap(1f)
        compose.runOnIdle {
            assertEquals(List(2) { HapticFeedbackType.GestureThresholdActivate }, feedback.events)
        }
    }

    @Test
    fun onboardingSettlesOncePerPageAndRestorationIsSilent() {
        val feedback = FeedbackRecorder()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                FiidoTheme { OnboardingScreen {} }
            }
        }
        compose.runOnIdle { assertEquals(emptyList<HapticFeedbackType>(), feedback.events) }
        compose.onNodeWithText("次へ").performClick()
        compose.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertEquals(listOf(HapticFeedbackType.SegmentTick), feedback.events) }
        compose.onNodeWithText("次へ").performClick()
        compose.onNodeWithText("はじめる").performClick()
        compose.runOnIdle {
            assertEquals(listOf(HapticFeedbackType.SegmentTick, HapticFeedbackType.SegmentTick, HapticFeedbackType.Confirm), feedback.events)
        }
    }
}
