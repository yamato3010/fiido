package com.yamato3010.fiido

import android.content.ContextWrapper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    @get:Rule val compose = createComposeRule()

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
                        Story("science", science.url, "Science headline", "", "", 0)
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

            compose.onNode(hasText("フィード") and hasClickAction()).performClick()
            compose.onNodeWithText("Science headline").assertIsDisplayed()
            compose.onNodeWithText("News headline").assertDoesNotExist()

            compose.onNodeWithText("フォルダと購読").performClick()
            compose.onNodeWithContentDescription("サイドメニューを開く").performClick()
            compose.onNode(hasText("ニュース") and hasClickAction()).performClick()
            compose.onNodeWithText("News headline").assertIsDisplayed()
            compose.onNodeWithText("新しいフォルダ").assertDoesNotExist()
        } finally {
            directory.deleteRecursively()
        }
    }
}
