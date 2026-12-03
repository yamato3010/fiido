package com.yamato3010.fiido

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class GoogleNewsFeedsTest {
    @Test
    fun japaneseQueryKeepsOperatorsAndCannotInjectUrlParameters() {
        val query = "\"生成 AI\" site:example.com C++ & hl=en #ニュース"
        val url = googleNewsFeedUrl("  $query  ").toHttpUrl()
        assertEquals("https", url.scheme)
        assertEquals("news.google.com", url.host)
        assertEquals("/rss/search", url.encodedPath)
        assertEquals(query, url.queryParameter("q"))
        assertEquals(listOf("ja"), url.queryParameterValues("hl"))
        assertEquals("JP", url.queryParameter("gl"))
        assertEquals("JP:ja", url.queryParameter("ceid"))
        assertNull(url.fragment)
    }

    @Test
    fun englishEditionUsesConsistentLanguageAndRegion() {
        val url = googleNewsFeedUrl("Android", GoogleNewsEdition.UnitedStates).toHttpUrl()
        assertEquals("Android", url.queryParameter("q"))
        assertEquals("en-US", url.queryParameter("hl"))
        assertEquals("US", url.queryParameter("gl"))
        assertEquals("US:en", url.queryParameter("ceid"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyQueryIsRejected() {
        googleNewsFeedUrl(" \n ")
    }
}
