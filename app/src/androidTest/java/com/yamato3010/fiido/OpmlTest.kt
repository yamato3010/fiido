package com.yamato3010.fiido

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpmlTest {
    @Test
    fun readsFeeeedAttributesAndNestedOutlines() {
        val opml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <opml version="1.0">
                <head><title>Exported from feeeed</title></head>
                <body>
                    <outline type="rss" xmlUrl="http://example.com/rss?a=1&amp;b=2"
                        text="代替名" title="日本語のニュース"></outline>
                    <outline text="ニュース">
                        <outline title="技術">
                            <outline xmlUrl="https://example.org/feed" text="記事"/>
                            <outline xmlUrl="file:///feed"/>
                        </outline>
                    </outline>
                    <outline xmlUrl="https://example.net/feed"/>
                </body>
            </opml>
        """.trimIndent()

        val result = readOpml(opml.byteInputStream())

        assertEquals(listOf(
            Source("日本語のニュース", "http://example.com/rss?a=1&b=2"),
            Source("記事", "https://example.org/feed", "ニュース / 技術"),
            Source("https://example.net/feed", "https://example.net/feed")
        ), result.sources)
        assertEquals(1, result.invalid)
    }

    @Test
    fun rejectsMalformedAndNonOpmlDocuments() {
        listOf(
            "<rss><body/></rss>",
            "<opml><head/></opml>",
            "<opml><body><outline xmlUrl='https://example.org/feed'/></opml>",
            "<!DOCTYPE opml><opml><body/></opml>"
        ).forEach { xml ->
            assertTrue(xml, runCatching { readOpml(xml.byteInputStream()) }.isFailure)
        }
    }
}
