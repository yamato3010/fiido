package com.yamato3010.fiido

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedUpdateTest {
    @Test
    fun remembersDiscoveredFeedAndSkipsParsingAnUnchangedResponse() = runBlocking {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val requests = CopyOnWriteArrayList<String>()
            val worker = thread(isDaemon = true) {
                repeat(3) { index ->
                    server.accept().use { socket ->
                        socket.soTimeout = 5_000
                        val input = socket.getInputStream().bufferedReader()
                        val lines = mutableListOf<String>()
                        while (true) {
                            val line = input.readLine() ?: break
                            if (line.isEmpty()) break
                            lines += line
                        }
                        requests += lines.joinToString("\n")
                        val body = when (index) {
                            0 -> "<html><head><link rel='alternate' type='application/rss+xml' href='/rss'></head></html>"
                            1 -> "<rss><channel><title>Example</title><item><guid>one</guid><title>Title</title><description>Body</description></item></channel></rss>"
                            else -> ""
                        }.toByteArray()
                        val status = if (index == 2) "304 Not Modified" else "200 OK"
                        val etag = if (index == 1) "ETag: \"v1\"\r\n" else ""
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 $status\r\n${etag}Content-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            write(body)
                        }
                    }
                }
            }
            try {
                val initial = Source("", "http://127.0.0.1:${server.localPort}/home", "News")
                val first = FeedClient.fetchUpdate(initial)
                assertEquals("Example", first.source.title)
                assertEquals("News", first.source.folder)
                assertEquals("Title", checkNotNull(first.stories).single().title)
                assertTrue(first.sync.url.endsWith("/rss"))
                val second = FeedClient.fetchUpdate(initial, first.sync)
                assertNull(second.stories)
                assertEquals("\"v1\"", second.sync.etag)
                assertTrue(requests[0].startsWith("GET /home "))
                assertTrue(requests[1].startsWith("GET /rss "))
                assertTrue(requests[2].startsWith("GET /rss "))
                assertTrue(requests[2].contains("If-None-Match: \"v1\""))
            } finally { server.close(); worker.join(5_000) }
        }
    }
}
