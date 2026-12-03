package com.yamato3010.fiido

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ArticleTextCacheTest {
    @Test
    fun survivesRecreationAndExpiresWithoutExtendingLifetimeOnRead() {
        val directory = Files.createTempDirectory("fiido-text").toFile()
        var now = 1_000_000L
        try {
            val cache = ArticleTextCache(directory, { now }, lifetime = 1_000)
            cache.put("https://example.com/a", "本文")
            now += 999
            assertEquals("本文", ArticleTextCache(directory, { now }, lifetime = 1_000).get("https://example.com/a"))
            now += 1
            assertNull(cache.get("https://example.com/a"))
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally { directory.deleteRecursively() }
    }

    @Test
    fun boundsDiskUsageAndKeepsDifferentUrlsSeparate() {
        val directory = Files.createTempDirectory("fiido-text").toFile()
        var now = 1_000_000L
        try {
            val cache = ArticleTextCache(directory, { now }, maxBytes = 6)
            cache.put("https://example.com/a", "first")
            now += 1
            cache.put("https://example.com/b", "second")
            assertNull(cache.get("https://example.com/a"))
            assertEquals("second", cache.get("https://example.com/b"))
            cache.put("https://example.com/c", "too large")
            assertNull(cache.get("https://example.com/c"))
            assertTrue(directory.listFiles().orEmpty().sumOf { it.length() } <= 6)
        } finally { directory.deleteRecursively() }
    }
}
