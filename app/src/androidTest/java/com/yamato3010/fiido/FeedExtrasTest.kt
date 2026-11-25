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
    fun blueskyPostsWithoutTitlesUseTheFirstLineAndKeepThePostText() {
        val feed = URL("https://bsky.app/profile/did:plc:example/rss")
        val (source, stories) = FeedClient.parse(
            feed,
            """
            <rss version="2.0"><channel>
                <title>@example.com</title>
                <item>
                    <link>https://bsky.app/profile/example.com/post/example</link>
                    <description>投稿の本文 &lt;3&#xA;https://example.com/</description>
                    <pubDate>25 Nov 2026 13:00 +0000</pubDate>
                    <guid isPermaLink="false">at://did:plc:example/app.bsky.feed.post/example</guid>
                </item>
            </channel></rss>
            """.trimIndent(),
            null
        )
        val story = stories.single()
        assertEquals("@example.com", source.title)
        assertEquals("投稿の本文 <3", story.title)
        assertEquals("投稿の本文 <3\nhttps://example.com/", story.body)
        assertEquals("https://bsky.app/profile/example.com/post/example", story.link)
        assertEquals("$feed#at://did:plc:example/app.bsky.feed.post/example", story.id)
        assertEquals(1795611600000L, story.date)
    }

    @Test
    fun rssImagesAreResolvedDeduplicatedAndSavedWithTheStory() {
        val (_, stories) = FeedClient.parse(
            URL("https://example.com/rss/feed.xml"),
            """
            <rss xmlns:m="http://search.yahoo.com/mrss/"><channel>
                <item>
                    <title>Article</title>
                    <link>https://example.com/posts/article</link>
                    <description><![CDATA[Article body <img src="photo.jpg?x=1&amp;y=2"><img src="file:///tmp/image">]]></description>
                    <enclosure type="image/jpeg" url="https://example.com/posts/photo.jpg?x=1&amp;y=2"/>
                    <enclosure type="audio/mpeg" url="audio.mp3"/>
                    <m:group>
                        <m:thumbnail url="thumb.jpg"/>
                        <m:content medium="image" url="//cdn.example.com/another.png"/>
                    </m:group>
                </item>
                <item><title>Next article</title></item>
            </channel></rss>
            """.trimIndent(),
            null
        )
        val story = stories.first()
        assertEquals("Article body", story.body)
        assertEquals(
            listOf("https://example.com/posts/photo.jpg?x=1&y=2",
                "https://example.com/rss/thumb.jpg", "https://cdn.example.com/another.png"),
            story.images
        )
        assertEquals(emptyList<String>(), stories.last().images)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "fiido-images-${UUID.randomUUID()}")
        check(directory.mkdir())
        try {
            val storage = FeedStorage(object : ContextWrapper(context) {
                override fun getFilesDir(): File = directory
            })
            File(directory, "feeds.json").writeText(
                """{"sources":[],"stories":[["old","source","Title","","Body",0,true,true]]}"""
            )
            val legacy = storage.load().stories.single()
            assertEquals(Story("old", "source", "Title", "", "Body", 0, read = true, saved = true), legacy)
            val library = Library(stories = listOf(story, legacy))
            storage.save(library)
            assertEquals(library, storage.load())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun atomKeepsImageOnlyEntriesWithXhtmlAndEnclosures() {
        val (_, stories) = FeedClient.parse(
            URL("https://example.com/feed.xml"),
            """
            <feed xmlns="http://www.w3.org/2005/Atom"><entry>
                <id>image-only</id>
                <link rel="enclosure" type="image/png" href="/attachment.png"/>
                <link rel="alternate" href="https://example.com/posts/123"/>
                <content type="xhtml">
                    <div xmlns="http://www.w3.org/1999/xhtml"><img src="photo.png"/></div>
                </content>
            </entry></feed>
            """.trimIndent(),
            null
        )
        val story = stories.single()
        assertEquals("", story.body)
        assertEquals("https://example.com/posts/123", story.link)
        assertEquals(listOf("https://example.com/posts/photo.png", "https://example.com/attachment.png"), story.images)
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
