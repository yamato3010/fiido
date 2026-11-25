package com.yamato3010.fiido

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.net.URI

internal data class OpmlSubscriptions(val sources: List<Source>, val invalid: Int)

internal fun readOpml(input: InputStream): OpmlSubscriptions {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(input, null)
    val sources = mutableListOf<Source>()
    val folders = mutableListOf<String?>()
    var inBody = false
    var foundBody = false
    var invalid = 0
    while (true) {
        when (parser.nextToken()) {
            XmlPullParser.DOCDECL -> error("DOCTYPEは使用できません")
            XmlPullParser.START_TAG -> when {
                parser.depth == 1 -> require(parser.name == "opml")
                parser.depth == 2 && parser.name == "body" -> {
                    require(!foundBody)
                    inBody = true
                    foundBody = true
                }
                inBody && parser.name == "outline" && parser.depth == folders.size + 3 -> {
                    val address = parser.getAttributeValue(null, "xmlUrl")?.trim()
                    val title = parser.getAttributeValue(null, "title")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: parser.getAttributeValue(null, "text")?.trim()?.takeIf { it.isNotEmpty() }
                    if (address != null) {
                        val uri = runCatching { URI(address) }.getOrNull()
                        if (uri?.scheme?.lowercase() in setOf("http", "https") && !uri?.host.isNullOrEmpty()) {
                            val path = folders.filterNotNull().joinToString(" / ").ifEmpty { null }
                            sources += Source(title ?: address, address, path)
                        } else {
                            invalid++
                        }
                    }
                    folders += title.takeIf { address == null }
                }
            }
            XmlPullParser.END_TAG -> when {
                inBody && parser.depth == 2 -> inBody = false
                inBody && parser.depth == folders.size + 2 -> folders.removeAt(folders.lastIndex)
            }
            XmlPullParser.END_DOCUMENT -> {
                require(foundBody)
                return OpmlSubscriptions(sources, invalid)
            }
        }
    }
}
