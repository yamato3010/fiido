package com.yamato3010.fiido

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yamato3010.fiido.ui.theme.FiidoTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val storage = FeedStorage(applicationContext)
        setContent {
            FiidoTheme {
                Fiido(storage) { link ->
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, link)
                    }, "記事を共有"))
                }
            }
        }
    }
}

private enum class Destination(val title: String, val icon: ImageVector) {
    Feed("フィード", FiidoIcons.DynamicFeed),
    Explore("見つける", FiidoIcons.Explore),
    Saved("保存済み", FiidoIcons.BookmarkBorder)
}

@Composable
internal fun Fiido(storage: FeedStorage, share: (String) -> Unit) {
    var library by remember { mutableStateOf(storage.load()) }
    var tab by rememberSaveable { mutableStateOf(Destination.Feed) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var returnToOverview by rememberSaveable { mutableStateOf(false) }
    var showReminders by rememberSaveable { mutableStateOf(false) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var sourceParentFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var editingMembership by rememberSaveable { mutableStateOf<String?>(null) }
    var unsubscribingSource by rememberSaveable { mutableStateOf<String?>(null) }
    var showFolderEditor by rememberSaveable { mutableStateOf(false) }
    var editingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var addError by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val homeState = rememberSaveableStateHolder()
    val sources = library.sources.associateBy { it.url }
    val context = LocalContext.current
    val dueReminders = rememberDueReminders(library.reminders)

    fun commit(next: Library): Boolean {
        return try {
            storage.save(next)
            library = next
            FeedWidgetProvider.refresh(context)
            true
        } catch (_: java.io.IOException) {
            scope.launch { snackbar.showSnackbar("端末への保存に失敗しました") }
            false
        }
    }

    fun updateStory(id: String, transform: (Story) -> Story) {
        commit(library.copy(stories = library.stories.map { if (it.id == id) transform(it) else it }))
    }

    fun merge(updates: List<Story>): List<Story> {
        val old = library.stories.associateBy { it.id }
        return (updates.map { story ->
            old[story.id]?.let { story.copy(read = it.read, saved = it.saved) } ?: story
        } + library.stories).distinctBy { it.id }.sortedByDescending { it.date }
            .groupBy { it.source }.values.flatMap { stories ->
                (stories.filter { it.saved } + stories.take(150)).distinctBy { it.id }
            }.sortedByDescending { it.date }
    }

    fun open(story: Story) {
        if (!story.read) updateStory(story.id) { it.copy(read = true) }
        selectedId = story.id
    }

    fun subscribe(url: String, folder: String?) {
        if (adding) return
        adding = true
        addError = null
        scope.launch {
            try {
                val (source, stories) = FeedClient.fetch(url, folder)
                if (library.sources.any { it.url == source.url }) {
                    addError = "このフィードは購読済みです"
                } else if (commit(library.withFolder(folder).copy(sources = library.sources + source, stories = merge(stories)))) {
                    showAdd = false
                    sourceParentFolder = null
                    filter = "all"
                    returnToOverview = false
                    tab = Destination.Feed
                    launch { snackbar.showSnackbar("${source.title} を購読しました") }
                } else {
                    addError = "購読を保存できませんでした"
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                addError = error.message ?: "フィードの読み込みに失敗しました"
            } finally {
                adding = false
            }
            if (!showAdd) addError?.let { snackbar.showSnackbar(it) }
        }
    }

    fun refresh() {
        if (refreshing || library.sources.isEmpty()) return
        val snapshot = library.sources
        refreshing = true
        scope.launch {
            try {
                val results = coroutineScope {
                    snapshot.chunked(4).flatMap { group ->
                        group.map { source ->
                            async {
                                try {
                                    source to FeedClient.fetch(source.url).second
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    source to null
                                }
                            }
                        }.awaitAll()
                    }
                }
                val active = results.filter { (source, _) -> library.sources.any { it.url == source.url } }
                val stories = active.flatMap { (source, received) ->
                    received.orEmpty().map {
                        it.copy(id = source.url + it.id.removePrefix(it.source), source = source.url)
                    }
                }
                if (stories.isNotEmpty()) commit(library.copy(stories = merge(stories)))
                val failures = active.count { it.second == null }
                if (failures > 0) launch { snackbar.showSnackbar("${failures}件のフィードを更新できませんでした") }
            } finally {
                refreshing = false
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }
    val selected = library.stories.firstOrNull { it.id == selectedId }
    if (selected != null) {
        BackHandler { selectedId = null }
        Reader(selected, sources[selected.source]?.title, { selectedId = null },
            { updateStory(selected.id) { it.copy(saved = !it.saved) } }, share)
        return
    }

    val bottomBar: @Composable () -> Unit = {
        ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            Destination.entries.forEach { destination ->
                ShortNavigationBarItem(
                    selected = tab == destination,
                    onClick = {
                        returnToOverview = false
                        sourceParentFolder = null
                        if (destination == Destination.Feed) filter = "all"
                        tab = destination
                    },
                    icon = { Icon(destination.icon, contentDescription = null) },
                    label = { Text(destination.title) }
                )
            }
        }
    }

    val currentFolder = filter.removePrefix("folder:").takeIf { filter.startsWith("folder:") && it in library.folders }
    val currentSource = filter.takeIf { it.startsWith("source:") }?.removePrefix("source:")?.let(sources::get)
    BackHandler(enabled = (sourceParentFolder != null || returnToOverview) && drawerState.isClosed) {
        val parent = sourceParentFolder
        if (parent != null) {
            filter = "folder:$parent"
            sourceParentFolder = null
        } else {
            filter = "overview"
            tab = Destination.Feed
            returnToOverview = false
        }
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            FeedDrawer(
                drawerState = drawerState,
                library = library,
                selectedFilter = filter.takeIf { tab == Destination.Feed },
                onSelect = {
                    filter = it
                    returnToOverview = false
                    sourceParentFolder = null
                    tab = Destination.Feed
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = bottomBar
        ) { insets ->
            BoxWithConstraints(
                Modifier.padding(insets).fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                val width = minOf(maxWidth, 680.dp)
                Column(Modifier.width(width).fillMaxHeight()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(FiidoIcons.Menu, "サイドメニューを開く")
                        }
                        Text("fiido", Modifier.padding(start = 9.dp).weight(1f),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
                            letterSpacing = (-1).sp)
                        if (tab == Destination.Feed) {
                            FilledTonalIconButton(onClick = { showReminders = true }) {
                                Icon(FiidoIcons.Reminder, "リマインダー")
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        when {
                            tab == Destination.Feed && currentFolder != null -> {
                                FilledIconButton(onClick = { editingMembership = currentFolder }) {
                                    Icon(FiidoIcons.Settings, "フォルダ設定")
                                }
                            }
                            tab == Destination.Feed && currentSource != null -> {
                                FilledIconButton(onClick = { unsubscribingSource = currentSource.url }) {
                                    Icon(FiidoIcons.Settings, "購読設定")
                                }
                            }
                            else -> FilledIconButton(onClick = { addError = null; showAdd = true }) {
                                Icon(FiidoIcons.Add, "フィードを追加")
                            }
                        }
                    }
                    if (adding && !showAdd) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (tab == Destination.Feed && filter == "overview") {
                        homeState.SaveableStateProvider("overview") {
                            FeedOverview(
                                library,
                                onCreateFolder = { editingFolder = null; showFolderEditor = true },
                                onFeed = { filter = it; returnToOverview = true },
                                onExplore = { tab = Destination.Explore; returnToOverview = true },
                                onSaved = { tab = Destination.Saved; returnToOverview = true }
                            )
                        }
                    } else homeState.SaveableStateProvider("home") {
                        val sourceFilter = filter.takeIf { it.startsWith("source:") }?.removePrefix("source:")
                        val folderFilter = filter.takeIf { it.startsWith("folder:") }?.removePrefix("folder:")
                        val visibleSources = when {
                            filter == "unfiled" -> library.sources.filter { it.folder == null }
                            sourceFilter != null -> listOfNotNull(sources[sourceFilter])
                            folderFilter != null -> library.sources.filter { it.folder == folderFilter }
                            else -> library.sources
                        }.mapTo(HashSet()) { it.url }
                        val today = if (filter == "daily") todayPublicationTimes() else null
                        val filtered = library.stories.filter { story ->
                            story.source in visibleSources &&
                                (filter != "unread" || !story.read) &&
                                (today == null || story.date in today)
                        }
                        val saved = library.stories.filter { it.saved }
                        key(tab, filter.takeIf { tab == Destination.Feed }) {
                            PullToRefreshBox(
                                isRefreshing = refreshing && tab == Destination.Feed,
                                onRefresh = { if (tab == Destination.Feed) refresh() },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                LazyColumn(
                                    Modifier.fillMaxSize(),
                                    contentPadding = tabContentPadding,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    item {
                                        val heading = when (tab) {
                                            Destination.Feed -> when (filter) {
                                                "daily" -> "デイリーアップデート"
                                                "unread" -> "未読"
                                                "unfiled" -> "未分類"
                                                else -> sources[sourceFilter]?.title ?: folderFilter ?: "マイフィード"
                                            }
                                            Destination.Explore -> "見つける"
                                            Destination.Saved -> "あとで読む"
                                        }
                                        val subtitle = when (tab) {
                                            Destination.Feed -> "${visibleSources.size} 件の購読  ·  ${filtered.count { !it.read }} 件の未読"
                                            Destination.Explore -> "興味のある配信元を見つけよう"
                                            Destination.Saved -> "${saved.size} 件の記事"
                                        }
                                        val date = if (tab == Destination.Feed) {
                                            DateFormat.getDateInstance(DateFormat.LONG, Locale.JAPAN).format(Date())
                                        } else null
                                        TabHeading(heading, subtitle, date)
                                    }
                                    when (tab) {
                                        Destination.Feed -> {
                                            val folderSources = library.sources.filter { it.folder == currentFolder }
                                            if (currentFolder != null && folderSources.isNotEmpty()) {
                                                item {
                                                    Row(Modifier.horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        folderSources.forEach { source ->
                                                            AssistChip(
                                                                onClick = {
                                                                    sourceParentFolder = currentFolder
                                                                    filter = "source:${source.url}"
                                                                },
                                                                label = {
                                                                    Text(source.title, Modifier.widthIn(max = 220.dp),
                                                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                },
                                                                leadingIcon = { Icon(FiidoIcons.Newspaper, null, Modifier.size(16.dp)) }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (filter == "all") {
                                                items(dueReminders, key = { "reminder:${it.id}" }) { reminder ->
                                                    ReminderCard(reminder) {
                                                        commit(library.copy(reminders = library.reminders - reminder))
                                                    }
                                                }
                                            }
                                            if (library.sources.isEmpty() && filter == "all") {
                                                item { Welcome { tab = Destination.Explore } }
                                                item { RecommendationsHeading() }
                                                items(recommendations.take(3), key = { it.url }) { source ->
                                                    SourceCard(source, source.url in sources, adding) { subscribe(source.url, source.folder) }
                                                }
                                            } else {
                                                if (filtered.isEmpty()) item {
                                                    if (visibleSources.isEmpty() && folderFilter != null) {
                                                        EmptyCard(FiidoIcons.Folder, "このフォルダに購読はありません",
                                                            "右上のフォルダ設定から購読先を選べます。")
                                                    } else if (filter == "daily") {
                                                        EmptyCard(FiidoIcons.Calendar, "今日の記事はまだありません",
                                                            "下に引いてフィードを更新できます。")
                                                    } else {
                                                        EmptyCard(FiidoIcons.Inbox, "表示できる記事がありません",
                                                            "下に引いてフィードを更新できます。")
                                                    }
                                                }
                                                items(filtered, key = { it.id }) { story ->
                                                    StoryCard(story, sources[story.source]?.title,
                                                        { open(story) }, { updateStory(story.id) { it.copy(saved = !it.saved) } })
                                                }
                                            }
                                        }
                                        Destination.Explore -> {
                                            item { Welcome("サイトを購読", "RSS・Atom、サイト、YouTubeチャンネルのURLを追加できます。", "URLを入力") {
                                                addError = null
                                                showAdd = true
                                            } }
                                            item { RecommendationsHeading() }
                                            items(recommendations, key = { it.url }) { source ->
                                                SourceCard(source, source.url in sources, adding) { subscribe(source.url, source.folder) }
                                            }
                                        }
                                        Destination.Saved -> {
                                            if (saved.isEmpty()) item {
                                                EmptyCard(FiidoIcons.BookmarkBorder, "保存した記事はありません",
                                                    "記事のしおりを押すと、ここから読み返せます。")
                                            }
                                            items(saved, key = { it.id }) { story ->
                                                StoryCard(story, sources[story.source]?.title,
                                                    { open(story) }, { updateStory(story.id) { it.copy(saved = !it.saved) } })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showReminders) {
        RemindersDialog(
            reminders = library.reminders,
            onDismiss = { showReminders = false },
            onAdd = { commit(library.copy(reminders = library.reminders + it)) },
            onRemove = { commit(library.copy(reminders = library.reminders - it)) }
        )
    }
    if (showAdd) {
        AddDialog(library.folders, adding, addError, { if (!adding) showAdd = false }, ::subscribe)
    }
    val membershipFolder = editingMembership
    val sourceToUnsubscribe = unsubscribingSource?.let(sources::get)
    when {
        membershipFolder != null -> {
            FolderMembershipSheet(
                folder = membershipFolder,
                sources = library.sources,
                onDismiss = { editingMembership = null },
                onSave = { selectedUrls ->
                    val next = library.copy(sources = library.sources.map { source ->
                        when {
                            source.url in selectedUrls -> source.copy(folder = membershipFolder)
                            source.folder == membershipFolder -> source.copy(folder = null)
                            else -> source
                        }
                    })
                    commit(next)
                },
                onRename = {
                    editingMembership = null
                    editingFolder = membershipFolder
                    showFolderEditor = true
                },
                onDelete = {
                    editingMembership = null
                    deletingFolder = membershipFolder
                }
            )
        }
        sourceToUnsubscribe != null -> {
            AlertDialog(
                onDismissRequest = { unsubscribingSource = null },
                title = { Text("購読を解除") },
                text = { Text("「${sourceToUnsubscribe.title}」の購読を解除しますか？") },
                confirmButton = {
                    TextButton(onClick = {
                        val next = library.copy(
                            sources = library.sources.filterNot { it.url == sourceToUnsubscribe.url },
                            stories = library.stories.filter { it.source != sourceToUnsubscribe.url || it.saved }
                        )
                        if (commit(next)) {
                            unsubscribingSource = null
                            filter = sourceParentFolder?.let { "folder:$it" } ?: "overview"
                            sourceParentFolder = null
                            if (filter == "overview") returnToOverview = false
                        }
                    }) { Text("購読を解除") }
                },
                dismissButton = { TextButton(onClick = { unsubscribingSource = null }) { Text("キャンセル") } }
            )
        }
        showFolderEditor -> {
            val previous = editingFolder
            var name by rememberSaveable(previous) { mutableStateOf(previous.orEmpty()) }
            val newName = name.trim()
            val duplicate = newName != previous && newName in library.folders
            AlertDialog(
                onDismissRequest = { showFolderEditor = false },
                title = { Text(if (previous == null) "フォルダを作成" else "フォルダ名を変更") },
                text = {
                    OutlinedTextField(name, { name = it }, label = { Text("フォルダ名") },
                        singleLine = true, isError = duplicate,
                        supportingText = if (duplicate) { { Text("同じ名前のフォルダがあります") } } else null)
                },
                confirmButton = {
                    TextButton(enabled = newName.isNotBlank() && !duplicate, onClick = {
                        val next = if (previous == null) library.withFolder(newName)
                        else library.renameFolder(previous, newName)
                        if (commit(next)) {
                            if (previous != null && filter == "folder:$previous") filter = "folder:$newName"
                            showFolderEditor = false
                        }
                    }) { Text(if (previous == null) "作成" else "保存") }
                },
                dismissButton = { TextButton(onClick = { showFolderEditor = false }) { Text("キャンセル") } }
            )
        }
        deletingFolder != null -> {
            val name = checkNotNull(deletingFolder)
            AlertDialog(
                onDismissRequest = { deletingFolder = null },
                title = { Text("フォルダを削除") },
                text = { Text("「$name」にある購読は未分類に移動します。") },
                confirmButton = {
                    TextButton(onClick = {
                        if (commit(library.deleteFolder(name))) {
                            if (filter == "folder:$name") {
                                filter = "overview"
                                returnToOverview = false
                            }
                            deletingFolder = null
                        }
                    }) { Text("削除") }
                },
                dismissButton = { TextButton(onClick = { deletingFolder = null }) { Text("キャンセル") } }
            )
        }
    }
}

private fun todayPublicationTimes(): LongRange {
    val day = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val start = day.timeInMillis
    day.add(Calendar.DAY_OF_MONTH, 1)
    return start until day.timeInMillis
}

internal val tabContentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 26.dp)

@Composable
internal fun TabHeading(title: String, subtitle: String, eyebrow: String? = null) {
    Column(Modifier.padding(bottom = 5.dp)) {
        eyebrow?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Text(title, style = MaterialTheme.typography.displaySmall, fontSize = 40.sp, lineHeight = 49.sp,
            fontWeight = FontWeight.Black, letterSpacing = (-1.4).sp)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecommendationsHeading() {
    Text("おすすめの配信元", Modifier.padding(top = 10.dp, bottom = 1.dp),
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun Welcome(
    title: String = "好きなものを、\nひとつの場所に。",
    caption: String = "気になるサイトを購読して、あなただけのフィードを作ろう。",
    action: String = "フィードを見つける",
    onClick: () -> Unit
) {
    Surface(shape = RoundedCornerShape(34.dp, 34.dp, 34.dp, 12.dp),
        color = MaterialTheme.colorScheme.primaryContainer) {
        Box(Modifier.fillMaxWidth()) {
            PaperIllustration(Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 6.dp).size(111.dp))
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Text(title, Modifier.fillMaxWidth(.72f), fontSize = 25.sp, fontWeight = FontWeight.Black,
                    lineHeight = 33.sp)
                Spacer(Modifier.height(10.dp))
                Text(caption, Modifier.fillMaxWidth(.68f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(13.dp))
                Button(onClick = onClick) {
                    Text(action)
                    Spacer(Modifier.width(5.dp))
                    Icon(FiidoIcons.ArrowForward, null, Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun PaperIllustration(modifier: Modifier) {
    Canvas(modifier) {
        val d = size.width
        drawCircle(Color(0xFFF5BB91), radius = d * .4f, center = Offset(d * .53f, d * .54f))
        rotate(16f, Offset(d * .52f, d * .51f)) {
            drawRoundRect(Color(0xFF9A78EA), Offset(d * .28f, d * .27f),
                Size(d * .53f, d * .61f), CornerRadius(d * .1f))
        }
        rotate(-13f, Offset(d * .44f, d * .43f)) {
            drawRoundRect(Color(0xFF5842AA), Offset(d * .18f, d * .15f),
                Size(d * .55f, d * .61f), CornerRadius(d * .1f))
            drawRoundRect(Color(0xFFE6DEFF), Offset(d * .29f, d * .29f),
                Size(d * .32f, d * .16f), CornerRadius(d * .035f))
            repeat(2) { index ->
                drawRoundRect(Color(0xFFE6DEFF), Offset(d * .29f, d * (.52f + .08f * index)),
                    Size(d * (.31f - .08f * index), d * .035f), CornerRadius(d * .018f))
            }
        }
        drawCircle(Color(0xFFFFF3CE), d * .047f, Offset(d * .88f, d * .19f))
        drawCircle(Color(0xFF5E42AC), d * .033f, Offset(d * .13f, d * .83f))
    }
}

@Composable
private fun SourceCard(source: Source, subscribed: Boolean, adding: Boolean, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(25.dp), color = palette.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val accent = when (source.folder) {
                "ニュース" -> palette.tertiaryContainer
                "テクノロジー" -> palette.primaryContainer
                else -> palette.secondaryContainer
            }
            Surface(shape = RoundedCornerShape(16.dp), color = accent) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(when (source.folder) {
                        "ニュース" -> FiidoIcons.Newspaper
                        "サイエンス" -> FiidoIcons.Public
                        else -> FiidoIcons.Code
                    }, null, Modifier.size(22.dp))
                }
            }
            Column(Modifier.padding(start = 11.dp, end = 5.dp).weight(1f)) {
                Text(source.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(source.folder ?: "未分類", style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            }
            FilledTonalIconButton(onClick = onClick, enabled = !subscribed && !adding) {
                Icon(if (subscribed) FiidoIcons.Check else FiidoIcons.Add,
                    if (subscribed) "購読済み" else "${source.title} を購読")
            }
        }
    }
}

@Composable
private fun StoryCard(story: Story, title: String?, open: () -> Unit, toggleSaved: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val color by animateColorAsState(if (story.read) palette.surfaceContainer else palette.secondaryContainer, label = "既読")
    Surface(onClick = open, shape = RoundedCornerShape(26.dp, 26.dp, 26.dp, 10.dp), color = color) {
        Row(Modifier.fillMaxWidth().padding(start = 17.dp, top = 14.dp, bottom = 14.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val date = if (story.date > 0) DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.JAPAN).format(Date(story.date)) else ""
                Text(listOfNotNull(title, date.takeIf { it.isNotEmpty() }).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium, color = palette.primary, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(story.title, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (story.read) FontWeight.Medium else FontWeight.Bold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            BookmarkButton(story.saved, toggleSaved)
        }
    }
}

@Composable
private fun BookmarkButton(saved: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(if (saved) FiidoIcons.Bookmark else FiidoIcons.BookmarkBorder,
            if (saved) "保存を解除" else "記事を保存")
    }
}

@Composable
internal fun EmptyCard(icon: ImageVector, title: String, caption: String) {
    Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { Icon(icon, null) }
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(caption, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Reader(story: Story, source: String?, back: () -> Unit, save: () -> Unit, share: (String) -> Unit) {
    val uri = LocalUriHandler.current
    var fontSize by rememberSaveable { mutableIntStateOf(17) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("リーダー") },
                navigationIcon = { IconButton(onClick = back) { Icon(FiidoIcons.ArrowBack, "戻る") } },
                actions = {
                    IconButton(onClick = { fontSize = if (fontSize == 23) 17 else fontSize + 3 }) {
                        Icon(FiidoIcons.FormatSize, "文字サイズを変更")
                    }
                    BookmarkButton(story.saved, save)
                    IconButton(onClick = { share(story.link) }, enabled = story.link.isNotBlank()) {
                        Icon(FiidoIcons.Share, "共有")
                    }
                }
            )
        }
    ) { insets ->
        BoxWithConstraints(Modifier.padding(insets).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.width(minOf(maxWidth, 670.dp)).verticalScroll(rememberScrollState()).padding(24.dp)) {
                source?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                Text(story.title, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold)
                if (story.date > 0) {
                    Text(DateFormat.getDateInstance(DateFormat.LONG, Locale.JAPAN).format(Date(story.date)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(Modifier.padding(vertical = 20.dp))
                Text(story.body.ifBlank { "このフィードには記事本文が含まれていません。" },
                    fontSize = fontSize.sp, lineHeight = (fontSize * 1.65f).sp)
                if (story.link.isNotBlank()) {
                    FilledTonalButton(onClick = {
                        try {
                            uri.openUri(story.link)
                        } catch (_: IllegalArgumentException) {
                            scope.launch { snackbar.showSnackbar("リンクを開けませんでした") }
                        }
                    }, modifier = Modifier.padding(top = 20.dp)) {
                        Icon(FiidoIcons.OpenInNew, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (story.source.startsWith("https://www.youtube.com/feeds/")) "YouTubeで開く" else "元の記事を開く")
                    }
                }
            }
        }
    }
}

@Composable
private fun AddDialog(
    folders: List<String>, adding: Boolean, error: String?, dismiss: () -> Unit, add: (String, String?) -> Unit
) {
    var url by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("フィードを追加") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(url, { url = it }, label = { Text("サイト・フィード・YouTube") },
                    placeholder = { Text("https://example.com/feed") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    enabled = !adding, singleLine = true, isError = error != null,
                    supportingText = { Text(error ?: "YouTubeはチャンネルのURLを入力") })
                FolderPicker(folders, folder, { folder = it }, enabled = !adding)
                if (adding) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = { add(url, folder) }, enabled = !adding && url.isNotBlank()) {
                Text("購読する")
            }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !adding) { Text("キャンセル") } }
    )
}


@Composable
private fun FolderPicker(folders: List<String>, selected: String?, select: (String?) -> Unit, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Icon(FiidoIcons.Folder, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("フォルダ：${selected ?: "未分類"}", Modifier.weight(1f))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            (listOf<String?>(null) + folders).forEach { folder ->
                DropdownMenuItem(
                    text = { Text(folder ?: "未分類") },
                    onClick = { select(folder); expanded = false },
                    trailingIcon = if (selected == folder) { { Icon(FiidoIcons.Check, "選択中") } } else null
                )
            }
        }
    }
}
