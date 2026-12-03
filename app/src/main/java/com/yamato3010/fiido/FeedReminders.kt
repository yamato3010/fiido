package com.yamato3010.fiido

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
internal fun rememberDueReminders(reminders: List<FeedReminder>): List<FeedReminder> {
    val ordered = remember(reminders) { reminders.sortedBy { it.dueAt } }
    var now by remember(ordered) { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ordered, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now = System.currentTimeMillis()
            for (reminder in ordered) {
                val wait = reminder.dueAt - System.currentTimeMillis()
                if (wait > 0) delay(wait)
                now = System.currentTimeMillis()
            }
        }
    }
    return ordered.takeWhile { it.dueAt <= now }
}

@Composable
internal fun ReminderCard(reminder: FeedReminder, onComplete: () -> Unit) {
    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(FiidoIcons.Reminder, null)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("リマインダー", style = MaterialTheme.typography.labelMedium)
                Text(reminder.title, style = MaterialTheme.typography.titleMedium)
            }
            IconButton(onClick = onComplete) { Icon(FiidoIcons.Check, "完了") }
        }
    }
}

@Composable
internal fun RemindersDialog(
    reminders: List<FeedReminder>,
    onDismiss: () -> Unit,
    onAdd: suspend (FeedReminder) -> Boolean,
    onRemove: (FeedReminder) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("リマインダー") },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(title, { title = it }, label = { Text("内容") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "今すぐ", 60 to "1時間後", 1440 to "24時間後").forEach { (value, label) ->
                        FilterChip(minutes == value, { minutes = value }, { Text(label) })
                    }
                }
                Text("指定した時間になると「すべて」のフィードに表示します。",
                    style = MaterialTheme.typography.bodySmall)
                reminders.sortedBy { it.dueAt }.forEach { reminder ->
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(reminder.title)
                            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.JAPAN)
                                .format(Date(reminder.dueAt)), style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton(onClick = { onRemove(reminder) }) {
                            Icon(FiidoIcons.RemoveCircleOutline, "${reminder.title}を削除")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && !saving,
                onClick = {
                    val dueAt = System.currentTimeMillis() + minutes * 60_000L
                    val reminder = FeedReminder(UUID.randomUUID().toString(), title.trim(), dueAt)
                    saving = true
                    scope.launch {
                        try { if (onAdd(reminder)) title = "" }
                        finally { saving = false }
                    }
                }
            ) { Text("追加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("閉じる") } }
    )
}
