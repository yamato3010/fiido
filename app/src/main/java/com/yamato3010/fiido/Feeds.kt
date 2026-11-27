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
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class Source(val title: String, val url: String, val folder: String? = null)
internal data class Story(
    val id: String, val source: String, val title: String, val link: String,
    val body: String, val date: Long, val read: Boolean = false, val saved: Boolean = false,
    val images: List<String> = emptyList()
)
internal data class FeedReminder(val id: String, val title: String, val dueAt: Long)

internal data class Library(
    val sources: List<Source> = emptyList(),
    val stories: List<Story> = emptyList(),
    val folders: List<String> = emptyList(),
    val reminders: List<FeedReminder> = emptyList()
) {
    fun withFolder(name: String?) =
        if (name == null || name in folders) this else copy(folders = folders + name)

    fun renameFolder(previous: String, name: String) = copy(
        folders = folders.map { if (it == previous) name else it },
        sources = sources.map { if (it.folder == previous) it.copy(folder = name) else it }
    )

    fun deleteFolder(name: String) = copy(
        folders = folders - name,
        sources = sources.map { if (it.folder == name) it.copy(folder = null) else it }
    )
}

internal val recommendations = listOf(
    Source("はてなブックマーク 人気エントリー", "https://b.hatena.ne.jp/hotentry/all.rss", "ニュース"),
    Source("Publickey", "https://www.publickey1.jp/atom.xml", "テクノロジー"),
    Source("Google Developers Japan", "https://developers-jp.googleblog.com/feeds/posts/default", "テクノロジー"),
    Source("The Verge", "https://www.theverge.com/rss/index.xml", "テクノロジー"),
    Source("NASA", "https://www.nasa.gov/news-release/feed/", "サイエンス")
)

