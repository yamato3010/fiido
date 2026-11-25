package com.yamato3010.fiido

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
internal fun FeedDrawer(
    drawerState: DrawerState,
    library: Library,
    selectedFilter: String?,
    onSelect: (String) -> Unit,
    onSettings: () -> Unit
) {
    val counts = library.sources.groupingBy { it.folder }.eachCount()
    ModalDrawerSheet(
        drawerState = drawerState,
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        drawerShape = RoundedCornerShape(topEnd = 36.dp, bottomEnd = 36.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Text("フィード", Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.headlineLarge)
            }
            item { FeedDrawerItem("マイフィード", FiidoIcons.DynamicFeed, selectedFilter == "all") { onSelect("all") } }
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
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            HorizontalDivider(Modifier.padding(bottom = 8.dp))
            FeedDrawerItem("設定", FiidoIcons.Settings, selected = false, onClick = onSettings)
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
        shape = if (selected) MaterialTheme.shapes.large else MaterialTheme.shapes.medium,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedBadgeColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        badge = count?.let { { Text(it.toString()) } }
    )
}
