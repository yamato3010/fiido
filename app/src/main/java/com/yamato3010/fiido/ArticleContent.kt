package com.yamato3010.fiido

import android.text.Html
import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.safety.Safelist
import java.net.URL

internal suspend fun fetchArticleText(context: Context, link: String): String? = withContext(Dispatchers.IO) {
    val cache = ArticleTextCache(File(context.cacheDir, "article-text"))
    cache.get(link)?.let { return@withContext it }
    val page = FeedClient.downloadHttp(URL(link), htmlOnly = true)
    val document = page.bytes.inputStream().use {
        Jsoup.parse(it, page.charset, page.url.toString())
    }
    val html = articleBodyHtml(document) ?: return@withContext null
    Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim().takeIf(String::isNotEmpty)
        ?.also { if (page.cacheable) cache.put(link, it) }
}

internal fun articleBodyHtml(document: Document): String? {
    document.select(
        "script, style, noscript, template, nav, aside, footer, form, [hidden], [aria-hidden=true], " +
            "[role=navigation], [role=complementary], .comments, #comments, .related-posts"
    ).remove()

    val articles = document.select("article")
    val declaredBody = document.select("[itemprop~=articleBody]").singleOrNull()
    val conventionalBody = document.select(".entry-content, .article-body, .post-content")
        .singleOrNull()?.takeIf { articles.size <= 1 }
    val article = declaredBody ?: conventionalBody ?: articles.singleOrNull()
        ?: document.selectFirst("main, [role=main]")?.takeIf { articles.isEmpty() && it.select("p").size >= 2 }
        ?: return null
    if (article.text().isBlank()) return null

    return Jsoup.clean(article.html(), Safelist.none().addTags(
        "p", "div", "br", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "li", "pre", "code"
    ))
}
