package com.yamato3010.fiido

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlin.math.cos
import kotlin.math.sin

internal class OnboardingPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("onboarding", Context.MODE_PRIVATE)
    val completed: Boolean get() = preferences.getBoolean("completed", false)
    fun complete() { preferences.edit().putBoolean("completed", true).apply() }
}

/** Keeps the reader's saved navigation state when the introduction is reopened from settings. */
@Composable
internal fun OnboardingGate(content: @Composable (showIntroduction: () -> Unit) -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context) { OnboardingPreferences(context) }
    var visible by rememberSaveable { mutableStateOf(!preferences.completed) }
    val stateHolder = rememberSaveableStateHolder()
    if (visible) {
        OnboardingScreen(onFinish = {
            preferences.complete()
            visible = false
        })
    } else {
        stateHolder.SaveableStateProvider("reader") {
            content { visible = true }
        }
    }
}

private data class IntroductionPage(val eyebrow: String, val title: String, val description: String)
private val introductionPages = listOf(
    IntroductionPage("01 / あつめる", "好きな情報を、\nひとつに。", "ブログも、ニュースも、YouTubeも。\n気になる更新をfiidoにまとめて、\n自分だけのフィードをつくろう。"),
    IntroductionPage("02 / みつける", "気になる、から\nはじめよう。", "サイトのURLや、Googleニュースのキーワードで購読。OPMLを使えば、ほかのリーダーから購読先を引き継げます。"),
    IntroductionPage("03 / たのしむ", "読む時間を、\nあなたらしく。", "フォルダで整理して、気になる記事は保存。\n文字の大きさや背景も変えながら、\n自分のペースで読み進めよう。")
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun OnboardingScreen(onFinish: () -> Unit) {
    val pager = rememberPagerState(pageCount = { introductionPages.size })
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(pager, haptic) {
        snapshotFlow { pager.settledPage }.drop(1).collect {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    fun previous() { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } }
    BackHandler { if (pager.currentPage > 0) previous() else onFinish() }
    ReaderSystemBars(colors)
    Scaffold(containerColor = colors.surface) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)
                .imePadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 64.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (pager.currentPage > 0) {
                    BackButton(onClick = ::previous)
                    Spacer(Modifier.width(10.dp))
                } else {
                    Icon(FiidoIcons.DynamicFeed, null, tint = colors.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text("fiido", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onFinish) { Text("スキップ") }
            }
            HorizontalPager(state = pager, modifier = Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically) { index ->
                val page = introductionPages[index]
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val heroHeight = if (maxHeight < 480.dp) 170.dp else 254.dp
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.Center) {
                        IntroductionArt(index, Modifier.fillMaxWidth().height(heroHeight))
                        Spacer(Modifier.height(24.dp))
                        Text(page.eyebrow, color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(12.dp))
                        Text(page.title, modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
                        Spacer(Modifier.height(18.dp))
                        Text(page.description, style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant, lineHeight = 27.sp)
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 12.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = "使い方の案内"
                    stateDescription = "${pager.currentPage + 1} / ${introductionPages.size}ページ"
                }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    repeat(introductionPages.size) { index ->
                        val width by animateFloatAsState(if (pager.currentPage == index) 32f else 8f,
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(), label = "pageIndicator")
                        Box(Modifier.padding(horizontal = 4.dp).size(width.dp, 8.dp)
                            .background(if (pager.currentPage == index) colors.primary else colors.surfaceContainerHighest, CircleShape))
                    }
                }
                Button(
                    onClick = {
                        if (pager.currentPage == introductionPages.lastIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            onFinish()
                        } else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    Text(if (pager.currentPage == introductionPages.lastIndex) "はじめる" else "次へ",
                        style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(12.dp))
                    Icon(FiidoIcons.ArrowForward, null)
                }
            }
        }
    }
}

/** Decorative, theme-aware artwork: no text or controls hidden from the actual introduction. */
@Composable
private fun IntroductionArt(page: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val rotation by animateFloatAsState(page * 18f, label = "artRotation")
    Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxHeight().aspectRatio(1f).rotate(rotation)) {
            val path = Path()
            val radius = size.minDimension / 2f
            for (step in 0..240) {
                val angle = step * 2.0 * Math.PI / 240.0
                val r = radius * (0.9 + 0.07 * cos(angle * 10))
                val x = center.x + (r * cos(angle)).toFloat()
                val y = center.y + (r * sin(angle)).toFloat()
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, if (page == 1) colors.tertiaryContainer else colors.primaryContainer)
        }
        when (page) {
            0 -> {
                ArtTile(FiidoIcons.Newspaper, "ニュース", Modifier.offset(x = (-60).dp, y = (-45).dp).rotate(-12f), false)
                ArtTile(FiidoIcons.Public, "ブログ", Modifier.offset(x = 56.dp, y = (-12).dp).rotate(12f), true)
                ArtTile(FiidoIcons.DynamicFeed, "すべて、ここに", Modifier.offset(y = 65.dp).rotate(-4f), false)
            }
            1 -> Column(Modifier.widthIn(max = 290.dp).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = colors.surfaceContainerLowest, shadowElevation = 2.dp) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(FiidoIcons.Explore, null, tint = colors.primary)
                        Text("気になるキーワード", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    ArtTile(FiidoIcons.Add, "見つけて、購読", Modifier.rotate(-5f), true)
                }
            }
            else -> {
                Surface(Modifier.width(220.dp).rotate(-6f), shape = RoundedCornerShape(28.dp, 28.dp, 8.dp, 28.dp),
                    color = colors.surfaceContainerLowest, shadowElevation = 3.dp) {
                    Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(FiidoIcons.Newspaper, null, tint = colors.primary, modifier = Modifier.size(38.dp))
                        Text("あとで、ゆっくり。", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        repeat(2) { Box(Modifier.fillMaxWidth(if (it == 0) 1f else .65f).height(6.dp).background(colors.outlineVariant, CircleShape)) }
                    }
                }
                Surface(Modifier.offset(x = 92.dp, y = 58.dp).rotate(12f), shape = CircleShape,
                    color = colors.tertiaryContainer) {
                    Icon(FiidoIcons.Bookmark, null, tint = colors.onTertiaryContainer, modifier = Modifier.padding(18.dp).size(32.dp))
                }
            }
        }
    }
}

@Composable
private fun ArtTile(icon: ImageVector, title: String, modifier: Modifier, accent: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(24.dp), shadowElevation = 2.dp,
        color = if (accent) colors.tertiaryContainer else colors.surfaceContainerLowest,
        contentColor = if (accent) colors.onTertiaryContainer else colors.onSurface) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, modifier = Modifier.size(32.dp))
            Text(title, style = MaterialTheme.typography.labelLarge)
        }
    }
}
