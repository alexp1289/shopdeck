/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            if (Feature.WIFI_DROP in model.features) {
                ToolbarAction("Wi-Fi Drop", Glyphs.WifiDrop) { model.open(Screen.WifiDrop) }
            }
            if (Feature.RECEIVE in model.features) {
                ToolbarAction("Scan to Receive", Glyphs.Scan) { model.open(Screen.Receive) }
            }
            Spacer(Modifier.weight(1f))
            ToolbarAction("Settings", Icons.Rounded.Settings) { model.open(Screen.Settings) }
        }
    }
}

@Composable
private fun ToolbarAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .widthIn(min = 72.dp, max = 140.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

/** A pinned folder while editing: reorder, rename or remove it. */
@Composable
fun PinEditor(model: AppViewModel, pin: PinnedFolder, onRename: () -> Unit) {
    Column(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(pin.displayName, style = MaterialTheme.typography.titleMedium)
        ButtonBar {
            BigButton("◀") { model.pins.move(pin.id, -1) }
            BigButton("▶") { model.pins.move(pin.id, 1) }
            BigButton("Rename", onClick = onRename)
            BigButton("Remove", outlined = true) { model.pins.remove(pin.id) }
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
