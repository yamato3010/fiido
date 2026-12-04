package com.yamato3010.fiido

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.yamato3010.fiido.ui.theme.LocalThemePreferences
import com.yamato3010.fiido.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    snackbar: SnackbarHostState,
    importing: Boolean,
    error: String?,
    onBack: () -> Unit,
    onImport: () -> Unit,
    updateState: AppUpdateState = rememberAppUpdateState(),
    onShowIntroduction: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("設定") },
                navigationIcon = {
                    BackButton(onClick = onBack)
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp)
            ) {
                ThemeSettingsCard()
                Spacer(Modifier.height(24.dp))
                Text(
                    "購読",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Card {
                    ListItem(
                        supportingContent = { Text("OPMLファイルからフィードの購読先を追加") },
                        trailingContent = { Icon(FiidoIcons.ArrowForward, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.clickable(enabled = !importing, role = Role.Button, onClick = onImport)
                    ) { Text("OPMLをインポート") }
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (error != null) {
                    Text(
                        error,
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(Modifier.height(24.dp))
                AppUpdateSettings(updateState)
                Spacer(Modifier.height(24.dp))
                Text("このアプリについて", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Card {
                    ListItem(
                        supportingContent = { Text("はじめの案内をもう一度見る") },
                        leadingContent = { Icon(FiidoIcons.Explore, null) },
                        trailingContent = { Icon(FiidoIcons.ArrowForward, null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.clickable(role = Role.Button, onClick = onShowIntroduction)
                    ) { Text("fiidoの使い方") }
                }
            }
        }
    }
}

@Composable
private fun ThemeSettingsCard() {
    val preferences = LocalThemePreferences.current
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("見た目", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
        Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(FiidoIcons.Palette, null)
                    Text("テーマ", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = preferences.mode == mode,
                            onClick = {
                                if (preferences.mode != mode) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                preferences.updateMode(mode)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size)
                        ) { Text(mode.title, style = MaterialTheme.typography.labelMedium) }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().testTag("dynamic_color_switch")
                        .toggleable(value = preferences.dynamicColor,
                            enabled = preferences.supportsDynamicColor, role = Role.Switch,
                            onValueChange = {
                                haptic.toggleFeedback(it)
                                preferences.updateDynamicColor(it)
                            })
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("壁紙の色を使う", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (preferences.supportsDynamicColor) "Material You · 壁紙に合わせた配色"
                            else "Material YouはAndroid 12以降で利用できます",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                        )
                    }
                    Switch(checked = preferences.dynamicColor, onCheckedChange = null,
                        enabled = preferences.supportsDynamicColor)
                }
                HorizontalDivider(color = colors.outlineVariant)
                Text("現在の配色", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("メイン" to colors.primary, "サブ" to colors.secondary, "アクセント" to colors.tertiary)
                        .forEach { (label, color) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.fillMaxWidth().height(30.dp).background(color, MaterialTheme.shapes.small))
                                Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                        }
                }
            }
        }
    }
}
