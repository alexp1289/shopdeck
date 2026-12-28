/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import org.shopdeck.storage.SortOrder

/**
 * The folder view's single row of actions: Sort, Search, Select, New Folder and Add Favorite. It scrolls on
 * narrow screens. [paste], when there is something to paste here, stays in view at the right.
 */
@Composable
fun FolderToolbar(
    model: AppViewModel,
    searching: Boolean,
    onSearch: () -> Unit,
    selecting: Boolean,
    onSelect: () -> Unit,
    canCreate: Boolean,
    onNewFolder: () -> Unit,
    /** Null when the folder is already pinned. */
    onPin: (() -> Unit)?,
    canPin: Boolean,
    paste: (@Composable () -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SortAction(model)
            ToolbarButton("Search", Icons.Filled.Search, active = searching, onClick = onSearch)
            ToolbarButton("Select", Glyphs.Select, active = selecting, onClick = onSelect)
            ToolbarButton("New Folder", Glyphs.NewFolder, enabled = canCreate, onClick = onNewFolder)
            if (onPin != null) ToolbarButton("Add Favorite", Glyphs.Shortcut, enabled = canPin, onClick = onPin)
        }
        paste?.invoke()
    }
}

/** Paste (or Move) and a way to empty the clipboard. */
@Composable
fun PasteActions(verb: String, count: Int, onPaste: () -> Unit, onClear: () -> Unit) {
    Row {
        ToolbarButton("$verb ($count)", Glyphs.Paste, active = true, onClick = onPaste)
        ToolbarButton("Clear", Icons.Filled.Clear, onClick = onClear)
    }
}

/** A small icon over a short label, at least 48dp each way. */
@Composable
private fun ToolbarButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = when {
        !enabled -> colors.outlineVariant
        active -> colors.onSecondaryContainer
        else -> colors.primary
    }
    Column(
        Modifier.clip(RoundedCornerShape(12.dp))
            .background(if (active) colors.secondaryContainer else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 52.dp)
            .widthIn(min = 60.dp)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = tint)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) colors.onSurface else colors.outline,
            maxLines = 1,
        )
    }
}

@Composable
private fun SortAction(model: AppViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        ToolbarButton("Sort", Glyphs.Sort) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(order.label) },
                    onClick = {
                        model.updateSortOrder(order)
                        open = false
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                    trailingIcon = if (order == model.sortOrder) {
                        { Icon(Icons.Filled.Check, "Selected") }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
