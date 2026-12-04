package com.yamato3010.fiido

import android.content.Intent
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.SystemClock
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yamato3010.fiido.ui.theme.FiidoTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
                OnboardingGate { showIntroduction ->
                    Fiido(storage, onShowIntroduction = showIntroduction) { link ->
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, link)
                        }, "記事を共有"))
                    }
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

private data class HomeRoute(val tab: Destination, val filter: String) {
    val stateKey: String get() = "${tab.name}:$filter"
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun Fiido(storage: FeedStorage, onShowIntroduction: () -> Unit = {}, share: (String) -> Unit) {
    var library by remember(storage) { mutableStateOf(Library()) }
    var loaded by remember(storage) { mutableStateOf(false) }
    var persistedLibrary by remember(storage) { mutableStateOf<Library?>(null) }
    val saveMutex = remember(storage) { Mutex() }
    var tab by rememberSaveable { mutableStateOf(Destination.Feed) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var returnToOverview by rememberSaveable { mutableStateOf(false) }
    var showReminders by rememberSaveable { mutableStateOf(false) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var sourceParentFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var editingMembership by rememberSaveable { mutableStateOf<String?>(null) }
    var unsubscribingSource by rememberSaveable { mutableStateOf<String?>(null) }
    var showFolderEditor by rememberSaveable { mutableStateOf(false) }
    var editingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    val refreshing = refreshJob != null
    var adding by remember { mutableStateOf(false) }
    var addError by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importError by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val homeState = rememberSaveableStateHolder()
    val sources = library.sources.associateBy { it.url }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val dueReminders = rememberDueReminders(library.reminders)
    val appUpdates = rememberAppUpdateState()
    LaunchedEffect(appUpdates) { appUpdates.check(automatic = true) }
    if (appUpdates.showPrompt) {
        AlertDialog(
            onDismissRequest = { appUpdates.showPrompt = false },
            title = { Text("fiidoの更新があります") },
            text = { Text("バージョン ${appUpdates.update?.versionName} をインストールできます。") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        appUpdates.showPrompt = false
                        showSettings = true
                    }) { Text("更新画面を開く") }
                    TextButton(onClick = appUpdates::skipVersion) { Text("このバージョンをスキップ") }
                    TextButton(onClick = { appUpdates.showPrompt = false }) { Text("あとで") }
                }
            }
        )
    }

    suspend fun commit(transform: (Library) -> Library): Boolean = saveMutex.withLock {
        val next = transform(library)
        if (next == persistedLibrary) return@withLock true
        val widgetChanged = next.sources != persistedLibrary?.sources || next.stories != persistedLibrary?.stories
        // Finish an accepted atomic write even if the screen is disposed during IO.
        withContext(NonCancellable) {
            try {
                withContext(Dispatchers.IO) { storage.save(next) }
                library = next
                persistedLibrary = next
                if (widgetChanged) FeedWidgetProvider.refresh(context)
                true
            } catch (_: java.io.IOException) {
                scope.launch { snackbar.showSnackbar("端末への保存に失敗しました") }
                false
            }
        }
    }

    fun updateStory(id: String, transform: (Story) -> Story) {
        scope.launch {
            commit { current ->
                current.copy(stories = current.stories.map { if (it.id == id) transform(it) else it })
            }
        }
    }

    fun merge(current: Library, updates: List<Story>): List<Story> {
        val old = current.stories.associateBy { it.id }
        return (updates.map { story ->
            old[story.id]?.let { story.copy(read = it.read, saved = it.saved) } ?: story
        } + current.stories).distinctBy { it.id }.sortedByDescending { it.date }
            .groupBy { it.source }.values.flatMap { stories ->
                (stories.filter { it.saved } + stories.take(150)).distinctBy { it.id }
            }.sortedByDescending { it.date }
    }

    var readerReturnBounds by remember { mutableStateOf<Rect?>(null) }
    var homeOrigin by remember { mutableStateOf(Offset.Zero) }

    fun open(story: Story, bounds: Rect?) {
        readerReturnBounds = bounds?.takeUnless { it.isEmpty }?.translate(-homeOrigin)
        if (!story.read) updateStory(story.id) { it.copy(read = true) }
        selectedId = story.id
    }

