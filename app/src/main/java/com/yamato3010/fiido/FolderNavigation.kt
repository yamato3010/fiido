package com.yamato3010.fiido

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun FeedDrawer(
    drawerState: DrawerState,
    library: Library,
    selectedFilter: String?,
    onSelect: (String) -> Unit
) {
    val counts = library.sources.groupingBy { it.folder }.eachCount()
    ModalDrawerSheet(drawerState = drawerState) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Text("フィード", Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            item { FeedDrawerItem("すべて", FiidoIcons.DynamicFeed, selectedFilter == "overview") { onSelect("overview") } }
            item { FeedDrawerItem("未読", FiidoIcons.Inbox, selectedFilter == "unread") { onSelect("unread") } }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("フォルダ", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(library.folders, key = { "folder:$it" }) { folder ->
                val id = "folder:$folder"
                FeedDrawerItem(folder, FiidoIcons.Folder, selectedFilter == id, counts[folder] ?: 0) { onSelect(id) }
            }
            if (null in counts) {
                item {
                    FeedDrawerItem("未分類", FiidoIcons.Folder, selectedFilter == "unfiled", counts[null]) {
                        onSelect("unfiled")
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedDrawerItem(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    count: Int? = null,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        label = { Text(title) },
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, null) },
        badge = count?.let { { Text(it.toString()) } }
    )
}

@Composable
internal fun FolderManagementScreen(
    library: Library,
    onCreate: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (Source) -> Unit,
    onUnsubscribe: (Source) -> Unit
) {
    val subscriptions = library.sources.groupBy { it.folder }
    var expandedGroups by rememberSaveable { mutableStateOf(emptyList<String>()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = tabContentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TabHeading("フォルダと購読", "${library.folders.size} 件のフォルダ  ·  ${library.sources.size} 件の購読")
        }
        item {
            FilledTonalButton(onClick = onCreate) {
                Icon(FiidoIcons.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("新しいフォルダ")
            }
        }
        if (library.folders.isEmpty() && library.sources.isEmpty()) {
            item {
                EmptyCard(FiidoIcons.Folder, "購読中のフィードはありません",
                    "右上の＋から配信元を追加できます。")
            }
        }
        val groups: List<String?> = if (null in subscriptions) library.folders + listOf(null) else library.folders
        groups.forEach { folder ->
            val groupSources = subscriptions[folder].orEmpty()
            val groupKey = folder?.let { "heading:$it" } ?: "unfiled"
            val expanded = groupKey in expandedGroups
            item(key = groupKey) {
                Surface(
                    modifier = Modifier.animateItem(),
                    shape = RoundedCornerShape(26.dp, 26.dp, 26.dp, 10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            Modifier.weight(1f)
                                .clickable(role = Role.Button) {
                                    expandedGroups = if (expanded) expandedGroups - groupKey else expandedGroups + groupKey
                                }
                                .semantics { stateDescription = if (expanded) "展開済み" else "折りたたみ済み" }
                                .heightIn(min = 64.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(if (expanded) FiidoIcons.ChevronUp else FiidoIcons.ChevronDown, null,
                                Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Icon(FiidoIcons.Folder, null)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(folder ?: "未分類", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${groupSources.size} 件の購読", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (folder != null) {
                            IconButton(onClick = { onRename(folder) }) {
                                Icon(FiidoIcons.Edit, "${folder}の名前を変更")
                            }
                            IconButton(onClick = { onDelete(folder) }) {
                                Icon(FiidoIcons.RemoveCircleOutline, "${folder}を削除")
                            }
                        }
                    }
                }
            }
            if (expanded) {
                if (groupSources.isEmpty()) {
                    item(key = "empty:$groupKey") {
                        Text("このフォルダに購読はありません",
                            Modifier.animateItem().padding(horizontal = 16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(groupSources, key = { "source:${it.url}" }) { source ->
                    ManagedSubscription(source, onMove, onUnsubscribe, Modifier.animateItem())
                }
            }
        }
    }
}

@Composable
private fun ManagedSubscription(
    source: Source,
    onMove: (Source) -> Unit,
    onUnsubscribe: (Source) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(25.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(source.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium)
            IconButton(onClick = { onMove(source) }) {
                Icon(FiidoIcons.Folder, "${source.title}のフォルダを変更")
            }
            IconButton(onClick = { onUnsubscribe(source) }) {
                Icon(FiidoIcons.RemoveCircleOutline, "${source.title} の購読を解除")
            }
        }
    }
}
