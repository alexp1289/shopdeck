/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private fun glyph(path: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(addPathNodes(path), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black))
        .build()

/** The icons of the home screen. */
object Glyphs {
    val Phone = glyph("M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2zM7 5v13h10V5z")
    val SdCard = glyph(
        "M10 2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8zM9 5v4h2V5zM12 5v4h2V5zM15 5v4h2V5z",
    )
    val Usb = glyph("M8 2h8v6H8zM10 4v2h1V4zM13 4v2h1V4zM6 9h12v11a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2z")
    val Document = glyph("M6 2h8l6 6v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2zM7 12v2h10v-2zM7 16v2h7v-2z")
    val Image = glyph("M3 3h18v18H3zM5 5v14h14V5zM6 17l4-5 3 3 2-2 3 4z")
    val Video = glyph("M7 4l13 8-13 8z")
    val Apps = glyph(
        "M4 4h4v4H4zM10 4h4v4h-4zM16 4h4v4h-4zM4 10h4v4H4zM10 10h4v4h-4zM16 10h4v4h-4z" +
            "M4 16h4v4H4zM10 16h4v4h-4zM16 16h4v4h-4z",
    )
    val Recent = glyph("M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20zM12 4a8 8 0 1 1 0 16a8 8 0 1 1 0-16zM11 7h2v5h4v2h-6z")
    val WifiDrop = glyph("M12 4l8 8h-5v8H9v-8H4z")
    val Scan = glyph(
        "M3 3h7v7H3zM5 5v3h3V5zM14 3h7v7h-7zM16 5v3h3V5zM3 14h7v7H3zM5 16v3h3v-3zM14 14h3v3h-3zM18 18h3v3h-3z",
    )
    val Sort = glyph("M3 5h18v2H3zM6 11h12v2H6zM9 17h6v2H9z")
    val Select = glyph("M3 3h18v18H3zM5 5v14h14V5zM7 12l1.5-1.5 2.5 2.5 4.5-4.5L17 10l-6 6z")
    val NewFolder = glyph("M2 5h8l2 2h10v12H2zM13 9v3h-3v2h3v3h2v-3h3v-2h-3V9z")
    val Pin = glyph("M7 3h10v2h-1v6l3 3v2h-6v6h-2v-6H5v-2l3-3V5H7z")
    val Pause = glyph("M6 5h4v14H6zM14 5h4v14h-4z")
    val Rewind = glyph("M11.5 6v12L3 12zM21 6v12l-8.5-6z")
    val FastForward = glyph("M3 6l8.5 6L3 18zM12.5 6l8.5 6-8.5 6z")
    val Paste = glyph("M9 2h6v2h4v18H5V4h4zM9 6H7v14h10V6h-2v2H9z")
    val Bookmark = glyph("M6 3h12v18l-6-3-6 3zM8 5v13l4-2 4 2V5z")
}

data class HubItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val available: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
fun HubHeader(title: String, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        action()
    }
    HorizontalDivider()
}

/** One row of the two-column grid. */
@Composable
fun HubRow(left: HubItem, right: HubItem?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        HubTile(left, Modifier.weight(1f))
        if (right != null) HubTile(right, Modifier.weight(1f)) else Box(Modifier.weight(1f))
    }
}

@Composable
private fun HubTile(item: HubItem, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.clickable(onClick = item.onClick).heightIn(min = 80.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).background(
                if (item.available) colors.primaryContainer else colors.surfaceVariant,
                RoundedCornerShape(15.dp),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                item.icon,
                null,
                Modifier.size(26.dp),
                tint = if (item.available) colors.onPrimaryContainer else colors.outline,
            )
        }
        Column {
            Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.outline,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
