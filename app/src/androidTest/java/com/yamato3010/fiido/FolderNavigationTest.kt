package com.yamato3010.fiido

import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yamato3010.fiido.ui.theme.FiidoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FolderNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun settingsOpensOpmlPickerAndReturnsToThePreviousTab() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "fiido-settings-${UUID.randomUUID()}")
        check(directory.mkdir())
        try {
            val storage = FeedStorage(object : ContextWrapper(context) {
                override fun getFilesDir(): File = directory
            })
            val opml = File(directory, "empty.opml").apply { writeText("<opml><body/></opml>") }
            val registryOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?
                    ) {
                        dispatchResult(requestCode, Uri.fromFile(opml))
                    }
                }
            }
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                    FiidoTheme { Fiido(storage) {} }
                }
            }
            compose.onNode(hasText("保存済み") and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNodeWithText("設定").performClick()
            compose.onNodeWithText("OPMLをインポート").assertIsDisplayed().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("OPMLに有効な購読先がありません")).fetchSemanticsNodes().isNotEmpty()
            }

            startBackGesture(BackEventCompat.EDGE_LEFT)
            compose.onNodeWithText("OPMLをインポート").assertIsDisplayed()
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
            compose.onNodeWithText("OPMLをインポート").assertIsDisplayed()

            startBackGesture(BackEventCompat.EDGE_RIGHT)
            compose.mainClock.autoAdvance = false
            try {
                compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.mainClock.advanceTimeBy(80)
                compose.onNodeWithText("OPMLをインポート").assertIsDisplayed()
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.onNodeWithText("保存した記事はありません").assertIsDisplayed()
            compose.onNodeWithContentDescription("フィードを追加").performClick()
            compose.onNodeWithText("OPMLをインポート").assertDoesNotExist()
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun overviewOpensFeedsAndFolderSettingsChangeMembership() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "fiido-navigation-${UUID.randomUUID()}")
        check(directory.mkdir())
        try {
            val storage = FeedStorage(object : ContextWrapper(context) {
                override fun getFilesDir(): File = directory
            })
            val news = Source("News source", "fixture://news", "ニュース")
            val science = Source("Science source", "fixture://science", "科学")
            storage.save(
                Library(
                    sources = listOf(news, science),
                    stories = listOf(
                        Story("news", news.url, "News headline", "", "", 0),
                        Story("science", science.url, "Science headline", "", "", System.currentTimeMillis())
                    ),
                    folders = listOf("ニュース", "科学")
                )
            )
            compose.setContent { FiidoTheme { Fiido(storage) {} } }
            compose.onNodeWithText("News headline").assertIsDisplayed()

            compose.onNodeWithContentDescription("フィードを追加").performClick()
            compose.onNodeWithText("購読する").assertIsNotEnabled()
            compose.onNodeWithContentDescription("購読先のフォルダを選択").performClick()
            compose.onNode(hasText("科学") and hasAnyAncestor(isPopup())).performClick()
            compose.onNodeWithText("購読先：科学").assertIsDisplayed()
            compose.onNodeWithContentDescription("購読先のフォルダを選択").performClick()
            compose.onNode(hasText("未分類") and hasAnyAncestor(isPopup())).performClick()
            compose.onNodeWithText("購読先：未分類").assertIsDisplayed()
            compose.onNodeWithText("キャンセル").performClick()

            compose.onNodeWithText("News headline").performClick()
            compose.onNodeWithText("リーダー").assertIsDisplayed()
            startBackGesture(BackEventCompat.EDGE_LEFT)
            compose.onNodeWithText("リーダー").assertIsDisplayed()
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
            compose.onNodeWithText("リーダー").assertIsDisplayed()
            startBackGesture(BackEventCompat.EDGE_RIGHT)
            compose.mainClock.autoAdvance = false
            try {
                compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.mainClock.advanceTimeBy(80)
                compose.onNodeWithText("リーダー").assertIsDisplayed()
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.onNodeWithText("リーダー").assertDoesNotExist()
            compose.onNodeWithText("News headline").assertIsDisplayed()

            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNodeWithText("科学").performClick()
            compose.onNodeWithText("Science headline").assertIsDisplayed()
            compose.onNodeWithText("News headline").assertDoesNotExist()

            compose.onNode(hasText("フィード") and hasClickAction()).performClick()
            compose.onNodeWithText("News headline").assertIsDisplayed()
            compose.onNodeWithText("Science headline").assertIsDisplayed()

            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNode(hasText("科学") and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNode(hasText("マイフィード") and isNotSelected()).performClick()
            compose.onNodeWithText("News headline").assertIsDisplayed()

            val overviewTab = compose.onNode(hasText("すべて") and hasClickAction())
            overviewTab.performClick()
            overviewTab.assertIsSelected()
            compose.onNodeWithText("すべてのフィード").assertIsDisplayed()
            compose.onNodeWithText("デイリーアップデート").performClick()
            compose.onNodeWithText("Science headline").assertIsDisplayed()
            compose.onNodeWithText("News headline").assertDoesNotExist()

            startBackGesture(BackEventCompat.EDGE_LEFT)
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("すべてのフィード").performClick()
            compose.onNodeWithText("News headline").assertIsDisplayed()
            compose.onNodeWithText("Science headline").assertIsDisplayed()

            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithTag("feed-overview").performScrollToNode(hasText("News source"))
            compose.onNodeWithText("News source").performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithText("News headline").assertIsDisplayed()
            compose.onNodeWithText("Science headline").assertDoesNotExist()

            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithTag("feed-overview").performScrollToNode(hasText("新しいフォルダ"))
            compose.onNodeWithText("新しいフォルダ").performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithText("フォルダ名").performTextInput("調べもの")
            compose.onNodeWithText("作成").performClick()
            compose.onNodeWithTag("feed-overview").performScrollToNode(hasText("調べもの"))
            compose.onNodeWithTag("feed-overview").assertIsDisplayed()
            compose.onNode(hasText("調べもの") and hasAnyAncestor(hasTestTag("feed-overview")))
                .performSemanticsAction(SemanticsActions.OnClick)

            compose.onNodeWithContentDescription("フォルダ設定").performClick()
            compose.onNode(hasText("Science source") and isOff()).performClick()
            compose.onNodeWithText("保存").performClick()
            compose.onNodeWithText("Science headline").assertIsDisplayed()
            compose.onNodeWithText("News headline").assertDoesNotExist()
            assertEquals("調べもの", storage.load().sources.single { it.url == science.url }.folder)

            compose.onNodeWithContentDescription("フォルダ設定").performClick()
            compose.onNode(hasText("Science source") and isOn()).performClick()
            compose.onNodeWithText("保存").performClick()
            compose.onNodeWithText("このフォルダに購読はありません").assertIsDisplayed()
            assertEquals(null, storage.load().sources.single { it.url == science.url }.folder)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun startBackGesture(edge: Int) {
        compose.activityRule.scenario.onActivity {
            it.onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, edge))
            it.onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(120f, 300f, 0.65f, edge))
        }
        compose.waitForIdle()
    }
}
