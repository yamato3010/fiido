package com.yamato3010.fiido

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContextWrapper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yamato3010.fiido.ui.theme.FiidoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.URL
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FeedExtrasTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun youtubeChannelUrlAndVideoDescriptionUseTheFeedReader() {
        val channel = URL("https://www.youtube.com/channel/UCBR8-60-B28hp2BmDPdntcQ/videos")
        val feed = checkNotNull(youtubeChannelFeed(channel))
        assertEquals("https://www.youtube.com/feeds/videos.xml?channel_id=UCBR8-60-B28hp2BmDPdntcQ", feed.toString())
        val (source, stories) = FeedClient.parse(
            feed,
            """
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:media="http://search.yahoo.com/mrss/">
                <title>Example channel</title>
                <entry>
                    <id>yt:video:example</id>
                    <title>Example video</title>
                    <link rel="alternate" href="https://www.youtube.com/watch?v=example"/>
                    <published>2026-11-23T12:00:00+00:00</published>
                    <media:group><media:description>Video description</media:description></media:group>
                </entry>
            </feed>
            """.trimIndent(),
            "動画"
        )
        assertEquals("動画", source.folder)
        assertEquals("Video description", stories.single().body)
        assertEquals("https://www.youtube.com/watch?v=example", stories.single().link)
    }

    @Test
    fun reminderAppearsInFeedAndCompletionPersists() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "fiido-reminders-${UUID.randomUUID()}")
        check(directory.mkdir())
        try {
            val storage = FeedStorage(object : ContextWrapper(context) {
                override fun getFilesDir(): File = directory
            })
            compose.setContent { FiidoTheme { Fiido(storage) {} } }
            compose.onNodeWithContentDescription("リマインダー").performClick()
            compose.onNodeWithText("内容").performTextInput("Review subscriptions")
            compose.onNodeWithText("追加").performClick()
            compose.onNodeWithText("閉じる").performClick()
            compose.onNodeWithText("Review subscriptions").assertIsDisplayed()
            assertEquals("Review subscriptions", storage.load().reminders.single().title)

            compose.onNodeWithContentDescription("完了").performClick()
            compose.onNodeWithText("Review subscriptions").assertDoesNotExist()
            assertEquals(emptyList<FeedReminder>(), storage.load().reminders)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun launcherCanFindTheFeedWidget() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val providers = AppWidgetManager.getInstance(context).installedProviders
        assertNotNull(providers.firstOrNull {
            it.provider == ComponentName(context, FeedWidgetProvider::class.java)
        })
    }
}
