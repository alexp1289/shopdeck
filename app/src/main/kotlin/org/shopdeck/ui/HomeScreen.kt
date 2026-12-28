/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.shopdeck.data.PinnedFolder

/** Actions that are not category tiles, with Settings held at the far right. */
@Composable
fun HomeToolbar(model: AppViewModel) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        // Each action gets an equal share of the width, so they stay evenly spaced even if one is turned off.
        Row(Modifier.fillMaxWidth()) {
            val share = Modifier.weight(1f)
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            if (Feature.WIFI_DROP in model.features) {
                ToolbarAction("Wi-Fi Drop", Glyphs.WifiDrop, quiet, share) { model.open(Screen.WifiDrop) }
            }
            if (Feature.RECEIVE in model.features) {
                ToolbarAction("Scan to Receive", Glyphs.Scan, quiet, share) { model.open(Screen.Receive) }
            }
            ToolbarAction("Settings", Icons.Filled.Settings, MaterialTheme.colorScheme.primary, share) {
                model.open(Screen.Settings)
            }
        }
    }
}

@Composable
private fun ToolbarAction(label: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = color)
        Text(label, color = color, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

/** A pinned folder while editing: reorder, rename or remove it. */
@Composable
fun PinEditor(model: AppViewModel, pin: PinnedFolder, onRename: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(pin.displayName, style = MaterialTheme.typography.titleMedium)
        ButtonBar {
            BigButton("◀") { model.pins.move(pin.id, -1) }
            BigButton("▶") { model.pins.move(pin.id, 1) }
            BigButton("Rename", onClick = onRename)
            BigButton("Remove Shortcut", outlined = true) { model.pins.remove(pin.id) }
        }
    }
}

@Composable
fun TextDialog(
    title: String,
    initial: String,
    hint: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(text, { text = it }, singleLine = true)
                Text(hint)
            }
        },
        confirmButton = { BigButton("Save") { onConfirm(text) } },
        dismissButton = { BigButton("Cancel", outlined = true, onClick = onDismiss) },
    )
}