    fun subscribe(url: String, folder: String?) {
        if (adding) return
        adding = true
        addError = null
        scope.launch {
            try {
                val update = FeedClient.fetchUpdate(Source("", url, folder))
                val source = update.source
                val stories = update.stories.orEmpty()
                if (library.sources.any { it.url == source.url }) {
                    addError = "このフィードは購読済みです"
                } else if (commit { current ->
                    if (current.sources.any { it.url == source.url }) current else
                        current.withFolder(folder).copy(sources = current.sources + source,
                            stories = merge(current, stories), feedSync = current.feedSync + (source.url to update.sync))
                }) {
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

    fun refresh(imported: List<Source>? = null, automatic: Boolean = false) {
        val previous = refreshJob
        if (imported == null && previous != null) return
        val snapshot = imported ?: library.sources
        if (snapshot.isEmpty()) return
        refreshJob = scope.launch {
            try {
                previous?.join()
                val now = System.currentTimeMillis()
                val states = library.feedSync
                val pending = snapshot.filter { !automatic || states[it.url]?.isRecent(now) != true }
                val permits = Semaphore(4)
                val failures = coroutineScope {
                    pending.map { source ->
                        async {
                            permits.withPermit {
                                try {
                                    val update = FeedClient.fetchUpdate(source, states[source.url])
                                    val received = update.stories?.map {
                                        it.copy(id = source.url + it.id.removePrefix(it.source), source = source.url)
                                    }
                                    // Apply completed feeds immediately; build from the latest state so
                                    // concurrent read/bookmark/folder edits are never overwritten.
                                    saveMutex.withLock {
                                        val current = library
                                        if (current.sources.any { it.url == source.url }) {
                                            library = current.copy(
                                                stories = received?.let { merge(current, it) } ?: current.stories,
                                                feedSync = current.feedSync + (source.url to update.sync)
                                            )
                                        }
                                    }
                                    null
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    source.url
                                }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                val count = failures.count { url -> library.sources.any { it.url == url } }
                if (count > 0) launch { snackbar.showSnackbar("${count}件のフィードを更新できませんでした") }
            } finally {
                // Show each completed feed immediately, but persist the accumulated
                // results together rather than rewriting all bodies per response.
                withContext(NonCancellable) { commit { it } }
                if (refreshJob == coroutineContext[Job]) refreshJob = null
            }
        }
    }

    val opmlPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !importing) {
            importing = true
            importError = null
            scope.launch {
                try {
                    val import = withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openInputStream(uri)).use(::readOpml)
                    }
                    val known = library.sources.mapTo(HashSet()) { it.url }
                    val newSources = import.sources.filter { known.add(it.url) }
                    val duplicates = import.sources.size - newSources.size
                    if (import.sources.isEmpty()) {
                        importError = "OPMLに有効な購読先がありません"
                    } else {
                        if (newSources.isEmpty() || commit { current ->
                            current.copy(
                                sources = (current.sources + newSources).distinctBy { it.url },
                                folders = (current.folders + newSources.mapNotNull { it.folder }).distinct()
                            )
                        }) {
                            val message = buildString {
                                append("${newSources.size}件のフィードをインポートしました")
                                if (duplicates > 0) append("（重複${duplicates}件をスキップ）")
                                if (import.invalid > 0) append("（無効なURL ${import.invalid}件をスキップ）")
                            }
                            launch { snackbar.showSnackbar(message) }
                            refresh(newSources)
                        } else {
                            importError = "インポートした購読を保存できませんでした"
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    importError = "OPMLファイルを読み込めませんでした"
                } finally {
                    importing = false
                }
            }
        }
    }

    LaunchedEffect(storage) {
        library = withContext(Dispatchers.IO) { storage.load() }
        persistedLibrary = library
        loaded = true
        refresh(automatic = true)
    }
    if (!loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    fun closeSettings() {
        showSettings = false
        importError = null
    }

    val selected = library.stories.firstOrNull { it.id == selectedId }
    if (selected == null) ReaderSystemBars(MaterialTheme.colorScheme)
    val currentRoute = HomeRoute(tab, if (tab == Destination.Feed) filter else "")
    val hierarchyBack = sourceParentFolder?.let { HomeRoute(Destination.Feed, "folder:$it") }
        ?: if (returnToOverview) HomeRoute(Destination.Feed, "overview") else null
    val backProgress = remember { Animatable(0f) }
    var swipeDirection by remember { mutableFloatStateOf(1f) }
    var backAnimation by remember { mutableStateOf<Job?>(null) }
    var finishingBack by remember { mutableStateOf(false) }
    PredictiveBackHandler(
        enabled = (showSettings || selected != null || hierarchyBack != null) &&
            drawerState.targetValue == DrawerValue.Closed
    ) { events ->
        if (finishingBack) {
            events.collect {}
            return@PredictiveBackHandler
        }
        backAnimation?.cancel()
        val returningToArticle = !showSettings && selected != null && readerReturnBounds != null
        val velocity = VelocityTracker()
        var receivedProgress = false
        try {
            events.collect { event ->
                receivedProgress = true
                swipeDirection = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                val progress = if (returningToArticle) event.progress * 0.35f else event.progress
                velocity.addPosition(SystemClock.uptimeMillis(), Offset(progress, 0f))
                backProgress.snapTo(progress)
            }
        } catch (cancelled: CancellationException) {
            backAnimation = scope.launch { backProgress.animateTo(0f, spring()) }
            throw cancelled
        }
        finishingBack = true
        // The gesture callback can be cancelled by a subsequent system back event.
        backAnimation = scope.launch {
            try {
                if (receivedProgress && backProgress.value > 0f) {
                    if (returningToArticle) {
                        velocity.addPosition(SystemClock.uptimeMillis(), Offset(backProgress.value, 0f))
                        backProgress.animateTo(
                            1f, spring(dampingRatio = 1f, stiffness = 450f),
                            initialVelocity = velocity.calculateVelocity().x.coerceIn(-2f, 4f)
                        )
                    } else {
                        backProgress.animateTo(2f, tween(durationMillis = 240, easing = LinearOutSlowInEasing))
                    }
                }
                backProgress.snapTo(0f)
                if (showSettings) {
                    closeSettings()
                } else if (selected != null) {
                    selectedId = null
                } else if (hierarchyBack != null) {
                    tab = hierarchyBack.tab
                    filter = hierarchyBack.filter
                    if (sourceParentFolder != null) sourceParentFolder = null else returnToOverview = false
                }
            } finally {
                finishingBack = false
            }
        }
    }

    val home: @Composable (HomeRoute, Boolean) -> Unit = { route, isPreview ->
        val (screenTab, screenFilter) = route
        val showingOverview = screenTab == Destination.Feed && screenFilter == "overview"
        val bottomBar: @Composable () -> Unit = {
            Box(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                NavigationBar(
                    modifier = Modifier.widthIn(max = 656.dp)
                        .shadow(6.dp, MaterialTheme.shapes.extraLarge)
                        .clip(MaterialTheme.shapes.extraLarge),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    windowInsets = WindowInsets(0, 0, 0, 0)
                ) {
                    Destination.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = screenTab == destination && !showingOverview,
                            onClick = {
                                if (screenTab != destination || showingOverview) {
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                                returnToOverview = false
                                sourceParentFolder = null
                                if (destination == Destination.Feed) filter = "all"
                                tab = destination
                            },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary, selectedIconColor = MaterialTheme.colorScheme.onPrimary),
                            label = { Text(destination.title) }
                        )
                        if (destination == Destination.Feed) {
                            NavigationBarItem(
                                selected = showingOverview,
                                onClick = {
                                    if (!showingOverview) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    returnToOverview = false
                                    sourceParentFolder = null
                                    filter = "overview"
                                    tab = Destination.Feed
                                },
                                icon = { Icon(FiidoIcons.Folder, contentDescription = null) },
                                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary, selectedIconColor = MaterialTheme.colorScheme.onPrimary),
                                label = { Text("すべて") }
                            )
                        }
                    }
                }
            }
        }

        val currentFolder = screenFilter.removePrefix("folder:").takeIf { screenFilter.startsWith("folder:") && it in library.folders }
        val currentSource = screenFilter.takeIf { it.startsWith("source:") }?.removePrefix("source:")?.let(sources::get)
        val homeContent: @Composable (PaddingValues) -> Unit = { insets ->
            val direction = LocalLayoutDirection.current
            val viewportPadding = PaddingValues(
                start = insets.calculateStartPadding(direction),
                top = insets.calculateTopPadding(),
                end = insets.calculateEndPadding(direction)
            )
            val tabContentPadding = PaddingValues(
                start = 22.dp,
                end = 22.dp,
                top = 12.dp,
                bottom = insets.calculateBottomPadding() + 18.dp
            )
            BoxWithConstraints(
                Modifier.padding(viewportPadding).consumeWindowInsets(viewportPadding).fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                val width = minOf(maxWidth, 680.dp)
                Column(Modifier.width(width).fillMaxHeight()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(FiidoIcons.Menu, "サイドメニューを開く")
                        }
                        Text("fiido", Modifier.padding(start = 9.dp).weight(1f),
                            style = MaterialTheme.typography.headlineSmall, letterSpacing = (-1).sp)
                        if (screenTab == Destination.Feed) {
                            FilledTonalIconButton(onClick = { showReminders = true }) {
                                Icon(FiidoIcons.Reminder, "リマインダー")
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        when {
                            screenTab == Destination.Feed && currentFolder != null -> {
                                FilledIconButton(onClick = { editingMembership = currentFolder }) {
                                    Icon(FiidoIcons.Settings, "フォルダ設定")
                                }
                            }
                            screenTab == Destination.Feed && currentSource != null -> {
                                FilledIconButton(onClick = { unsubscribingSource = currentSource.url }) {
                                    Icon(FiidoIcons.Settings, "購読設定")
                                }
                            }
                            else -> FilledIconButton(onClick = { addError = null; showAdd = true }) {
                                Icon(FiidoIcons.Add, "フィードを追加")
                            }
                        }
                    }
                    if (adding && !showAdd) {
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 22.dp))
                    }
                    if (showingOverview) {
                        FeedOverview(
                            library,
                            contentPadding = tabContentPadding,
                            onCreateFolder = { editingFolder = null; showFolderEditor = true },
                            onFeed = { filter = it; returnToOverview = true },
                            onExplore = { tab = Destination.Explore; returnToOverview = true },
                            onSaved = { tab = Destination.Saved; returnToOverview = true }
                        )
                    } else {
                        val sourceFilter = screenFilter.takeIf { it.startsWith("source:") }?.removePrefix("source:")
                        val folderFilter = screenFilter.takeIf { it.startsWith("folder:") }?.removePrefix("folder:")
                        val visibleSources = when {
                            screenFilter == "unfiled" -> library.sources.filter { it.folder == null }
                            sourceFilter != null -> listOfNotNull(sources[sourceFilter])
                            folderFilter != null -> library.sources.filter { it.folder == folderFilter }
                            else -> library.sources
                        }.mapTo(HashSet()) { it.url }
                        val today = if (screenFilter == "daily") todayPublicationTimes() else null
                        val filtered = library.stories.filter { story ->
                            story.source in visibleSources &&
                                (screenFilter != "unread" || !story.read) &&
                                (today == null || story.date in today)
                        }
                        val saved = library.stories.filter { it.saved }
                        val useFeedCards = screenTab == Destination.Feed &&
                            (screenFilter == "all" || screenFilter == "unfiled" || folderFilter != null)
                        val feedCards = remember(filtered, useFeedCards) {
                            if (useFeedCards) groupFeedStories(filtered) else emptyList()
                        }
                        val pullState = rememberPullToRefreshState()
                        val isFeedRefreshing = refreshing && screenTab == Destination.Feed
                        PullRefreshHaptics(pullState,
                            enabled = screenTab == Destination.Feed && library.sources.isNotEmpty(),
                            refreshing = isFeedRefreshing)
                        PullToRefreshBox(
                            isRefreshing = isFeedRefreshing,
                            onRefresh = { refresh() },
                            enabled = screenTab == Destination.Feed && library.sources.isNotEmpty(),
                            modifier = Modifier.fillMaxSize(),
                            state = pullState,
                            indicator = {
                                PullToRefreshDefaults.LoadingIndicator(
                                    state = pullState,
                                    isRefreshing = isFeedRefreshing,
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                            }
                        ) {
                            LazyColumn(
                                Modifier.fillMaxSize(),
                                contentPadding = tabContentPadding,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item {
                                    val heading = when (screenTab) {
                                        Destination.Feed -> when (screenFilter) {
                                            "daily" -> "デイリーアップデート"
                                            "unread" -> "未読"
                                            "unfiled" -> "未分類"
                                            else -> sources[sourceFilter]?.title ?: folderFilter ?: "マイフィード"
                                        }
                                        Destination.Explore -> "見つける"
                                        Destination.Saved -> "あとで読む"
                                    }
                                    val subtitle = when (screenTab) {
                                        Destination.Feed -> "${visibleSources.size} 件の購読  ·  ${filtered.count { !it.read }} 件の未読"
                                        Destination.Explore -> "興味のある配信元を見つけよう"
                                        Destination.Saved -> "${saved.size} 件の記事"
                                    }
                                    val date = if (screenTab == Destination.Feed) {
                                        DateFormat.getDateInstance(DateFormat.LONG, Locale.JAPAN).format(Date())
                                    } else null
                                    val headingIcon = when (screenTab) {
                                        Destination.Feed -> when (screenFilter) {
                                            "daily" -> FiidoIcons.Calendar
                                            "unread" -> FiidoIcons.Inbox
                                            else -> if (folderFilter != null || screenFilter == "unfiled") {
                                                FiidoIcons.Folder
                                            } else if (sourceFilter != null) {
                                                FiidoIcons.Newspaper
                                            } else {
                                                screenTab.icon
                                            }
                                        }
                                        else -> screenTab.icon
                                    }
                                    val palette = MaterialTheme.colorScheme
                                    TabHeading(
                                        heading, subtitle, headingIcon, date,
                                        containerColor = when (screenTab) {
                                            Destination.Feed -> palette.primaryContainer
                                            Destination.Explore -> palette.tertiaryContainer
                                            Destination.Saved -> palette.secondaryContainer
                                        }
                                    )
                                }
                                when (screenTab) {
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
                                        if (screenFilter == "all") {
                                            items(dueReminders, key = { "reminder:${it.id}" }) { reminder ->
                                                ReminderCard(reminder) {
                                                    scope.launch { commit { it.copy(reminders = it.reminders - reminder) } }
                                                }
                                            }
                                        }
                                        if (library.sources.isEmpty() && screenFilter == "all") {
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
                                                } else if (screenFilter == "daily") {
                                                    EmptyCard(FiidoIcons.Calendar, "今日の記事はまだありません",
                                                        "下に引いてフィードを更新できます。")
                                                } else {
                                                    EmptyCard(FiidoIcons.Inbox, "表示できる記事がありません",
                                                        "下に引いてフィードを更新できます。")
                                                }
                                            }
                                            if (useFeedCards) {
                                                items(feedCards, key = { it.first().id }) { stories ->
                                                    FeedStoryCard(stories, sources[stories.first().source]?.title, ::open) { story ->
                                                        updateStory(story.id) { it.copy(saved = !it.saved) }
                                                    }
                                                }
                                            } else {
                                                items(filtered, key = { it.id }) { story ->
                                                    StoryCard(story, sources[story.source]?.title,
                                                        { bounds -> open(story, bounds) }, { updateStory(story.id) { it.copy(saved = !it.saved) } })
                                                }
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
                                                { bounds -> open(story, bounds) }, { updateStory(story.id) { it.copy(saved = !it.saved) } })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { if (!isPreview) SnackbarHost(snackbar) },
            bottomBar = bottomBar
        ) { insets ->
            homeState.SaveableStateProvider(route.stateKey) { homeContent(insets) }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !showSettings && selected == null && backProgress.value == 0f,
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
                },
                onSettings = {
                    scope.launch {
                        drawerState.close()
                        showSettings = true
                    }
                }
            )
        }
    ) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
                .onGloballyPositioned { homeOrigin = it.positionInRoot() }
        ) {
            val previewing by remember { derivedStateOf { backProgress.value > 0f } }
            val previewRoute = if (previewing && !showSettings && selected == null) hierarchyBack else null
            val homeRoutes = when {
                (showSettings || selected != null) && !previewing -> emptyList()
                previewRoute != null && previewRoute != currentRoute -> listOf(previewRoute, currentRoute)
                else -> listOf(currentRoute)
            }
            homeRoutes.forEach { route ->
                // Keep the current bar composed while the route-specific content changes.
                key(route.takeIf { it != currentRoute }) {
                    val isPreview = route != currentRoute || showSettings || selected != null
                    val modifier = when {
                        isPreview -> Modifier.clearAndSetSemantics {}.blockPointerInput()
                        previewing -> Modifier.predictiveBackLayer(backProgress.value, swipeDirection)
                        else -> Modifier
                    }
                    Box(Modifier.fillMaxSize().then(modifier)) {
                        home(route, isPreview)
                    }
                }
            }
            if (showSettings) {
                Box(Modifier.fillMaxSize().predictiveBackLayer(backProgress.value, swipeDirection)) {
                    SettingsScreen(
                        snackbar = snackbar,
                        importing = importing,
                        updateState = appUpdates,
                        error = importError,
                        onBack = ::closeSettings,
                        onShowIntroduction = onShowIntroduction,
                        onImport = {
                            // Document providers can report OPML files as generic binary files.
                            opmlPicker.launch(arrayOf("*/*"))
                        }
                    )
                }
            } else if (selected != null) {
                val returnLayer = readerReturnBounds?.let { Modifier.readerReturnLayer({ backProgress.value }, it) }
                    ?: Modifier.predictiveBackLayer(backProgress.value, swipeDirection)
                Box(Modifier.fillMaxSize().then(returnLayer)) {
                    key(selected.id, selected.link) {
                        Reader(selected, sources[selected.source]?.title, { selectedId = null },
                            { updateStory(selected.id) { it.copy(saved = !it.saved) } }, share)
                    }
                }
            }
            if (finishingBack) Box(Modifier.matchParentSize().blockPointerInput())
        }
    }
    if (showSettings || selected != null) return

    if (showReminders) {
        RemindersDialog(
            reminders = library.reminders,
            onDismiss = { showReminders = false },
            onAdd = { reminder -> commit { it.copy(reminders = it.reminders + reminder) } },
            onRemove = { reminder -> scope.launch { commit { it.copy(reminders = it.reminders - reminder) } } }
        )
    }
    if (showAdd) {
        AddDialog(library.folders, adding, addError, { addError = null }, { if (!adding) showAdd = false }, ::subscribe)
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
                    commit { current ->
                        current.copy(sources = current.sources.map { source ->
                            when {
                                source.url in selectedUrls -> source.copy(folder = membershipFolder)
                                source.folder == membershipFolder -> source.copy(folder = null)
                                else -> source
                            }
                        })
                    }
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
                        scope.launch {
                            if (commit { current -> current.copy(
                                sources = current.sources.filterNot { it.url == sourceToUnsubscribe.url },
                                stories = current.stories.filter { it.source != sourceToUnsubscribe.url || it.saved },
                                feedSync = current.feedSync - sourceToUnsubscribe.url
                            ) }) {
                                unsubscribingSource = null
                                filter = sourceParentFolder?.let { "folder:$it" } ?: "overview"
                                sourceParentFolder = null
                                if (filter == "overview") returnToOverview = false
                            }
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
                        scope.launch {
                            if (commit { current ->
                                if (previous == null) current.withFolder(newName)
                                else current.renameFolder(previous, newName)
                            }) {
                                if (previous != null && filter == "folder:$previous") filter = "folder:$newName"
                                showFolderEditor = false
                            }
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
                        scope.launch {
                            if (commit { it.deleteFolder(name) }) {
                                if (filter == "folder:$name") {
                                    filter = "overview"
                                    returnToOverview = false
                                }
                                deletingFolder = null
                            }
                        }
                    }) { Text("削除") }
                },
                dismissButton = { TextButton(onClick = { deletingFolder = null }) { Text("キャンセル") } }
            )
        }
    }
}

private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

private fun Modifier.predictiveBackLayer(progress: Float, direction: Float): Modifier = graphicsLayer {
    val gestureProgress = progress.coerceIn(0f, 1f)
    val exitProgress = (progress - 1f).coerceIn(0f, 1f)
    val scale = 1f - 0.12f * gestureProgress - 0.04f * exitProgress
    scaleX = scale
    scaleY = scale
    translationX = direction * 56.dp.toPx() * progress
    alpha = 1f - exitProgress
    shape = RoundedCornerShape((28 * gestureProgress).dp)
    clip = progress > 0f
}

private fun Modifier.readerReturnLayer(progress: () -> Float, bounds: Rect): Modifier = graphicsLayer {
    val fraction = progress().coerceIn(0f, 1f)
    if (fraction <= 0f || size.isEmpty()) return@graphicsLayer

    val center = Offset(size.width / 2f, size.height / 2f)
    val displacement = bounds.center - center
    val targetScale = maxOf(bounds.width / size.width, bounds.height / size.height).coerceAtMost(1f)
    val scale = 1f + (targetScale - 1f) * fraction

    scaleX = scale
    scaleY = scale
    translationX = displacement.x * fraction
    translationY = displacement.y * fraction
    val fade = ((fraction - 0.65f) / 0.35f).coerceIn(0f, 1f)
    alpha = 1f - fade * fade * (3f - 2f * fade)
    val corner = CornerRadius(24.dp.toPx() * (fraction / 0.35f).coerceAtMost(1f) / scale)
    shape = GenericShape { layerSize, _ ->
        // Crop the shrinking reader to the article's aspect ratio without stretching its contents.
        val width = (layerSize.width + (bounds.width - layerSize.width) * fraction) / scale
        val height = (layerSize.height + (bounds.height - layerSize.height) * fraction) / scale
        val left = (layerSize.width - width) / 2f
        val top = (layerSize.height - height) / 2f
        addRoundRect(RoundRect(Rect(left, top, left + width, top + height), corner))
    }
    clip = true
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

@Composable
internal fun TabHeading(
    title: String,
    subtitle: String,
    icon: ImageVector,
    eyebrow: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer
) {
    val ink = contentColorFor(containerColor)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(12.dp, 38.dp, 12.dp, 38.dp),
        color = containerColor,
        contentColor = ink
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                eyebrow?.let {
                    Text(it, style = MaterialTheme.typography.labelLarge)
                }
                Text(title, style = MaterialTheme.typography.displaySmall)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            FeedStamp(icon, ink, containerColor)
        }
    }
}

