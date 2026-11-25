package com.yamato3010.fiido

import org.junit.Assert.assertEquals
import org.junit.Test

class FeedStoryCardTest {
    @Test
    fun textArticlesGroupBySourceAndDayUpToThreeWhileImagesStaySeparate() {
        val today = 1_800_000_000_000L
        val yesterday = today - 86_400_000
        val first = story("first", today)
        val otherSource = story("other", today, source = "other-feed")
        val image = story("image", today).copy(images = listOf("https://example.com/image.png"))
        val second = story("second", today)
        val third = story("third", today)
        val fourth = story("fourth", today)
        val older = story("older", yesterday)

        assertEquals(
            listOf(listOf(first, second, third), listOf(otherSource), listOf(image), listOf(fourth), listOf(older)),
            groupFeedStories(listOf(first, otherSource, image, second, third, fourth, older))
        )
    }

    private fun story(id: String, date: Long, source: String = "feed") =
        Story(id, source, id, "", "", date)
}
