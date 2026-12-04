package com.yamato3010.fiido

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderMembershipSheet(
    folder: String,
    sources: List<Source>,
    onDismiss: () -> Unit,
    onSave: suspend (Set<String>) -> Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val initial = sources.filter { it.folder == folder }.map { it.url }
    var checkedUrls by rememberSaveable(folder) { mutableStateOf(initial) }
    val changed = checkedUrls.toSet() != initial.toSet()
    var optionsOpen by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val colors = MaterialTheme.colorScheme

    fun closeThen(action: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            sheetState.hide()
            action()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = colors.surfaceContainer
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.88f)
                    .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryContainer) {
                        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                            Icon(FiidoIcons.Folder, contentDescription = null)
                        }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("フォルダ設定", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                        Text(folder, style = MaterialTheme.typography.headlineSmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Box {
                        FilledTonalIconButton(onClick = { optionsOpen = true }, enabled = !closing && !saving) {
                            Icon(FiidoIcons.More, "フォルダの操作")
                        }
                        DropdownMenu(expanded = optionsOpen, onDismissRequest = { optionsOpen = false }) {
                            DropdownMenuItem(text = { Text("名前を変更") }, enabled = !changed, onClick = {
                                optionsOpen = false
                                closeThen(onRename)
                            })
                            DropdownMenuItem(text = { Text("削除") }, enabled = !changed, onClick = {
                                optionsOpen = false
                                closeThen(onDelete)
                            })
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("所属するフィード", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Surface(shape = RoundedCornerShape(50), color = colors.secondaryContainer) {
                        Text("${checkedUrls.size} 件選択中", Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (sources.isEmpty()) {
                    Text("購読中のフィードはありません。", Modifier.padding(vertical = 16.dp),
                        color = colors.onSurfaceVariant)
                } else {
                    LazyColumn(
                        Modifier.weight(1f, fill = false),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(sources, key = { it.url }) { source ->
                            val checked = source.url in checkedUrls
                            MembershipRow(
                                source = source,
                                previousFolder = source.folder?.takeIf { it != folder },
                                checked = checked,
                                enabled = !closing && !saving,
                                onCheckedChange = { selected ->
                                    checkedUrls = if (selected) checkedUrls + source.url else checkedUrls - source.url
                                }
                            )
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { closeThen(onDismiss) }, enabled = !closing && !saving) { Text("キャンセル") }
                    Button(
                        onClick = {
                            saving = true
                            scope.launch {
                                try { if (onSave(checkedUrls.toSet())) closeThen(onDismiss) }
                                finally { saving = false }
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        enabled = !closing && !saving
                    ) {
                        Icon(FiidoIcons.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("保存")
                    }
                }
            }
        }
    }
}

@Composable
private fun MembershipRow(
    source: Source,
    previousFolder: String?,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val haptic = LocalHapticFeedback.current
    val background by animateColorAsState(
        if (checked) colors.primaryContainer else colors.surface,
        animationSpec = motion.fastEffectsSpec(),
        label = "選択背景"
    )
    val corner by animateDpAsState(
        if (checked) 28.dp else 14.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "選択形状"
    )
    Surface(shape = RoundedCornerShape(corner), color = background) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = {
                    haptic.toggleFeedback(it)
                    onCheckedChange(it)
                })
                .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked, onCheckedChange = null, enabled = enabled)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(source.title, style = MaterialTheme.typography.titleSmall)
                previousFolder?.let {
                    Text("現在のフォルダ：$it", style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
            }
        }
    }
}
