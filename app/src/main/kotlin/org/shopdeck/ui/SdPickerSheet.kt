/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import org.shopdeck.plural
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.shopdeck.storage.Restricted
import org.shopdeck.system.toast

/** Folder picker confined to the SD card. [onPaste] receives the chosen destination. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SdPickerSheet(
    model: AppViewModel,
    itemCount: Int,
    onDismiss: () -> Unit,
    onPaste: (File) -> Unit,
) {
    val context = LocalContext.current
    val card = model.sdCard
    var chosen by remember(card?.id) { mutableStateOf(card?.root) }
    var creating by remember { mutableStateOf(false) }
    val dir = chosen
    val restricted = dir != null && Restricted.isRestricted(dir)
    // Pairing the result with its folder keeps a stale listing from showing while the next loads.
    val loaded by produceState<Pair<File, List<File>?>?>(null, dir, model.refreshKey) {
        if (dir != null) {
            value = dir to withContext(Dispatchers.IO) {
                dir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name.lowercase() }
            }
        }
    }
    val current = loaded?.takeIf { it.first == dir }
    val usable = card?.writable == true && !restricted && current?.second != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f)) {
            Text(
                "Copy ${plural(itemCount, "Item")} to SD Card",
                Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            if (card == null || dir == null) {
                Notice("No SD card", "Insert a microSD card to continue.")
                BigButton("Close", Modifier.padding(16.dp), outlined = true, onClick = onDismiss)
                return@Column
            }
            Text(
                card.label + dir.path.removePrefix(card.root.path),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            ButtonBar {
                BigButton("Up", enabled = dir != card.root, outlined = true) { chosen = dir.parentFile }
                BigButton("New Folder", enabled = usable, outlined = true) { creating = true }
                ToggleChip("Verify Checksum", model.verifyChecksum) { model.updateVerifyChecksum(it) }
            }
            Column(Modifier.weight(1f)) {
                val folders = current?.second
                when {
                    restricted -> Notice(Restricted.MESSAGE, "Choose a different folder.")
                    current == null -> Text("Loading…", Modifier.padding(24.dp))
                    folders == null -> Notice("Cannot read this folder", "The SD card may have been removed.")
                    folders.isEmpty() -> Text("No subfolders here.", Modifier.padding(24.dp))
                    else -> LazyColumn {
                        items(folders, key = { it.path }) { folder ->
                            val blocked = Restricted.isRestricted(folder)
                            FileRow(
                                name = folder.name,
                                detail = if (blocked) Restricted.MESSAGE else "Folder",
                                isFolder = true,
                            ) { chosen = folder }
                        }
                    }
                }
            }
            ButtonBar {
                BigButton("Paste Here", enabled = usable) { onPaste(dir) }
                BigButton("Cancel", outlined = true, onClick = onDismiss)
            }
        }
    }

    if (creating && dir != null) {
        TextDialog("New folder", "", "Folder name", onDismiss = { creating = false }) { name ->
            val made = createFolder(dir, name)
            if (made != null) {
                chosen = made
                model.refresh()
            } else {
                context.toast("Could not create that folder.")
            }
            creating = false
        }
    }
}
