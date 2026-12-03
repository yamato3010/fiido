package com.yamato3010.fiido

import java.io.File
import java.security.MessageDigest

/** Extracted article text only. Cache failure must never prevent reading an article. */
internal class ArticleTextCache(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val maxBytes: Long = 10L * 1024 * 1024,
    private val lifetime: Long = 7L * 24 * 60 * 60 * 1000
) {
    fun get(url: String): String? = synchronized(lock) {
        runCatching {
            val file = file(url)
            val age = now() - file.lastModified()
            if (!file.isFile || age < 0 || age >= lifetime) {
                file.delete()
                null
            } else file.readText().takeIf(String::isNotBlank)
        }.getOrNull()
    }

    fun put(url: String, text: String) = synchronized(lock) {
        runCatching {
            val bytes = text.toByteArray(Charsets.UTF_8)
            if (bytes.size > maxBytes || text.isBlank()) return@runCatching
            check(directory.isDirectory || directory.mkdirs())
            val target = file(url)
            val temporary = File(directory, "${target.name}.tmp")
            temporary.writeBytes(bytes)
            check(temporary.renameTo(target))
            target.setLastModified(now())
            var size = 0L
            directory.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach {
                size += it.length()
                if (now() - it.lastModified() >= lifetime || size > maxBytes) it.delete()
            }
        }
        Unit
    }

    private fun file(url: String): File {
        val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$key.txt")
    }

    private companion object { val lock = Any() }
}