@Composable
private fun FeedStamp(icon: ImageVector, ink: Color, paper: Color) {
    val angle = remember(icon) { Animatable(-28f) }
    val motion = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(angle) { angle.animateTo(8f, motion) }
    Box(
        Modifier.size(76.dp).graphicsLayer { rotationZ = angle.value },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2
            repeat(12) { petal ->
                rotate(petal * 30f) {
                    drawCircle(ink, radius * .31f, Offset(center.x, center.y - radius * .69f))
                }
            }
            drawCircle(ink, radius * .81f)
        }
        Icon(icon, null, Modifier.size(32.dp), tint = paper)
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
    val palette = MaterialTheme.colorScheme
    Canvas(modifier) {
        val d = size.width
        drawCircle(palette.tertiaryContainer, radius = d * .4f, center = Offset(d * .53f, d * .54f))
        rotate(16f, Offset(d * .52f, d * .51f)) {
            drawRoundRect(palette.secondary, Offset(d * .28f, d * .27f),
                Size(d * .53f, d * .61f), CornerRadius(d * .1f))
        }
        rotate(-13f, Offset(d * .44f, d * .43f)) {
            drawRoundRect(palette.primary, Offset(d * .18f, d * .15f),
                Size(d * .55f, d * .61f), CornerRadius(d * .1f))
            drawRoundRect(palette.onPrimary, Offset(d * .29f, d * .29f),
                Size(d * .32f, d * .16f), CornerRadius(d * .035f))
            repeat(2) { index ->
                drawRoundRect(palette.onPrimary, Offset(d * .29f, d * (.52f + .08f * index)),
                    Size(d * (.31f - .08f * index), d * .035f), CornerRadius(d * .018f))
            }
        }
        drawCircle(palette.tertiary, d * .047f, Offset(d * .88f, d * .19f))
        drawCircle(palette.primary, d * .033f, Offset(d * .13f, d * .83f))
    }
}

