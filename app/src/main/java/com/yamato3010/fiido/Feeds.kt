package com.yamato3010.fiido

import android.content.Context
import android.text.Html
import android.util.AtomicFile
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class Source(val title: String, val url: String, val category: String = "その他")
internal data class Story(
    val id: String, val source: String, val title: String, val link: String,
    val body: String, val date: Long, val read: Boolean = false, val saved: Boolean = false
)
internal data class Library(val sources: List<Source> = emptyList(), val stories: List<Story> = emptyList())

internal val recommendations = listOf(
    Source("はてなブックマーク 人気エントリー", "https://b.hatena.ne.jp/hotentry/all.rss", "ニュース"),
    Source("Publickey", "https://www.publickey1.jp/atom.xml", "テクノロジー"),
    Source("Google Developers Japan", "https://developers-jp.googleblog.com/feeds/posts/default", "テクノロジー"),
    Source("The Verge", "https://www.theverge.com/rss/index.xml", "テクノロジー"),
    Source("NASA", "https://www.nasa.gov/news-release/feed/", "サイエンス")
)

internal class FeedStorage(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "feeds.json"))

    fun load(): Library = runCatching {
        val data = JSONObject(file.readFully().decodeToString())
        val sources = data.getJSONArray("sources")
        val stories = data.getJSONArray("stories")
        Library(
            List(sources.length()) { i ->
                val row = sources.getJSONArray(i)
                Source(row.getString(0), row.getString(1), row.getString(2))
            },
            List(stories.length()) { i ->
                val row = stories.getJSONArray(i)
                Story(row.getString(0), row.getString(1), row.getString(2), row.getString(3),
                    row.getString(4), row.getLong(5), row.getBoolean(6), row.getBoolean(7))
            }
        )
    }.getOrDefault(Library())

    fun save(library: Library) {
        val data = JSONObject()
            .put("sources", JSONArray(library.sources.map { JSONArray(listOf(it.title, it.url, it.category)) }))
            .put("stories", JSONArray(library.stories.map {
                JSONArray(listOf(it.id, it.source, it.title, it.link, it.body, it.date, it.read, it.saved))
            }))
        val stream = file.startWrite()
        try {
            stream.write(data.toString().encodeToByteArray())
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }
}

internal object FeedClient {
    suspend fun fetch(input: String, category: String): Pair<Source, List<Story>> = withContext(Dispatchers.IO) {
        val address = input.trim().let { if ("://" in it) it else "https://$it" }
        val (resolved, content) = download(URL(address))
        if (content.take(2048).contains(Regex("<(?:!doctype\\s+html|html)\\b", RegexOption.IGNORE_CASE))) {
            val href = Regex("<link\\b[^>]+>", RegexOption.IGNORE_CASE).findAll(content)
                .map { it.value }.firstNotNullOfOrNull { tag ->
                    if (tag.contains("application/rss+xml", ignoreCase = true) ||
                        tag.contains("application/atom+xml", ignoreCase = true))
                        Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                            .find(tag)?.groupValues?.get(1)
                    else null
                } ?: error("このページのRSSまたはAtomフィードが見つかりません")
            val (feedUrl, xml) = download(URL(resolved, href.replace("&amp;", "&")))
            parse(feedUrl, xml, category)
        } else {
            parse(resolved, content, category)
        }
    }

    private fun download(url: URL): Pair<URL, String> {
        val connection = url.openConnection() as? java.net.HttpURLConnection
            ?: error("HTTPまたはHTTPSのURLを入力してください")
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("User-Agent", "Fiido/1.0 (Android RSS reader)")
        try {
            check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var size = input.read(buffer)
                while (size > 0) {
                    check(output.size() + size <= 8_000_000) { "フィードのサイズが大きすぎます" }
                    output.write(buffer, 0, size)
                    size = input.read(buffer)
                }
                output.toByteArray()
            }
            val declared = Regex("charset=([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
                .find(connection.contentType.orEmpty())?.groupValues?.get(1)
                ?: Regex("""<\?xml[^>]*encoding=["']([^"']+)""")
                    .find(String(bytes, 0, minOf(bytes.size, 180), Charsets.US_ASCII))?.groupValues?.get(1)
            return connection.url to bytes.toString(declared?.let { charset(it) } ?: Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(url: URL, xml: String, category: String): Pair<Source, List<Story>> {
        val parser = Xml.newPullParser()
        parser.setInput(xml.reader())
        var title = url.host
        var entryDepth = 0
        var fieldDepth = 0
        var field = ""
        val value = StringBuilder()
        val values = mutableMapOf<String, String>()
        val stories = mutableListOf<Story>()
        val sourceUrl = url.toString()
        var event = parser.next()
        while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) event = parser.next()
        require(parser.name?.substringAfter(':')?.lowercase(Locale.ROOT) in setOf("rss", "feed", "rdf")) {
            "RSSまたはAtomフィードを読み込めませんでした"
        }
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.substringAfter(':')
                    if (entryDepth == 0 && name in setOf("item", "entry")) {
                        entryDepth = parser.depth
                        values.clear()
                    } else if (fieldDepth == 0 && (parser.depth == entryDepth + 1 && entryDepth > 0 ||
                            entryDepth == 0 && parser.depth in 2..3 && name == "title")) {
                        fieldDepth = parser.depth
                        field = name
                        value.clear()
                        if (field == "link") {
                            val rel = parser.getAttributeValue(null, "rel")
                            if (rel == null || rel == "alternate") {
                                value.append(parser.getAttributeValue(null, "href").orEmpty())
                            }
                        }
                    } else if (fieldDepth > 0 && name in setOf("p", "br", "div", "li")) {
                        value.append('\n')
                    }
                }
                XmlPullParser.TEXT -> if (fieldDepth > 0) value.append(parser.text)
                XmlPullParser.END_TAG -> {
                    if (fieldDepth == parser.depth) {
                        val text = value.toString().trim()
                        if (entryDepth == 0 && text.isNotBlank()) title = plain(text)
                        if (entryDepth > 0 && text.isNotBlank()) values.putIfAbsent(field, text)
                        fieldDepth = 0
                    }
                    if (entryDepth == parser.depth) {
                        val headline = plain(values["title"].orEmpty())
                        val link = values["link"]?.let { runCatching { URL(url, it) }.getOrNull() }
                            ?.takeIf { it.protocol in setOf("http", "https") }?.toString().orEmpty()
                        val date = values["published"] ?: values["pubDate"] ?: values["updated"] ?: values["date"]
                        val id = values["guid"] ?: values["id"] ?: link.ifBlank { "$headline/$date" }
                        val body = values["encoded"] ?: values["content"] ?: values["description"] ?: values["summary"]
                        if (headline.isNotBlank()) {
                            stories += Story("$sourceUrl#$id", sourceUrl, headline, link, plain(body.orEmpty()).take(40_000), parseDate(date))
                        }
                        entryDepth = 0
                    }
                }
            }
            event = parser.next()
        }
        return Source(title, sourceUrl, category) to stories.distinctBy { it.id }.take(100)
    }

    private fun plain(value: String): String =
        Html.fromHtml(value, Html.FROM_HTML_MODE_COMPACT).toString()
            .replace("\uFFFC", "").replace(Regex("\n{3,}"), "\n\n").trim()

    private fun parseDate(value: String?): Long {
        if (value == null) return 0
        val normalized = value.trim().replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
            .replace(Regex("Z$"), "+0000")
        val formats = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss.SSSZ", "yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd")
        return formats.firstNotNullOfOrNull { pattern ->
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(normalized)?.time
            }.getOrNull()
        } ?: 0
    }
}
