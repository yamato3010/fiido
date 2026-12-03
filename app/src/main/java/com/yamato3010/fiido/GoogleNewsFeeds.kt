package com.yamato3010.fiido

import okhttp3.HttpUrl.Companion.toHttpUrl

internal enum class GoogleNewsEdition(val label: String, val language: String, val country: String, val edition: String) {
    Japan("日本語", "ja", "JP", "JP:ja"),
    UnitedStates("英語", "en-US", "US", "US:en")
}

/** Google News search RSS, for reading news matching a query in a personal feed reader. */
internal fun googleNewsFeedUrl(query: String, edition: GoogleNewsEdition = GoogleNewsEdition.Japan): String {
    require(query.isNotBlank()) { "検索キーワードを入力してください" }
    return "https://news.google.com/rss/search".toHttpUrl().newBuilder()
        .addQueryParameter("q", query.trim())
        .addQueryParameter("hl", edition.language)
        .addQueryParameter("gl", edition.country)
        .addQueryParameter("ceid", edition.edition)
        .build().toString()
}
