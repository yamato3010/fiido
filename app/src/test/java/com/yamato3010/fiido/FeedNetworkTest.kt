package com.yamato3010.fiido

import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class FeedNetworkTest {
    @Test
    fun conditionalRequestAccepts304AndRetainsValidators() = runBlocking {
        serve(listOf(
            "200 OK" to "ETag: \"v1\"\r\nLast-Modified: Wed, 02 Dec 2026 00:00:00 GMT\r\n",
            "304 Not Modified" to ""
        )) { url, requests ->
            val first = FeedClient.downloadHttp(url)
            val state = first.sync()
            val second = FeedClient.downloadHttp(url, validators = state)
            assertTrue(second.notModified)
            assertEquals(0, second.bytes.size)
            assertEquals(state.etag, second.sync(state).etag)
            assertEquals(state.lastModified, second.sync(state).lastModified)
            assertTrue(requests[1].contains("If-None-Match: \"v1\""))
            assertTrue(requests[1].contains("If-Modified-Since: Wed, 02 Dec 2026 00:00:00 GMT"))
        }
    }

    @Test
    fun noStoreDiscardsValidatorsAnd200DoesNotRetainOldOnes() = runBlocking {
        serve(listOf("200 OK" to "Cache-Control: no-store\r\nETag: \"private\"\r\n")) { url, _ ->
            val page = FeedClient.downloadHttp(url)
            assertFalse(page.cacheable)
            assertNull(page.sync().etag)
        }
        val page = FeedClient.HttpPage(URL("https://example.com/feed"))
        assertNull(page.sync().etag)
    }

    @Test
    fun redirectDoesNotForwardValidatorsToADifferentUrl() = runBlocking {
        serve(listOf("302 Found" to "Location: /new\r\n", "200 OK" to "")) { url, requests ->
            val page = FeedClient.downloadHttp(url, validators = FeedSync(url.toString(), "\"v1\""))
            assertEquals("/new", page.url.path)
            assertTrue(requests[0].contains("If-None-Match:"))
            assertFalse(requests[1].contains("If-None-Match:"))
        }
    }

    @Test
    fun rejectsUnsolicited304() = runBlocking {
        serve(listOf("304 Not Modified" to "")) { url, _ ->
            try {
                FeedClient.downloadHttp(url)
                fail("An unsolicited 304 must not erase cached articles")
            } catch (_: IllegalStateException) { }
        }
    }

    @Test
    fun cancellationClosesAnInFlightRequest() = runBlocking {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val received = CompletableDeferred<Unit>()
            val disconnected = CompletableDeferred<Boolean>()
            val worker = thread(isDaemon = true) {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val input = socket.getInputStream().bufferedReader()
                    while (!input.readLine().isNullOrEmpty()) Unit
                    received.complete(Unit)
                    disconnected.complete(input.read() == -1)
                }
            }
            try {
                withTimeout(5_000) {
                    val request = launch {
                        FeedClient.downloadHttp(URL("http://127.0.0.1:${server.localPort}/feed"))
                    }
                    received.await()
                    request.cancelAndJoin()
                    assertTrue(disconnected.await())
                }
            } finally { server.close(); worker.join(5_000) }
        }
    }

    @Test
    fun automaticRefreshExpiresAfter15MinutesAndHandlesClockReversal() {
        val state = FeedSync("https://example.com/feed", checkedAt = 1_000_000L)
        assertTrue(state.isRecent(1_899_999L))
        assertFalse(state.isRecent(1_900_000L))
        assertFalse(state.isRecent(999_999L))
        assertFalse(FeedSync("https://example.com/feed").isRecent(0))
    }

    private suspend fun serve(
        responses: List<Pair<String, String>>,
        block: suspend (URL, List<String>) -> Unit
    ) {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val requests = CopyOnWriteArrayList<String>()
            val worker = thread(isDaemon = true) {
                responses.forEach { (status, headers) ->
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
                        socket.getOutputStream().write(("HTTP/1.1 $status\r\n" + headers +
                            "Content-Length: 0\r\nConnection: close\r\n\r\n").toByteArray())
                    }
                }
            }
            try {
                block(URL("http://127.0.0.1:${server.localPort}/feed"), requests)
            } finally {
                server.close()
                worker.join(5_000)
            }
        }
    }
}
