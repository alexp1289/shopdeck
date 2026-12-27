/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.shopdeck.data.PinnedFolder
import org.shopdeck.system.toast

@Composable
fun HomeScreen(model: AppViewModel) {
    val context = LocalContext.current
    val pins by model.pins.pins.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<PinnedFolder?>(null) }

    Column {
        TopBar("ShopDeck", model) {
            IconButton({ model.open(Screen.Settings) }, Modifier.size(56.dp)) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings")
            }
        }
        ButtonBar {
            val card = model.sdCard
            val free = remember(card, model.refreshKey) { card?.root?.usableSpace ?: 0L }
            BigButton(
                if (card != null) "SD Card  •  ${formatSize(free)} free" else "No SD Card",
                enabled = card != null,
            ) { model.openSdCard() }
            BigButton("File Browser") { model.open(Screen.Storage) }
            if (Feature.RECENT in model.features) BigButton("Recent Reports") { model.open(Screen.Recent) }
            if (Feature.MEDIA in model.features) BigButton("Media Browser") { model.open(Screen.Media) }
            if (Feature.VAULT in model.features) BigButton("APK Vault") { model.open(Screen.Vault) }
            if (Feature.WIFI_DROP in model.features) BigButton("Wi-Fi Drop") { model.open(Screen.WifiDrop) }
            if (Feature.RECEIVE in model.features) BigButton("Scan to Receive") { model.open(Screen.Receive) }
            BigButton(if (editing) "Done Editing" else "Edit Pins", outlined = true) { editing = !editing }
        }

        if (pins.isEmpty()) {
            Text(
                "No pinned folders yet. Open a folder in File Browser, then tap \"Pin This Folder\".",
                Modifier.padding(24.dp).weight(1f),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(280.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(pins, key = { it.id }) { pin ->
                    val dir = pin.resolve(model.volumeRoots)
                    val available = remember(dir, model.refreshKey) { dir?.isDirectory == true }
                    Card(
                        Modifier.fillMaxWidth().heightIn(min = 112.dp).clickable(enabled = !editing) {
                            if (available) model.open(Screen.Folder(dir!!))
                            else context.toast("The folder is missing, or its SD card is not inserted.")
                        },
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                FolderGlyph(
                                    Modifier.size(52.dp),
                                    if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                )
                                Column {
                                    Text(
                                        pin.displayName,
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val volume = model.volumes.firstOrNull { it.id == pin.volumeId }
                                    Text(if (available) volume?.label.orEmpty() else "Not available")
                                }
                            }
                            if (editing) {
                                ButtonBar {
                                    BigButton("◀") { model.pins.move(pin.id, -1) }
                                    BigButton("▶") { model.pins.move(pin.id, 1) }
                                    BigButton("Rename") { renaming = pin }
                                    BigButton("Remove", outlined = true) { model.pins.remove(pin.id) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { pin ->
        TextDialog(
            title = "Display name",
            initial = pin.alias ?: pin.displayName,
            hint = "The folder on disk is not renamed. Leave empty to use its own name.",
            onDismiss = { renaming = null },
        ) {
            model.pins.rename(pin.id, it)
            renaming = null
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
