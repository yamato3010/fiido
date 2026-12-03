package com.yamato3010.fiido

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yamato3010.fiido.ui.theme.FiidoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun newsQueryAndFolderArePassedToSubscription() {
        var subscription: Pair<String, String?>? = null
        compose.setContent {
            FiidoTheme {
                AddDialog(listOf("ニュース"), false, null, {}, {}, { url, folder ->
                    subscription = url to folder
                })
            }
        }
        compose.onNodeWithText("Googleニュース").performClick()
        compose.onNodeWithText("購読する").assertIsNotEnabled()
        compose.onNodeWithText("検索キーワード").performTextInput("Android & Kotlin")
        compose.onNodeWithText("英語").performClick()
        compose.onNodeWithContentDescription("購読先のフォルダを選択").performClick()
        compose.onNodeWithText("ニュース").performClick()
        compose.onNodeWithText("購読する").performClick()
        compose.runOnIdle {
            assertEquals(googleNewsFeedUrl("Android & Kotlin", GoogleNewsEdition.UnitedStates) to "ニュース", subscription)
        }
    }

    @Test
    fun switchingBackToUrlRetainsTheOriginalAddress() {
        var address: String? = null
        compose.setContent {
            FiidoTheme {
                AddDialog(emptyList(), false, null, {}, {}, { url, _ -> address = url })
            }
        }
        compose.onNodeWithText("サイト・フィード・YouTube").performTextInput("https://example.com/rss")
        compose.onNodeWithText("Googleニュース").performClick()
        compose.onNodeWithText("URL", useUnmergedTree = true).performClick()
        compose.onNodeWithText("購読する").performClick()
        compose.runOnIdle { assertEquals("https://example.com/rss", address) }
    }
}
