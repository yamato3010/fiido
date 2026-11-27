package com.yamato3010.fiido

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.util.Calendar

internal fun groupFeedStories(stories: List<Story>): List<List<Story>> {
    val cards = mutableListOf<List<Story>>()
    val latestGroups = mutableMapOf<Pair<String, Int?>, MutableList<Story>>()
    val calendar = Calendar.getInstance()
    for (story in stories) {
        if (story.images.isNotEmpty()) {
            cards.add(listOf(story))
            continue
        }
        val day = story.date.takeIf { it > 0 }?.let {
            calendar.timeInMillis = it
            calendar.get(Calendar.YEAR) * 1000 + calendar.get(Calendar.DAY_OF_YEAR)
        }
        val key = story.source to day
        val group = latestGroups[key]
        if (group == null || group.size == 3) {
            val newGroup = mutableListOf(story)
            latestGroups[key] = newGroup
            cards.add(newGroup)
        } else {
            group.add(story)
        }
    }
    return cards
}

@Composable
internal fun FeedStoryCard(
    stories: List<Story>,
    sourceTitle: String?,
    onOpen: (Story, Rect?) -> Unit,
    onToggleSaved: (Story) -> Unit
) {
    val palette = MaterialTheme.colorScheme
    val single = stories.singleOrNull()
    val cardModifier = Modifier.fillMaxWidth()
    var cardCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Surface(
        modifier = if (single == null) cardModifier else cardModifier
            .onGloballyPositioned { cardCoordinates = it }
            .clickable(role = Role.Button) {
                onOpen(single, cardCoordinates?.takeIf { it.isAttached }?.boundsInRoot())
            },
        shape = MaterialTheme.shapes.medium,
        color = palette.surfaceContainer
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(palette.surfaceContainerHigh).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    sourceTitle.orEmpty(),
                    Modifier.weight(1f),
                    color = palette.primary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (single != null) FeedStoryTime(single.date)
            }
            for (story in stories) {
                if (story !== stories.first()) HorizontalDivider(color = palette.outlineVariant)
                val rowModifier = Modifier.fillMaxWidth()
                val articleModifier = if (single == null) {
                    var coordinates by remember(story.id) { mutableStateOf<LayoutCoordinates?>(null) }
                    rowModifier.onGloballyPositioned { coordinates = it }
                        .clickable(role = Role.Button) {
                            onOpen(story, coordinates?.takeIf { it.isAttached }?.boundsInRoot())
                        }
                } else {
                    rowModifier
                }
                Column(articleModifier.padding(bottom = 10.dp)) {
                    story.images.firstOrNull()?.let { FeedStoryPreview(it) }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                story.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (story.read) FontWeight.Medium else FontWeight.Bold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (single == null) FeedStoryTime(story.date)
                            val summary = remember(story.body) {
                                story.body.lineSequence().map(String::trim)
                                    .filter(String::isNotEmpty).take(3).joinToString(" ").take(320)
                            }
                            if (summary.isNotBlank() && summary != story.title) {
                                Text(
                                    summary,
                                    color = palette.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        BookmarkButton(story.saved) { onToggleSaved(story) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedStoryTime(date: Long) {
    if (date <= 0) return
    Text(
        DateUtils.getRelativeTimeSpanString(date, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun FeedStoryPreview(url: String) {
    var compact by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        val frame = if (compact) {
            Modifier.padding(start = 16.dp).size(84.dp)
        } else {
            Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(minOf(maxWidth / 1.8f, 260.dp))
        }
        AsyncImage(
            model = url,
            contentDescription = null,
            modifier = frame.clip(MaterialTheme.shapes.small),
            contentScale = ContentScale.Crop,
            onSuccess = { state ->
                val image = state.result.drawable
                compact = image.intrinsicWidth < 240 ||
                    image.intrinsicWidth.toFloat() / image.intrinsicHeight.coerceAtLeast(1) < 1.25f
            },
            onError = { failed = true }
        )
    }
}