@Composable
private fun SourceCard(source: Source, subscribed: Boolean, adding: Boolean, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = palette.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val accent = when (source.folder) {
                "ニュース" -> palette.tertiaryContainer
                "テクノロジー" -> palette.primaryContainer
                else -> palette.secondaryContainer
            }
            Surface(shape = MaterialTheme.shapes.medium, color = accent) {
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
private fun StoryCard(story: Story, title: String?, open: (Rect?) -> Unit, toggleSaved: () -> Unit) {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val palette = MaterialTheme.colorScheme
    val color by animateColorAsState(
        if (story.read) palette.surfaceContainerLow else palette.secondaryContainer,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "既読"
    )
    val contentColor = if (story.read) palette.onSurface else palette.onSecondaryContainer
    Surface(
        onClick = { open(coordinates?.takeIf { it.isAttached }?.boundsInRoot()) },
        modifier = Modifier.onGloballyPositioned { coordinates = it },
        shape = if (story.read) MaterialTheme.shapes.medium else RoundedCornerShape(28.dp, 28.dp, 28.dp, 12.dp),
        color = color,
        contentColor = contentColor
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 17.dp, top = 14.dp, bottom = 14.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val date = if (story.date > 0) DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.JAPAN).format(Date(story.date)) else ""
                Text(listOfNotNull(title, date.takeIf { it.isNotEmpty() }).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(story.title, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (story.read) FontWeight.Medium else FontWeight.Bold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            story.images.firstOrNull()?.let { image ->
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    modifier = Modifier.padding(horizontal = 8.dp).size(64.dp)
                        .clip(MaterialTheme.shapes.small),
                    contentScale = ContentScale.Crop
                )
            }
            BookmarkButton(story.saved, toggleSaved)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookmarkButton(saved: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val tilt by animateFloatAsState(
        targetValue = if (saved) -10f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "bookmark tilt"
    )
    FilledTonalIconToggleButton(
        checked = saved,
        onCheckedChange = { checked ->
            haptic.toggleFeedback(checked)
            onClick()
        },
        shapes = IconButtonDefaults.toggleableShapes()
    ) {
        Icon(if (saved) FiidoIcons.Bookmark else FiidoIcons.BookmarkBorder,
            if (saved) "保存を解除" else "記事を保存",
            Modifier.graphicsLayer { rotationZ = tilt })
    }
}

@Composable
internal fun EmptyCard(icon: ImageVector, title: String, caption: String) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { Icon(icon, null) }
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(caption, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Reader(story: Story, source: String?, back: () -> Unit, save: () -> Unit, share: (String) -> Unit) {
    val context = LocalContext.current
    val page = remember(story.link) { Uri.parse(story.link).takeIf { it.isWebPage() } }
    val youtube = story.source.startsWith("https://www.youtube.com/feeds/")
    val readerPreferences = remember(context) {
        context.getSharedPreferences("reader_appearance", android.content.Context.MODE_PRIVATE)
    }
    var fontSize by rememberSaveable {
        mutableIntStateOf(readerPreferences.getInt("font_size", 17).coerceIn(14, 30))
    }
    var font by rememberSaveable {
        mutableStateOf(ReaderFont.entries.firstOrNull {
            it.name == readerPreferences.getString("font", null)
        } ?: ReaderFont.SansSerif)
    }
    var showReaderSettings by rememberSaveable { mutableStateOf(false) }
    var background by rememberSaveable {
        mutableStateOf(ReaderBackground.entries.firstOrNull {
            it.name == readerPreferences.getString("background", null)
        } ?: ReaderBackground.Standard)
    }
    var fullText by remember(story.id) { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun openBrowser() {
        if (page != null) {
            try {
                openArticleBrowser(context, page)
            } catch (_: ActivityNotFoundException) {
                scope.launch { snackbar.showSnackbar("ブラウザを開けませんでした") }
            }
        }
    }

    val appColors = MaterialTheme.colorScheme
    MaterialTheme(colorScheme = readerColorScheme(background, appColors)) {
        ReaderSystemBars(MaterialTheme.colorScheme)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    title = { Text("リーダー") },
                    navigationIcon = { BackButton(onClick = back) },
                    actions = {
                        IconButton(onClick = { showReaderSettings = true }) {
                            Icon(FiidoIcons.FormatSize, "リーダー表示設定")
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
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            source?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
                            Text(story.title, style = MaterialTheme.typography.headlineLarge, fontFamily = font.family)
                            if (story.date > 0) {
                                Text(
                                    DateFormat.getDateInstance(DateFormat.LONG, Locale.JAPAN).format(Date(story.date)),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                    if (page != null) {
                        FlowRow(
                            Modifier.padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (fullText == null && !youtube) {
                                FilledTonalButton(enabled = !loading, onClick = {
                                    loading = true
                                    scope.launch {
                                        try {
                                            val text = try {
                                                fetchArticleText(context, story.link)
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (_: Exception) {
                                                null
                                            }
                                            if (text != null && text.length >= story.body.length) {
                                                fullText = text
                                            } else {
                                                openBrowser()
                                            }
                                        } finally {
                                            loading = false
                                        }
                                    }
                                }) {
                                    if (loading) {
                                        LoadingIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(if (loading) "全文を読み込み中…" else "全文を読み込む")
                                }
                            }
                            TextButton(onClick = ::openBrowser, enabled = !loading) {
                                Text(if (youtube) "YouTubeを開く" else "元ページを開く")
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    val body = fullText ?: story.body
                    if (body.isNotBlank() || story.images.isEmpty()) {
                        val reveal = remember(fullText) { Animatable(if (fullText == null) 1f else 0f) }
                        val revealSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                        LaunchedEffect(reveal) {
                            if (reveal.value < 1f) reveal.animateTo(1f, revealSpec)
                        }
                        Text(body.ifBlank { "このフィードには記事本文が含まれていません。" },
                            modifier = Modifier.graphicsLayer {
                                alpha = reveal.value
                                translationY = (1f - reveal.value) * 8.dp.toPx()
                            },
                            fontFamily = font.family, fontSize = fontSize.sp, lineHeight = (fontSize * 1.65f).sp)
                    }
                    story.images.forEachIndexed { index, image ->
                        AsyncImage(
                            model = image,
                            contentDescription = "記事の画像 ${index + 1}",
                            modifier = Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(max = 480.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }
        }
        if (showReaderSettings) {
            ReaderSettingsSheet(
                fontSize = fontSize,
                font = font,
                background = background,
                appColors = appColors,
                onFontSizeChange = {
                    fontSize = it
                    readerPreferences.edit().putInt("font_size", it).apply()
                },
                onFontChange = {
                    font = it
                    readerPreferences.edit().putString("font", it.name).apply()
                },
                onBackgroundChange = {
                    background = it
                    readerPreferences.edit().putString("background", it.name).apply()
                },
                onDismiss = { showReaderSettings = false }
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun AddDialog(
    folders: List<String>,
    adding: Boolean,
    error: String?,
    clearError: () -> Unit,
    dismiss: () -> Unit,
    add: (String, String?) -> Unit
) {
    var url by rememberSaveable { mutableStateOf("") }
    var googleNews by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var edition by rememberSaveable { mutableStateOf(GoogleNewsEdition.Japan) }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var browserError by remember { mutableStateOf<String?>(null) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var folderMenuOpen by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("フィードを追加") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "URL", true to "Googleニュース").forEach { (news, label) ->
                        FilterChip(
                            selected = googleNews == news,
                            onClick = {
                                if (googleNews != news) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                googleNews = news
                                clearError()
                            },
                            enabled = !adding,
                            label = { Text(label) }
                        )
                    }
                }
                if (googleNews) {
                    Text("キーワードに一致するニュースをRSSで購読できます。", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; clearError() },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("検索キーワード") },
                        placeholder = { Text("例：Android、宇宙開発") },
                        enabled = !adding, singleLine = true, isError = error != null,
                        supportingText = { Text(error ?: "検索キーワードはGoogleに送信されます") }
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        GoogleNewsEdition.entries.forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = edition == option,
                                onClick = {
                                    if (edition != option) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    edition = option
                                    clearError()
                                },
                                enabled = !adding,
                                shape = SegmentedButtonDefaults.itemShape(index, GoogleNewsEdition.entries.size)
                            ) { Text(option.label) }
                        }
                    }
                } else {
                    OutlinedTextField(url, { url = it; clearError() }, label = { Text("サイト・フィード・YouTube") },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://example.com/feed") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        enabled = !adding, singleLine = true, isError = error != null,
                        supportingText = { Text(error ?: "YouTubeはチャンネルのURLを入力。GoogleアラートのRSS URLも登録できます。") })
                    TextButton(onClick = {
                        try {
                            openArticleBrowser(context, Uri.parse("https://www.google.com/alerts?hl=ja"))
                        } catch (_: ActivityNotFoundException) {
                            browserError = "ブラウザを開けませんでした"
                        }
                    }, enabled = !adding) { Text("Googleアラートを開く") }
                    Text("アラートの配信先でRSSフィードを選び、発行されたURLを貼り付けてください。", style = MaterialTheme.typography.bodySmall)
                    browserError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Text(
                    "購読先：${folder ?: "未分類"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (adding) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            SplitButtonLayout(
                leadingButton = {
                    SplitButtonDefaults.LeadingButton(
                        onClick = { add(if (googleNews) googleNewsFeedUrl(query, edition) else url, folder) },
                        enabled = !adding && (if (googleNews) query.isNotBlank() else url.isNotBlank())
                    ) {
                        Text("購読する")
                    }
                },
                trailingButton = {
                    Box {
                        SplitButtonDefaults.TrailingButton(
                            checked = folderMenuOpen,
                            onCheckedChange = { folderMenuOpen = it },
                            enabled = !adding
                        ) {
                            Icon(
                                FiidoIcons.Folder,
                                contentDescription = "購読先のフォルダを選択",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(folderMenuOpen, onDismissRequest = { folderMenuOpen = false }) {
                            (listOf<String?>(null) + folders).forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option ?: "未分類") },
                                    onClick = {
                                        if (folder != option) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        folder = option
                                        folderMenuOpen = false
                                    },
                                    trailingIcon = if (folder == option) { { Icon(FiidoIcons.Check, "選択中") } } else null
                                )
                            }
                        }
                    }
                }
            )
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !adding) { Text("キャンセル") } }
    )
}
