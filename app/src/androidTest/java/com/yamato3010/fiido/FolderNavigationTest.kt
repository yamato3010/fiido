package com.yamato3010.fiido

import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yamato3010.fiido.ui.theme.FiidoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FolderNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun drawerOpensTheSelectedFeedAndManagementReturnsToIt() {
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

            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNodeWithText("科学").performClick()
            compose.onNodeWithText("Science headline").assertIsDisplayed()
            compose.onNodeWithText("News headline").assertDoesNotExist()

            compose.onNodeWithText("フォルダと購読").performClick()
            compose.onNodeWithText("新しいフォルダ").assertIsDisplayed()
            compose.onNodeWithContentDescription("フィードを追加").assertIsDisplayed()
            compose.onNodeWithText("Science headline").assertDoesNotExist()

            val collapsed = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "折りたたみ済み")
            val expanded = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "展開済み")
            compose.onNodeWithText("Science source").assertDoesNotExist()
            compose.onNode(hasText("科学") and collapsed).performClick()
            compose.onNodeWithText("Science source").assertIsDisplayed()
            compose.onNodeWithText("News source").assertDoesNotExist()
            compose.onNode(hasText("科学") and expanded).performClick()
            compose.onNodeWithText("Science source").assertDoesNotExist()

            compose.onNode(hasText("フィード") and hasClickAction()).performClick()
            compose.onNodeWithText("Science headline").assertIsDisplayed()
            compose.onNodeWithText("News headline").assertDoesNotExist()

            compose.onNodeWithText("フォルダと購読").performClick()
            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNode(hasText("ニュース") and isNotSelected()).performClick()
            compose.onNodeWithText("News headline").assertIsDisplayed()
            compose.onNodeWithText("新しいフォルダ").assertDoesNotExist()

            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNode(hasText("すべて") and isNotSelected()).performClick()
            compose.onNodeWithText("すべてのフィード").assertIsDisplayed()
            compose.onNodeWithText("デイリーアップデート").performClick()
            compose.onNodeWithText("Science headline").assertIsDisplayed()
            compose.onNodeWithText("News headline").assertDoesNotExist()

            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("すべてのフィード").performClick()
            compose.onNodeWithText("News headline").assertIsDisplayed()
            compose.onNodeWithText("Science headline").assertIsDisplayed()

            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithTag("feed-overview").performScrollToNode(hasText("News source"))
            compose.onNodeWithText("News source").performClick()
            compose.onNodeWithText("News headline").assertIsDisplayed()
            compose.onNodeWithText("Science headline").assertDoesNotExist()
        } finally {
            directory.deleteRecursively()
        }
    }
}