internal class FeedStorage(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "feeds.json"))

    fun load(): Library = synchronized(lock) { readLibrary() }

    private fun readLibrary(): Library = runCatching {
        val data = JSONObject(file.readFully().decodeToString())
        val sources = data.getJSONArray("sources")
        val stories = data.getJSONArray("stories")
        val subscriptions = List(sources.length()) { i ->
            val row = sources.getJSONArray(i)
            val folder = if (row.isNull(2)) null else row.getString(2).trim().ifBlank { null }
            Source(row.getString(0), row.getString(1), folder)
        }
        val storedFolders = data.optJSONArray("folders")
        val folderNames = storedFolders?.let { names ->
            List(names.length()) { names.getString(it) }
        }.orEmpty()
        val storedReminders = data.optJSONArray("reminders")
        val reminders = List(storedReminders?.length() ?: 0) { i ->
            val row = checkNotNull(storedReminders).getJSONArray(i)
            FeedReminder(row.getString(0), row.getString(1), row.getLong(2))
        }
        Library(
            subscriptions,
            List(stories.length()) { i ->
                val row = stories.getJSONArray(i)
                val images = row.optJSONArray(8)
                Story(row.getString(0), row.getString(1), row.getString(2), row.getString(3),
                    row.getString(4), row.getLong(5), row.getBoolean(6), row.getBoolean(7),
                    images?.let { urls -> List(urls.length()) { urls.getString(it) } }.orEmpty())
            },
            (folderNames + subscriptions.mapNotNull { it.folder }).distinct(),
            reminders
        )
    }.getOrDefault(Library())

    fun save(library: Library) = synchronized(lock) {
        val data = JSONObject()
            .put("folders", JSONArray(library.folders))
            .put("reminders", JSONArray(library.reminders.map { JSONArray(listOf(it.id, it.title, it.dueAt)) }))
            .put("sources", JSONArray(library.sources.map { JSONArray(listOf(it.title, it.url, it.folder)) }))
            .put("stories", JSONArray(library.stories.map {
                JSONArray(listOf(it.id, it.source, it.title, it.link, it.body, it.date, it.read, it.saved,
                    JSONArray(it.images)))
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

    private companion object {
        val lock = Any()
    }
}

internal fun youtubeChannelFeed(url: URL): URL? {
    if (url.protocol !in setOf("http", "https") ||
        url.host.lowercase(Locale.ROOT) !in setOf("youtube.com", "www.youtube.com", "m.youtube.com")) return null
    val channelId = Regex("""^/channel/(UC[A-Za-z0-9_-]{22})(?:/|$)""").find(url.path)?.groupValues?.get(1)
        ?: return null
    return URL("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId")
}

internal object FeedClient {
    private const val MEDIA_NAMESPACE = "http://search.yahoo.com/mrss/"
    private val bodyFields = listOf("encoded", "content", "description", "summary")

    suspend fun fetch(input: String, folder: String? = null): Pair<Source, List<Story>> = withContext(Dispatchers.IO) {
        val address = input.trim().let { if ("://" in it) it else "https://$it" }
        val page = URL(address)
        val (resolved, content) = download(youtubeChannelFeed(page) ?: page)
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
            parse(feedUrl, xml, folder)
        } else {
            parse(resolved, content, folder)
        }
    }

    private fun download(url: URL): Pair<URL, String> {
        val response = downloadHttp(url)
        val declared = response.charset
            ?: Regex("""<\?xml[^>]*encoding=["']([^"']+)""")
                .find(String(response.bytes, 0, minOf(response.bytes.size, 180), Charsets.US_ASCII))?.groupValues?.get(1)
        return response.url to response.bytes.toString(declared?.let { charset(it) } ?: Charsets.UTF_8)
    }

    internal fun downloadHttp(url: URL, htmlOnly: Boolean = false): HttpPage {
        var current = url
        repeat(6) {
            require(current.protocol in setOf("http", "https")) { "HTTPまたはHTTPSのURLを入力してください" }
            val connection = current.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("User-Agent", "Fiido/1.0 (Android RSS reader)")
            try {
                val status = connection.responseCode
                if (status in setOf(300, 301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location")?.takeIf { it.isNotBlank() }
                        ?: error("リダイレクト先が見つかりません (HTTP $status)")
                    val next = URL(current, location)
                    check(current.protocol != "https" || next.protocol != "http") {
                        "HTTPSからHTTPへのリダイレクトは読み込めません"
                    }
                    current = next
                    return@repeat
                }
                check(status in 200..299) { "HTTP $status" }
                if (htmlOnly && connection.contentType != null) {
                    val mime = connection.contentType.substringBefore(';').trim().lowercase(Locale.ROOT)
                    check(mime in setOf("text/html", "application/xhtml+xml")) { "HTMLページではありません" }
                }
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
                return HttpPage(connection.url, bytes, declared)
            } finally {
                connection.disconnect()
            }
        }
        error("リダイレクトの回数が多すぎます")
    }

    internal data class HttpPage(val url: URL, val bytes: ByteArray, val charset: String?)

    internal fun parse(url: URL, xml: String, folder: String?): Pair<Source, List<Story>> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(xml.reader())
        val youtubeFeed = url.host == "www.youtube.com" && url.path == "/feeds/videos.xml"
        val blueskyFeed = url.host.equals("bsky.app", ignoreCase = true) &&
            url.path.startsWith("/profile/") && url.path.endsWith("/rss")
        var title = url.host
        var entryDepth = 0
        var fieldDepth = 0
        var field = ""
        val value = StringBuilder()
        val values = mutableMapOf<String, String>()
        val mediaImages = linkedSetOf<String>()
        val inlineImages = linkedSetOf<String>()
        val collectImage = Html.ImageGetter { src ->
            src?.let(inlineImages::add)
            null
        }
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
                        mediaImages.clear()
                        inlineImages.clear()
                    }
                    if (entryDepth > 0 && parser.depth > entryDepth) {
                        val type = parser.getAttributeValue(null, "type")
                        val isImage = type?.startsWith("image/", ignoreCase = true) == true
                        val image = when {
                            parser.namespace == MEDIA_NAMESPACE -> when {
                                name == "thumbnail" || name == "content" &&
                                    (isImage || parser.getAttributeValue(null, "medium") == "image") ->
                                    parser.getAttributeValue(null, "url")
                                else -> null
                            }
                            name == "enclosure" && isImage -> parser.getAttributeValue(null, "url")
                            name == "link" && isImage && parser.getAttributeValue(null, "rel") == "enclosure" ->
                                parser.getAttributeValue(null, "href")
                            else -> null
                        }
                        imageUrl(url, image)?.let(mediaImages::add)
                        if (name == "img" && fieldDepth > 0 && field in bodyFields) {
                            parser.getAttributeValue(null, "src")?.let(inlineImages::add)
                        }
                    }
                    if (fieldDepth == 0 && (entryDepth > 0 && (
                            parser.depth == entryDepth + 1 && !(youtubeFeed && name == "group") ||
                                youtubeFeed && parser.depth == entryDepth + 2 && name == "description"
                            ) ||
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
                        val link = values["link"]?.let { runCatching { URL(url, it) }.getOrNull() }
                            ?.takeIf { it.protocol in setOf("http", "https") }?.toString().orEmpty()
                        val date = values["published"] ?: values["pubDate"] ?: values["updated"] ?: values["date"]
                        val articleUrl = link.takeIf { it.isNotEmpty() }?.let(::URL) ?: url
                        val content = bodyFields.firstNotNullOfOrNull(values::get).orEmpty()
                        val body = if (blueskyFeed) content else plain(content, collectImage)
                        for (html in bodyFields.mapNotNull(values::get).distinct()) {
                            if ('<' in html && (blueskyFeed || html != content)) {
                                plain(html, collectImage)
                            }
                        }
                        val images = (inlineImages.mapNotNull { imageUrl(articleUrl, it) } + mediaImages).distinct()
                        val entryTitle = plain(values["title"].orEmpty())
                        val headline = entryTitle.ifBlank {
                            val firstLine = body.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                            if (firstLine.codePointCount(0, firstLine.length) > 80) {
                                firstLine.substring(0, firstLine.offsetByCodePoints(0, 80)) + "…"
                            } else {
                                firstLine.ifBlank {
                                    when {
                                        blueskyFeed && link.isNotBlank() -> "Bluesky の投稿"
                                        images.isNotEmpty() -> "画像付きの投稿"
                                        else -> ""
                                    }
                                }
                            }
                        }
                        val id = values["guid"] ?: values["id"] ?: link.ifBlank {
                            "${entryTitle.ifBlank { body.ifBlank { images.firstOrNull().orEmpty() } }}/$date"
                        }
                        if (headline.isNotBlank()) {
                            stories += Story("$sourceUrl#$id", sourceUrl, headline, link, body.take(40_000),
                                parseDate(date), images = images)
                        }
                        entryDepth = 0
                    }
                }
            }
            event = parser.next()
        }
        return Source(title, sourceUrl, folder) to stories.distinctBy { it.id }.take(100)
    }

    private fun imageUrl(base: URL, value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }?.let {
            runCatching { URL(base, it) }.getOrNull()
                ?.takeIf { candidate -> candidate.protocol in setOf("http", "https") && candidate.host.isNotBlank() }
                ?.toString()
        }

    private fun plain(value: String, imageGetter: Html.ImageGetter? = null): String =
        Html.fromHtml(value, Html.FROM_HTML_MODE_COMPACT, imageGetter, null).toString()
            .replace("\uFFFC", "").replace(Regex("\n{3,}"), "\n\n").trim()

    private fun parseDate(value: String?): Long {
        if (value == null) return 0
        val normalized = value.trim().replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
            .replace(Regex("Z$"), "+0000")
        val formats = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm Z", "dd MMM yyyy HH:mm Z",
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
