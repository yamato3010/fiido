package com.yamato3010.fiido

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yamato3010.fiido.ui.theme.FiidoTheme
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun appearanceCanBeAdjustedAndIsReusedForAnotherArticle() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("reader_appearance", Context.MODE_PRIVATE)
        val hadSize = preferences.contains("font_size")
        val hadFont = preferences.contains("font")
        val hadBackground = preferences.contains("background")
        val originalSize = preferences.getInt("font_size", 17)
        val originalFont = preferences.getString("font", ReaderFont.SansSerif.name)
        val originalBackground = preferences.getString("background", ReaderBackground.Standard.name)
        val directory = File(context.cacheDir, "reader-settings-${UUID.randomUUID()}")
        check(directory.mkdir())
        try {
            preferences.edit().putInt("font_size", 17).putString("font", ReaderFont.SansSerif.name).commit()
            val feed = "https://example.com/feed"
            val storage = FeedStorage(object : ContextWrapper(context) {
                override fun getFilesDir(): File = directory
            })
            storage.save(Library(
                sources = listOf(Source("Reader test", feed)),
                stories = listOf(
                    Story("first", feed, "First article", "https://example.com/first", "最初の記事の本文。", 0),
                    Story("second", feed, "Second article", "https://example.com/second", "次の記事の本文。", 0)
                )
            ))
            compose.setContent { FiidoTheme { Fiido(storage) {} } }
            // Library files are loaded off the UI thread; wait for the first article.
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("First article").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText("First article").performClick()
            compose.onNodeWithContentDescription("リーダー表示設定").performClick()
            compose.onNodeWithContentDescription("文字サイズ")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(24f) }
            compose.onNodeWithText("24 sp").assertTextEquals("24 sp")
            compose.onNodeWithText("明朝体").performScrollTo().performClick()
            compose.onNodeWithText("明朝体").assertIsSelected()
            compose.onNodeWithText("セピア").performScrollTo().performClick()
            compose.onNodeWithText("セピア").assertIsSelected()
            compose.onNodeWithText("完了").performScrollTo().performClick()
            compose.onNodeWithText("最初の記事の本文。")
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                    val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    action(results)
                    assertEquals(24.sp, results.single().layoutInput.style.fontSize)
                    assertEquals(FontFamily.Serif, results.single().layoutInput.style.fontFamily)
                    assertEquals(androidx.compose.ui.graphics.Color(0xFF45372A), results.single().layoutInput.style.color)
                }
            compose.onNodeWithContentDescription("戻る").performClick()
            compose.onNodeWithText("Second article").performClick()
            compose.onNodeWithContentDescription("リーダー表示設定").performClick()
            compose.onNodeWithText("24 sp").assertTextEquals("24 sp")
            compose.onNodeWithText("セピア").performScrollTo().assertIsSelected()
            compose.onNodeWithText("明朝体").performScrollTo().assertIsSelected()
            compose.runOnIdle {
                assertEquals(24, preferences.getInt("font_size", 0))
                assertEquals(ReaderFont.Serif.name, preferences.getString("font", null))
                assertEquals(ReaderBackground.Sepia.name, preferences.getString("background", null))
            }
        } finally {
            preferences.edit().apply {
                if (hadSize) putInt("font_size", originalSize) else remove("font_size")
                if (hadFont) putString("font", originalFont) else remove("font")
                if (hadBackground) putString("background", originalBackground) else remove("background")
            }.commit()
            directory.deleteRecursively()
        }
    }
}
