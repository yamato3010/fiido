package com.yamato3010.fiido

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleContentTest {
    @Test
    fun prefersTheDeclaredArticleBodyAndKeepsParagraphs() {
        val page = Jsoup.parse(
            """
            <main><article>
              <h1>タイトル</h1>
              <div itemprop="articleBody"><p>最初の段落。</p><h2>見出し</h2><p>最後の段落。</p>
              <aside>関連記事</aside><div hidden>非表示</div><script>ignored()</script></div>
            </article></main>
            """.trimIndent()
        )

        val result = Jsoup.parseBodyFragment(checkNotNull(articleBodyHtml(page))).body()
        assertEquals("最初の段落。 見出し 最後の段落。", result.text())
        assertEquals(2, result.select("p").size)
    }

    @Test
    fun fallsBackOnListingOrClientRenderedPage() {
        assertNull(articleBodyHtml(Jsoup.parse("<main><article>Teaser A</article><article>Teaser B</article></main>")))
        assertNull(articleBodyHtml(Jsoup.parse("<main><script>renderContent()</script></main>")))
    }

    @Test
    fun extractsTheMainSectionWhenThereIsNoArticleElement() {
        val result = articleBodyHtml(Jsoup.parse("<main><p>Introduction</p><p>Conclusion</p></main>"))
        assertTrue(checkNotNull(result).contains("<p>Conclusion</p>"))
    }
}
