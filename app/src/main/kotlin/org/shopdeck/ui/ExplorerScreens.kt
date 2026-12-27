/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.shopdeck.storage.FileScanner
import org.shopdeck.storage.Restricted
import org.shopdeck.storage.TransferMode
import org.shopdeck.system.installApk
import org.shopdeck.system.openWithOtherApp
import org.shopdeck.system.toast

@Composable
fun StorageScreen(model: AppViewModel) {
    Column {
        TopBar(model.pending?.let { "Choose destination" } ?: "Storage", model)
        LazyColumn {
            items(model.volumes, key = { it.id }) { volume ->
                val free = remember(volume.root, model.refreshKey) { volume.root.usableSpace }
                val note = if (volume.writable) "" else "  •  read-only on Android 10"
                FileRow(
                    name = volume.label,
                    detail = "${formatSize(free)} free$note",
                    isFolder = true,
                ) { model.open(Screen.Folder(volume.root)) }
            }
        }
        BigButton("Rescan SD cards", Modifier.padding(12.dp), outlined = true) { model.refresh() }
        model.pending?.let {
            BigButton("Cancel ${it.mode.name.lowercase()}", Modifier.padding(12.dp), outlined = true) {
                model.pending = null
            }
        }
    }
}

/** A listing entry with its stat results read off the main thread. */
private data class Entry(val file: File, val isFolder: Boolean, val size: Long, val modified: Long)

private sealed interface Listing {
    data object Loading : Listing
    data object Restricted : Listing
    data object Unreadable : Listing
    data class Ready(val entries: List<Entry>) : Listing
}

private fun list(dir: File): Listing {
    if (Restricted.isRestricted(dir)) return Listing.Restricted
    val files = dir.listFiles() ?: return Listing.Unreadable
    return Listing.Ready(
        files.map { Entry(it, it.isDirectory, it.length(), it.lastModified()) }
            .sortedWith(compareBy<Entry> { !it.isFolder }.thenBy { it.file.name.lowercase() }),
    )
}

@Composable
fun FolderScreen(model: AppViewModel, dir: File) {
    val context = LocalContext.current
    var selected by remember(dir) { mutableStateOf(emptySet<File>()) }
    var creating by remember(dir) { mutableStateOf(false) }
    var restoring by remember(dir) { mutableStateOf<File?>(null) }
    val listing by produceState<Listing>(Listing.Loading, dir, model.refreshKey) {
        value = withContext(Dispatchers.IO) { list(dir) }
        // Drop selections that no longer exist (e.g. after a move).
        selected = selected.filter { it.exists() }.toSet()
    }
    val pending = model.pending
    val writable = model.volumeOf(dir)?.writable == true && listing is Listing.Ready

    fun openFile(file: File) {
        val extension = file.extension.lowercase()
        when {
            extension in FileScanner.REPORT_EXTENSIONS -> model.open(Screen.Viewer(file))
            extension == "apk" -> context.installApk(file)
            extension == "json" && file.name.startsWith("shopdeck-pins") -> restoring = file
            else -> context.openWithOtherApp(file)
        }
    }

    Column {
        TopBar(model.volumeOf(dir)?.takeIf { it.root == dir }?.label ?: dir.name, model)
        ButtonBar {
            BigButton("Pin This Folder", enabled = listing is Listing.Ready) { model.pinFolder(dir) }
            BigButton("New folder", enabled = writable, outlined = true) { creating = true }
            val ready = listing as? Listing.Ready
            if (ready != null && ready.entries.isNotEmpty()) {
                val all = ready.entries.map { it.file }.toSet()
                BigButton(if (selected == all) "Clear" else "Select all", outlined = true) {
                    selected = if (selected == all) emptySet() else all
                }
            }
        }

        Column(Modifier.weight(1f)) {
            when (val state = listing) {
                Listing.Loading -> Text("Loading…", Modifier.padding(24.dp))
                Listing.Restricted -> Notice(
                    org.shopdeck.storage.Restricted.MESSAGE,
                    "Android 11 and later do not let file managers open Android/data or Android/obb.",
                )
                Listing.Unreadable -> Notice("Cannot read this folder", "The SD card may have been removed.")
                is Listing.Ready -> if (state.entries.isEmpty()) {
                    Text("Empty folder", Modifier.padding(24.dp))
                } else {
                    LazyColumn {
                        items(state.entries, key = { it.file.path }) { entry ->
                            val file = entry.file
                            val restricted = entry.isFolder && org.shopdeck.storage.Restricted.isRestricted(file)
                            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                .format(Date(entry.modified))
                            FileRow(
                                name = file.name,
                                detail = when {
                                    restricted -> org.shopdeck.storage.Restricted.MESSAGE
                                    entry.isFolder -> date
                                    else -> "${formatSize(entry.size)}  •  $date"
                                },
                                isFolder = entry.isFolder,
                                checked = file in selected,
                                onCheck = if (restricted) null else { on ->
                                    selected = if (on) selected + file else selected - file
                                },
                            ) { if (entry.isFolder) model.open(Screen.Folder(file)) else openFile(file) }
                        }
                    }
                }
            }
        }

        if (pending != null) {
            ButtonBar {
                val verb = if (pending.mode == TransferMode.COPY) "Copy" else "Move"
                BigButton("$verb ${pending.sources.size} item(s) here", enabled = writable) { model.paste(dir) }
                BigButton("Cancel", outlined = true) { model.pending = null }
            }
        } else if (selected.isNotEmpty()) {
            ButtonBar {
                fun begin(mode: TransferMode) {
                    model.pending = PendingTransfer(selected.toList(), mode)
                    selected = emptySet()
                    model.open(Screen.Storage)
                }
                BigButton("Copy ${selected.size}…") { begin(TransferMode.COPY) }
                BigButton("Move…", enabled = writable) { begin(TransferMode.MOVE) }
                if (Feature.WIFI_DROP in model.features) {
                    BigButton("Wi-Fi Drop", enabled = selected.any { it.isFile }, outlined = true) {
                        model.chooseShare(selected.toList())
                    }
                }
            }
        }
    }

    if (creating) {
        TextDialog("New folder", "", "Folder name", onDismiss = { creating = false }) { raw ->
            val name = raw.trim()
            val ok = name.isNotEmpty() && '/' !in name && name != "." && name != ".." &&
                File(dir, name).mkdir()
            if (ok) model.refresh() else context.toast("Could not create that folder")
            creating = false
        }
    }

    restoring?.let { file ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text("Restore pinned folders") },
            text = { Text("Add the pins in ${file.name} to your current ones, or replace them?") },
            confirmButton = {
                BigButton("Add") {
                    model.restorePins(file, replace = false)
                    restoring = null
                }
            },
            dismissButton = {
                BigButton("Replace", outlined = true) {
                    model.restorePins(file, replace = true)
                    restoring = null
                }
            },
        )
    }
}

@Composable
private fun Notice(title: String, detail: String) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Amber)
        Text(detail)
    }
}

@Composable
fun FileRow(
    name: String,
    detail: String,
    isFolder: Boolean,
    checked: Boolean = false,
    onCheck: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onCheck != null) Checkbox(checked, onCheck, Modifier.size(56.dp))
        if (isFolder) FolderGlyph()
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
        }
    }
    HorizontalDivider()
}
