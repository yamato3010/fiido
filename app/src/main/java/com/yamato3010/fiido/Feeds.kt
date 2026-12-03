package com.yamato3010.fiido

import android.content.Context
import android.text.Html
import android.util.AtomicFile
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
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

internal data class FeedSync(
    val url: String,
    val etag: String? = null,
    val lastModified: String? = null,
    val checkedAt: Long = 0
) {
    fun isRecent(now: Long): Boolean = checkedAt > 0 && now >= checkedAt && now - checkedAt < 15 * 60_000L
}

internal data class FeedUpdate(val source: Source, val stories: List<Story>?, val sync: FeedSync)

internal data class Library(
    val sources: List<Source> = emptyList(),
    val stories: List<Story> = emptyList(),
    val folders: List<String> = emptyList(),
    val reminders: List<FeedReminder> = emptyList(),
    val feedSync: Map<String, FeedSync> = emptyMap()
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
    private val stateFile = AtomicFile(File(context.filesDir, "story-state.json"))
    private val syncFile = AtomicFile(File(context.filesDir, "feed-sync.json"))
    private var lastSaved: Library? = null

    fun load(): Library = synchronized(lock) { readLibrary().also { lastSaved = it } }

    private fun readLibrary(): Library = runCatching {
        val data = JSONObject(file.readFully().decodeToString())
        val sources = data.getJSONArray("sources")
        val stories = data.getJSONArray("stories")
        val flags = readJson(stateFile)
        val sync = readJson(syncFile) ?: data.optJSONObject("feedSync")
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
                val state = flags?.optJSONArray(row.getString(0))
                Story(row.getString(0), row.getString(1), row.getString(2), row.getString(3),
                    row.getString(4), row.getLong(5), state?.optBoolean(0, row.getBoolean(6)) ?: row.getBoolean(6),
                    state?.optBoolean(1, row.getBoolean(7)) ?: row.getBoolean(7),
                    images?.let { urls -> List(urls.length()) { urls.getString(it) } }.orEmpty())
            },
            (folderNames + subscriptions.mapNotNull { it.folder }).distinct(),
            reminders,
            sync?.let { metadata ->
                metadata.keys().asSequence().mapNotNull { key ->
                    runCatching {
                        val row = metadata.getJSONObject(key)
                        key to FeedSync(row.getString("url"), row.optString("etag").ifEmpty { null },
                            row.optString("lastModified").ifEmpty { null }, row.optLong("checkedAt"))
                    }.getOrNull()
                }.toMap()
            }.orEmpty()
        )
    }.getOrDefault(Library())

    fun save(library: Library) = synchronized(lock) {
        val previous = lastSaved ?: readLibrary()
        // Article bodies are large. Read/bookmark and freshness changes get small
        // sidecar files. Existing feeds.json files need no migration step.
        val contentChanged = previous.copy(stories = previous.stories.map { it.copy(read = false, saved = false) },
            feedSync = emptyMap()) != library.copy(stories = library.stories.map { it.copy(read = false, saved = false) },
            feedSync = emptyMap())
        if (contentChanged || !file.baseFile.exists()) writeContent(library)
        val previousFlags = previous.stories.associate { it.id to (it.read to it.saved) }
        if (previousFlags != library.stories.associate { it.id to (it.read to it.saved) }) {
            val flags = JSONObject()
            library.stories.forEach { flags.put(it.id, JSONArray(listOf(it.read, it.saved))) }
            writeJson(stateFile, flags)
        }
        if (previous.feedSync != library.feedSync) {
            val sync = JSONObject()
            library.feedSync.filterKeys { url -> library.sources.any { it.url == url } }.forEach { (url, state) ->
                sync.put(url, JSONObject().put("url", state.url).put("etag", state.etag)
                    .put("lastModified", state.lastModified).put("checkedAt", state.checkedAt))
            }
            // Validators are committed after content, so a failed content write can
            // never cause a later 304 to hide articles that were not saved.
            writeJson(syncFile, sync)
        }
        lastSaved = library
    }

    private fun readJson(file: AtomicFile): JSONObject? = runCatching {
        JSONObject(file.readFully().decodeToString())
    }.getOrNull()

    private fun writeContent(library: Library) {
        val data = JSONObject()
            .put("folders", JSONArray(library.folders))
            .put("reminders", JSONArray(library.reminders.map { JSONArray(listOf(it.id, it.title, it.dueAt)) }))
            .put("sources", JSONArray(library.sources.map { JSONArray(listOf(it.title, it.url, it.folder)) }))
            .put("stories", JSONArray(library.stories.map {
                JSONArray(listOf(it.id, it.source, it.title, it.link, it.body, it.date, it.read, it.saved,
                    JSONArray(it.images)))
            }))
        writeJson(file, data)
    }

    private fun writeJson(file: AtomicFile, data: JSONObject) {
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

    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(input: String, folder: String? = null): Pair<Source, List<Story>> {
        val update = fetchUpdate(Source("", input, folder))
        return update.source to checkNotNull(update.stories)
    }

    suspend fun fetchUpdate(source: Source, previous: FeedSync? = null): FeedUpdate = withContext(Dispatchers.IO) {
        val address = (previous?.url ?: source.url).trim().let { if ("://" in it) it else "https://$it" }
        val page = URL(address)
        var response = downloadHttp(youtubeChannelFeed(page) ?: page, validators = previous)
        if (response.notModified) {
            return@withContext FeedUpdate(source, null, response.sync(previous))
        }
        var content = decode(response)
        if (content.take(2048).contains(Regex("<(?:!doctype\\s+html|html)\\b", RegexOption.IGNORE_CASE))) {
            val href = Regex("<link\\b[^>]+>", RegexOption.IGNORE_CASE).findAll(content)
                .map { it.value }.firstNotNullOfOrNull { tag ->
                    if (tag.contains("application/rss+xml", ignoreCase = true) ||
                        tag.contains("application/atom+xml", ignoreCase = true))
                        Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                            .find(tag)?.groupValues?.get(1)
                    else null
                } ?: error("このページのRSSまたはAtomフィードが見つかりません")
            response = downloadHttp(URL(response.url, href.replace("&amp;", "&")))
            content = decode(response)
        }
        val (resolved, stories) = parse(response.url, content, source.folder)
        FeedUpdate(resolved, stories, response.sync())
    }

    private fun decode(response: HttpPage): String {
        val declared = response.charset
            ?: Regex("""<\?xml[^>]*encoding=["']([^"']+)""")
                .find(String(response.bytes, 0, minOf(response.bytes.size, 180), Charsets.US_ASCII))?.groupValues?.get(1)
        return response.bytes.toString(declared?.let { charset(it) } ?: Charsets.UTF_8)
    }

    internal suspend fun downloadHttp(
        url: URL, htmlOnly: Boolean = false, validators: FeedSync? = null
    ): HttpPage {
        var current = url
        repeat(6) {
            require(current.protocol in setOf("http", "https")) { "HTTPまたはHTTPSのURLを入力してください" }
            val request = Request.Builder().url(current)
                .header("User-Agent", "Fiido/1.0 (Android RSS reader)")
            if (current.toString() == validators?.url) {
                validators.etag?.let { request.header("If-None-Match", it) }
                validators.lastModified?.let { request.header("If-Modified-Since", it) }
            }
            val page = execute(request.build(), htmlOnly)
            if (page.location != null) {
                val next = URL(current, page.location)
                check(current.protocol != "https" || next.protocol != "http") {
                    "HTTPSからHTTPへのリダイレクトは読み込めません"
                }
                current = next
            } else {
                check(!page.notModified || current.toString() == validators?.url &&
                    (validators.etag != null || validators.lastModified != null)) { "予期しないHTTP 304です" }
                return page
            }
        }
        error("リダイレクトの回数が多すぎます")
    }

    private suspend fun execute(request: Request, htmlOnly: Boolean): HttpPage = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { continuation.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val page = response.use {
                        val url = it.request.url.toUrl()
                        if (it.code in setOf(300, 301, 302, 303, 307, 308)) {
                            val location = it.header("Location")?.takeIf(String::isNotBlank)
                                ?: error("リダイレクト先が見つかりません (HTTP ${it.code})")
                            return@use HttpPage(url, location = location)
                        }
                        val cacheable = it.headers.values("Cache-Control").joinToString(",")
                            .split(',').none { directive -> directive.trim().equals("no-store", true) }
                        if (it.code == 304) return@use HttpPage(url, notModified = true,
                            etag = it.header("ETag"), lastModified = it.header("Last-Modified"), cacheable = cacheable)
                        check(it.isSuccessful) { "HTTP ${it.code}" }
                        val body = checkNotNull(it.body)
                        val type = body.contentType()
                        if (htmlOnly && type != null) {
                            check("${type.type}/${type.subtype}" in setOf("text/html", "application/xhtml+xml")) {
                                "HTMLページではありません"
                            }
                        }
                        val bytes = body.byteStream().use { input ->
                            val output = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                check(output.size() + size <= 8_000_000) { "フィードのサイズが大きすぎます" }
                                output.write(buffer, 0, size)
                            }
                            output.toByteArray()
                        }
                        HttpPage(url, bytes, type?.charset()?.name(), etag = it.header("ETag"),
                            lastModified = it.header("Last-Modified"), cacheable = cacheable)
                    }
                    continuation.resume(page)
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            }
        })
    }

    internal data class HttpPage(
        val url: URL, val bytes: ByteArray = byteArrayOf(), val charset: String? = null,
        val notModified: Boolean = false, val etag: String? = null, val lastModified: String? = null,
        val cacheable: Boolean = true, val location: String? = null
    ) {
        fun sync(previous: FeedSync? = null) = FeedSync(url.toString(),
            if (cacheable) etag ?: previous?.etag else null,
            if (cacheable) lastModified ?: previous?.lastModified else null, System.currentTimeMillis())
    }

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
