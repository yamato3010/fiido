package com.yamato3010.fiido

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedCacheStorageTest {
    @Test
    fun readAndFreshnessChangesDoNotRewriteArticleBodiesAndSurviveReload() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "feed-cache-${UUID.randomUUID()}")
        check(directory.mkdir())
        val wrapped = object : ContextWrapper(context) {
            override fun getFilesDir() = directory
        }
        try {
            val storage = FeedStorage(wrapped)
            val source = Source("Example", "https://example.com/feed")
            val initial = Library(sources = listOf(source), stories = listOf(
                Story("one", source.url, "Title", "https://example.com/article", "body".repeat(10_000), 1)
            ))
            storage.save(initial)
            val file = File(directory, "feeds.json")
            check(file.setLastModified(1_000_000))
            val read = initial.copy(stories = initial.stories.map { it.copy(read = true, saved = true) })
            storage.save(read)
            assertEquals(1_000_000L, file.lastModified())
            assertEquals(read, FeedStorage(wrapped).load())
            val checked = read.copy(feedSync = mapOf(source.url to FeedSync(source.url, "\"v1\"", checkedAt = 2_000_000)))
            storage.save(checked)
            assertEquals(1_000_000L, file.lastModified())
            assertEquals(checked, FeedStorage(wrapped).load())
            val updated = checked.copy(stories = checked.stories.map { it.copy(title = "Updated") })
            storage.save(updated)
            assertEquals(updated, FeedStorage(wrapped).load())
            val removed = updated.copy(sources = emptyList(), feedSync = emptyMap())
            storage.save(removed)
            assertEquals(removed, FeedStorage(wrapped).load())
        } finally { directory.deleteRecursively() }
    }
}
