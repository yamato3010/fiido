package com.yamato3010.fiido

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FolderStorageTest {
    @Test
    fun migratesCategoriesAndKeepsSubscriptionsWhenDeletingFolder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "fiido-folders-${UUID.randomUUID()}")
        check(directory.mkdir())
        try {
            val storage = FeedStorage(object : ContextWrapper(context) {
                override fun getFilesDir(): File = directory
            })
            File(directory, "feeds.json").writeText(
                """
                {
                  "sources": [["Example", "https://example.com/feed", "ニュース"]],
                  "stories": [["id", "https://example.com/feed", "Title", "", "Body", 0, true, true]]
                }
                """.trimIndent()
            )
            val migrated = storage.load()
            assertEquals(listOf("ニュース"), migrated.folders)
            assertEquals("ニュース", migrated.sources.single().folder)

            val renamed = migrated.withFolder("空のフォルダ").renameFolder("ニュース", "読む")
            storage.save(renamed)
            assertEquals(renamed, storage.load())

            val deleted = storage.load().deleteFolder("読む")
            storage.save(deleted)
            val reloaded = storage.load()
            assertEquals(listOf("空のフォルダ"), reloaded.folders)
            assertEquals(migrated.sources.single().copy(folder = null), reloaded.sources.single())
            assertEquals(migrated.stories, reloaded.stories)
        } finally {
            directory.deleteRecursively()
        }
    }
}
