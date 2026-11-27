package com.yamato3010.fiido

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.yamato3010.fiido.ui.theme.FiidoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class ArticleReaderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun loadsAnArticleAndOpensTheBrowserWhenTextCannotBeExtracted() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "fiido-reader-${UUID.randomUUID()}")
        check(directory.mkdir())
        try {
            ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
                thread(isDaemon = true) {
                    while (!server.isClosed) {
                        val socket = try {
                            server.accept()
                        } catch (_: SocketException) {
                            break
                        }
                        try {
                            socket.use {
                                it.soTimeout = 5_000
                                val input = it.getInputStream().bufferedReader()
                                val path = input.readLine()?.split(' ')?.getOrNull(1)
                                while (!input.readLine().isNullOrEmpty()) Unit
                                val body = when (path) {
                                    "/article" -> "<html><article><p>Full article from the publisher.</p></article></html>"
                                    "/fallback" -> "<html><body>Interactive content</body></html>"
                                    else -> "<rss><channel><title>Test feed</title></channel></rss>"
                                }.encodeToByteArray()
                                it.getOutputStream().apply {
                                    val type = if (path == "/feed") "application/rss+xml" else "text/html"
                                    write("HTTP/1.1 200 OK\r\nContent-Type: $type; charset=UTF-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".encodeToByteArray())
                                    write(body)
                                }
                            }
                        } catch (_: IOException) {
                            // WebView can close a request when the activity finishes.
                        }
                    }
                }
                val base = "http://127.0.0.1:${server.localPort}"
                val feed = "$base/feed"
                val storage = FeedStorage(object : ContextWrapper(context) {
                    override fun getFilesDir(): File = directory
                })
                storage.save(Library(
                    sources = listOf(Source("Test feed", feed)),
                    stories = listOf(
                        Story("article", feed, "Article", "$base/article", "Excerpt.", 0),
                        Story("fallback", feed, "Interactive", "$base/fallback", "", 0)
                    )
                ))

                compose.setContent { FiidoTheme { Fiido(storage) {} } }
                compose.onNodeWithText("Article").performClick()
                compose.onNodeWithText("全文を読み込む").performClick()
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithText("Full article from the publisher.")
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Full article from the publisher.").assertIsDisplayed()
                compose.onNodeWithContentDescription("戻る").performClick()
                compose.onNodeWithText("Interactive").performClick()

                val launched = AtomicReference<Intent>()
                val monitor = object : Instrumentation.ActivityMonitor() {
                    override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                        if (intent.action != Intent.ACTION_VIEW) return null
                        launched.set(intent)
                        return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                    }
                }
                instrumentation.addMonitor(monitor)
                try {
                    compose.onNodeWithText("全文を読み込む").performClick()
                    compose.waitUntil(30_000) { launched.get() != null }
                    val fallback = checkNotNull(launched.getAndSet(null))
                    assertEquals("$base/fallback", fallback.dataString)
                    assertTrue(fallback.hasExtra(CustomTabsIntent.EXTRA_SESSION))
                    InstrumentationRegistry.getArguments().getString("expectedBrowserPackage")?.let {
                        assertEquals(it, fallback.`package`)
                    }

                    compose.onNodeWithText("元ページを開く").performClick()
                    compose.waitUntil(30_000) { launched.get() != null }
                    val direct = checkNotNull(launched.get())
                    assertEquals(fallback.data, direct.data)
                    assertEquals(fallback.`package`, direct.`package`)
                    assertTrue(direct.hasExtra(CustomTabsIntent.EXTRA_SESSION))
                } finally {
                    instrumentation.removeMonitor(monitor)
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
