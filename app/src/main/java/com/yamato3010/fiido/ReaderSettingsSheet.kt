package com.yamato3010.fiido

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal enum class ReaderFont(val title: String, val subtitle: String, val family: FontFamily) {
    SansSerif("ゴシック体", "Sans serif", FontFamily.SansSerif),
    Serif("明朝体", "Serif", FontFamily.Serif),
    Monospace("等幅", "Monospace", FontFamily.Monospace)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSettingsSheet(
    fontSize: Int,
    font: ReaderFont,
    background: ReaderBackground,
    appColors: ColorScheme,
    onFontSizeChange: (Int) -> Unit,
    onFontChange: (ReaderFont) -> Unit,
    onBackgroundChange: (ReaderBackground) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val scope = rememberCoroutineScope()
    val sizeSlider = rememberSliderState(value = fontSize.toFloat(), steps = 15, trackRange = 14f..30f)
    sizeSlider.value = fontSize.toFloat()
    var lastSize by remember(fontSize) { mutableIntStateOf(fontSize) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = colors.surfaceContainerLow
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = RoundedCornerShape(20.dp), color = colors.primaryContainer) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                        Icon(FiidoIcons.FormatSize, contentDescription = null, modifier = Modifier.size(28.dp))
                    }
                }
                Column {
                    Text("リーダー表示設定", style = MaterialTheme.typography.headlineSmall)
                    Text("読みやすさを、あなた好みに。", style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
            }

            Surface(shape = RoundedCornerShape(28.dp), color = colors.background,
                contentColor = colors.onBackground) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("プレビュー", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    Text("新しい発見を、心地よい文字で。\n自分に合った読み方を見つけよう。",
                        fontFamily = font.family, fontSize = fontSize.sp, lineHeight = (fontSize * 1.65f).sp)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("背景テーマ", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 4.dp))
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderBackground.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                val selected = background == option
                                val swatch = readerColorScheme(option, appColors)
                                val corner by animateDpAsState(
                                    if (selected) 24.dp else 16.dp,
                                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    label = "背景テーマ形状"
                                )
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(corner),
                                    color = swatch.background,
                                    contentColor = swatch.onBackground,
                                    border = BorderStroke(if (selected) 2.dp else 1.dp,
                                        if (selected) colors.primary else colors.outlineVariant)
                                ) {
                                    Column(
                                        Modifier.selectable(selected, role = Role.RadioButton,
                                            onClick = {
                                                if (!selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                onBackgroundChange(option)
                                            })
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text("Aa", Modifier.weight(1f), fontFamily = font.family,
                                                style = MaterialTheme.typography.headlineSmall)
                                            if (selected) Icon(FiidoIcons.Check, null, Modifier.size(18.dp))
                                        }
                                        Text(option.title, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            Surface(shape = RoundedCornerShape(28.dp), color = colors.surfaceContainerHigh) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("文字サイズ", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Surface(shape = RoundedCornerShape(50), color = colors.secondaryContainer) {
                            Text("${fontSize} sp", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Slider(
                        state = sizeSlider,
                        onValueChange = {
                            val size = it.roundToInt()
                            if (size != lastSize) {
                                lastSize = size
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                onFontSizeChange(size)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "文字サイズ" }
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("あ  14", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        Text("あ  30", style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("フォント", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp))
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReaderFont.entries.forEach { option ->
                        val selected = font == option
                        val background by animateColorAsState(
                            if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(), label = "フォント背景"
                        )
                        val corner by animateDpAsState(
                            if (selected) 28.dp else 16.dp,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), label = "フォント形状"
                        )
                        Surface(shape = RoundedCornerShape(corner), color = background) {
                            Row(
                                Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton,
                                    onClick = {
                                        if (!selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        onFontChange(option)
                                    }).heightIn(min = 64.dp)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text("あ Aa", fontFamily = option.family, fontSize = 22.sp)
                                Column(Modifier.weight(1f)) {
                                    Text(option.title, style = MaterialTheme.typography.titleSmall)
                                    Text(option.subtitle, style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant)
                                }
                                RadioButton(selected = selected, onClick = null)
                            }
                        }
                    }
                }
            }
            Button(
                onClick = { scope.launch { sheetState.hide(); onDismiss() } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text("完了") }
        }
    }
}
