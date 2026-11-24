package com.yamato3010.fiido

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun FeedOverview(
    library: Library,
    contentPadding: PaddingValues,
    onCreateFolder: () -> Unit,
    onFeed: (String) -> Unit,
    onExplore: () -> Unit,
    onSaved: () -> Unit
) {
    val folderCounts = library.sources.groupingBy { it.folder }.eachCount()
    val folders: List<String?> = if (null in folderCounts) library.folders + listOf(null) else library.folders
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("feed-overview"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            TabHeading(
                "すべて",
                "${library.folders.size} 件のフォルダ  ·  ${library.sources.size} 件の購読",
                FiidoIcons.Folder,
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        }
        item {
            OverviewRow("すべてのフィード", FiidoIcons.DynamicFeed, "既読の記事も含めて表示",
                first = true) { onFeed("all") }
        }
        item {
            OverviewRow("デイリーアップデート", FiidoIcons.Calendar, "今日公開された記事") { onFeed("daily") }
        }
        item { OverviewRow("未読", FiidoIcons.Inbox) { onFeed("unread") } }
        item { OverviewRow("あとで読む", FiidoIcons.BookmarkBorder, onClick = onSaved) }
        item { OverviewRow("見つける", FiidoIcons.Explore, last = true, onClick = onExplore) }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("フォルダ", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                FilledTonalButton(onClick = onCreateFolder) {
                    Icon(FiidoIcons.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新しいフォルダ")
                }
            }
        }
        itemsIndexed(folders, key = { _, folder -> folder?.let { "folder:$it" } ?: "unfiled" }) { index, folder ->
            OverviewRow(
                title = folder ?: "未分類",
                icon = FiidoIcons.Folder,
                subtitle = "${folderCounts[folder] ?: 0} 件の購読",
                first = index == 0,
                last = index == folders.lastIndex
            ) { onFeed(folder?.let { "folder:$it" } ?: "unfiled") }
        }

        item { OverviewSectionHeading("購読先") }
        if (library.sources.isEmpty()) item {
            EmptyCard(FiidoIcons.DynamicFeed, "購読中のフィードはありません", "右上の＋から配信元を追加できます。")
        }
        itemsIndexed(library.sources, key = { _, source -> "source:${source.url}" }) { index, source ->
            OverviewRow(
                title = source.title,
                icon = FiidoIcons.Newspaper,
                subtitle = source.folder,
                first = index == 0,
                last = index == library.sources.lastIndex
            ) { onFeed("source:${source.url}") }
        }
    }
}

@Composable
private fun OverviewSectionHeading(title: String) {
    Text(title, Modifier.padding(top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun OverviewRow(
    title: String,
    icon: ImageVector,
    subtitle: String? = null,
    first: Boolean = false,
    last: Boolean = false,
    onClick: () -> Unit
) {
    val top = if (first) 28.dp else 8.dp
    val bottom = if (last) 28.dp else 8.dp
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(FiidoIcons.ArrowForward, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
