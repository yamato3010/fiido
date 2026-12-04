package com.yamato3010.fiido

import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.drop

/** Uses Compose's system-aware feedback, including AndroidX compatibility fallbacks. */
internal fun HapticFeedback.toggleFeedback(checked: Boolean) {
    performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
}

@Composable
internal fun PullRefreshHaptics(state: PullToRefreshState, enabled: Boolean, refreshing: Boolean) {
    val haptic = LocalHapticFeedback.current
    val canFeedback by rememberUpdatedState(enabled && !refreshing)
    LaunchedEffect(state, haptic) {
        // Ignore the initial state (including restoration). Only crossing the drag threshold counts.
        snapshotFlow { state.distanceFraction >= 1f }.drop(1).collect { crossed ->
            if (crossed && canFeedback) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }
}
