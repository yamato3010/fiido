package com.yamato3010.fiido

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal object FiidoIcons {
    val Menu = icon("Menu", "M4 6H20M4 12H20M4 18H20")
    val DynamicFeed = icon("DynamicFeed", "M8 4H20V16H8ZM4 8V20H16M11 8H17M11 12H15")
    val Explore = icon("Explore", "M12 2A10 10 0 1 1 12 22A10 10 0 1 1 12 2ZM16 8L14 14L8 16L10 10Z")
    val BookmarkBorder = icon("BookmarkBorder", "M6 4H18V20L12 16L6 20Z")
    val Bookmark = icon("Bookmark", "M6 4H18V20L12 16L6 20Z", filled = true)
    val Reminder = icon("Reminder", "M4 17H20L18 14V9C18 6 15 4 12 4S6 6 6 9V14ZM10 20H14")
    val Calendar = icon("Calendar", "M4 6H20V20H4ZM8 4V8M16 4V8M4 11H20M9 15H15")
    val More = icon("More", "M5 12H5.1M12 12H12.1M19 12H19.1")
    val Settings = icon("Settings", "M4 6H20M4 12H20M4 18H20M8 4V8M15 10V14M10 16V20")
    val Palette = icon("Palette", "M12 3C7 3 3 7 3 12S7 21 12 21H14C16 21 16 18 14 17C13 16 14 14 16 14H18C22 14 22 10 20 7C18 4 15 3 12 3ZM7 11H7.1M9 7H9.1M14 6H14.1M18 9H18.1")
    val Folder = icon("Folder", "M3 6H9L11 8H21V19H3Z")
    val Add = icon("Add", "M5 12H19M12 5V19")
    val Inbox = icon("Inbox", "M3 14L6 5H18L21 14V20H3ZM3 14H9L10 16H14L15 14H21")
    val RemoveCircleOutline = icon("RemoveCircleOutline", "M12 3A9 9 0 1 1 12 21A9 9 0 1 1 12 3ZM8 12H16")
    val ArrowForward = icon("ArrowForward", "M4 12H19M13 6L19 12L13 18", autoMirror = true)
    val ArrowBack = icon("ArrowBack", "M20 12H5M11 6L5 12L11 18", autoMirror = true)
    val Newspaper = icon("Newspaper", "M4 5H20V19H4ZM7 8H11V12H7ZM14 8H17M14 12H17M7 16H17")
    val Public = icon("Public", "M12 3A9 9 0 1 1 12 21A9 9 0 1 1 12 3ZM3 12H21M12 3A4 9 0 1 1 12 21A4 9 0 1 1 12 3Z")
    val Code = icon("Code", "M8 7L3 12L8 17M16 7L21 12L16 17")
    val Check = icon("Check", "M5 12L10 17L19 7")
    val FormatSize = icon("FormatSize", "M3 10H11M7 10V19M10 5H21M15.5 5V19")
    val Share = icon("Share", "M6 10A2 2 0 1 1 6 14A2 2 0 1 1 6 10ZM18 3A2 2 0 1 1 18 7A2 2 0 1 1 18 3ZM18 17A2 2 0 1 1 18 21A2 2 0 1 1 18 17ZM8 11L16 6M8 13L16 18")
    val OpenInNew = icon("OpenInNew", "M12 5H5V19H19V12M14 5H19V10M19 5L11 13", autoMirror = true)

    private fun icon(
        name: String,
        path: String,
        filled: Boolean = false,
        autoMirror: Boolean = false
    ): ImageVector {
        val ink = SolidColor(Color.Black)
        return ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror)
            .addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                fill = if (filled) ink else null,
                stroke = if (filled) null else ink,
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            .build()
    }
}
