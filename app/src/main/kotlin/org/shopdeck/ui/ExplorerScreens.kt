/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.graphics.Color
import org.shopdeck.storage.FileEntry
import org.shopdeck.storage.SortOrder
import org.shopdeck.storage.arranged
import org.shopdeck.plural
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import org.shopdeck.data.PinnedFolder
import org.shopdeck.storage.MediaKind
import org.shopdeck.storage.Restricted
import org.shopdeck.storage.TransferMode
import org.shopdeck.system.installApk
import org.shopdeck.system.openWithOtherApp
import org.shopdeck.system.toast

@Composable
fun StorageScreen(model: AppViewModel) {
    Column {
        TopBar("File Browser", model)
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
        BigButton("Rescan SD Cards", Modifier.padding(12.dp), outlined = true) { model.refresh() }
        model.pending?.let { ClipboardNote(model, it) }
    }
}

@Composable
private fun ClipboardNote(model: AppViewModel, clip: PendingTransfer) {
    val verb = if (clip.mode == TransferMode.COPY) "copy" else "move"
    Text(
        "${plural(clip.sources.size, "item")} ready to $verb. Open the destination folder, then tap ${pasteVerb(clip.mode)}.",
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
    ButtonBar { BigButton("Clear Clipboard", outlined = true) { model.pending = null } }
}

/** A pending move is labelled as one, so pasting never removes originals unexpectedly. */
private fun pasteVerb(mode: TransferMode) = if (mode == TransferMode.COPY) "Paste" else "Move"

private sealed interface Listing {
    data object Loading : Listing
    data object Restricted : Listing
    data object Unreadable : Listing
    data class Ready(val entries: List<FileEntry>) : Listing
}

private fun list(dir: File): Listing {
    if (Restricted.isRestricted(dir)) return Listing.Restricted
    val files = dir.listFiles() ?: return Listing.Unreadable
    return Listing.Ready(files.map { FileEntry(it, it.isDirectory, it.length(), it.lastModified()) })
}

@Composable
fun FolderScreen(model: AppViewModel, dir: File) {
    val context = LocalContext.current
    var selecting by remember(dir) { mutableStateOf(false) }
    var selected by remember(dir) { mutableStateOf(emptySet<File>()) }
    var pickingSd by remember(dir) { mutableStateOf(false) }
    var creating by remember(dir) { mutableStateOf(false) }
    var restoring by remember(dir) { mutableStateOf<File?>(null) }
    var searching by remember(dir) { mutableStateOf(false) }
    var query by remember(dir) { mutableStateOf("") }
    var confirmingDelete by remember(dir) { mutableStateOf<List<File>?>(null) }
    val listing by produceState<Listing>(Listing.Loading, dir, model.refreshKey) {
        value = withContext(Dispatchers.IO) { list(dir) }
        // Drop selections that no longer exist (e.g. after a move).
        selected = selected.filter { it.exists() }.toSet()
    }
    val pending = model.pending
    val pins by model.pins.pins.collectAsState()
    val pinned = PinnedFolder.fromDirectory(dir, model.volumeRoots)
        ?.let { here -> pins.any { it.sameTarget(here) } } == true
    val writable = model.volumeOf(dir)?.writable == true && listing is Listing.Ready

    fun openFile(file: File) {
        val extension = file.extension.lowercase()
        when {
            MediaKind.of(file) != null -> model.open(Screen.Viewer(file))
            extension == "apk" -> context.installApk(file)
            extension == "json" && file.name.startsWith("shopdeck-pins") -> restoring = file
            else -> context.openWithOtherApp(file)
        }
    }

    fun stopSelecting() {
        selecting = false
        selected = emptySet()
    }
    fun closeSearch() {
        searching = false
        query = ""
    }
    BackHandler(enabled = searching) { closeSearch() }
    BackHandler(enabled = selecting) { stopSelecting() }
    val shown = remember(listing, model.sortOrder, query) {
        (listing as? Listing.Ready)?.entries.orEmpty().arranged(model.sortOrder, query)
    }
    // Restricted folders cannot be selected.
    val selectable = shown
        .filterNot { it.isFolder && org.shopdeck.storage.Restricted.isRestricted(it.file) }
        .map { it.file }
    fun toggle(file: File) {
        selected = if (file in selected) selected - file else selected + file
    }

    Column {
        TopBar(
            model.volumeOf(dir)?.takeIf { it.root == dir }?.label ?: dir.name,
            model,
            onBack = { if (selecting) stopSelecting() else model.back() },
        )
        ButtonBar {
            if (!pinned) {
                BigButton("Pin This Folder", enabled = listing is Listing.Ready) { model.pinFolder(dir) }
            }
            BigButton("New Folder", enabled = writable, outlined = true) { creating = true }
            // Offered only where there is something to paste and somewhere to put it.
            if (pending != null && writable && !selecting) {
                val count = plural(pending.sources.size, "Item")
                BigButton("${pasteVerb(pending.mode)} $count Here") { model.paste(dir) }
                BigButton("Clear Clipboard", outlined = true) { model.pending = null }
            }
            ToggleChip("Select", selecting) { if (it) selecting = true else stopSelecting() }
            ToggleChip("Search", searching) { if (it) searching = true else closeSearch() }
            SortButton(model)
        }
        if (searching) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                label = { Text("Search this folder") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    IconButton({ if (query.isEmpty()) closeSearch() else query = "" }) {
                        Icon(Icons.Filled.Clear, if (query.isEmpty()) "Close search" else "Clear search")
                    }
                },
            )
        }
        if (model.deleting) Text("Deleting…", Modifier.padding(horizontal = 16.dp))

        Column(Modifier.weight(1f)) {
            when (val state = listing) {
                Listing.Loading -> Text("Loading…", Modifier.padding(24.dp))
                Listing.Restricted -> Notice(
                    org.shopdeck.storage.Restricted.MESSAGE,
                    "Android 11 and later do not let file managers open Android/data or Android/obb.",
                )
                Listing.Unreadable -> Notice("Cannot read this folder", "The SD card may have been removed.")
                is Listing.Ready -> if (state.entries.isEmpty()) {
                    Text("This folder is empty.", Modifier.padding(24.dp))
                } else if (shown.isEmpty()) {
                    Text("No files match your search.", Modifier.padding(24.dp))
                } else {
                    LazyColumn {
                        items(shown, key = { it.file.path }) { entry ->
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
                                onCheck = if (selecting && !restricted) {
                                    { toggle(file) }
                                } else {
                                    null
                                },
                                onLongClick = if (restricted) {
                                    null
                                } else {
                                    {
                                        selecting = true
                                        selected = selected + file
                                    }
                                },
                            ) {
                                when {
                                    selecting -> if (!restricted) toggle(file)
                                    entry.isFolder -> model.open(Screen.Folder(file))
                                    else -> openFile(file)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selecting) {
            SelectionBar(
                model = model,
                count = selected.size,
                allSelected = selectable.isNotEmpty() && selected.containsAll(selectable),
                canSelect = selectable.isNotEmpty(),
                canMove = writable,
                onDelete = { confirmingDelete = selected.toList() },
                hasFiles = selected.any { it.isFile },
                onSelectAll = { selected = selectable.toSet() },
                onDeselectAll = { selected = emptySet() },
                onDone = { stopSelecting() },
                onCopyToSd = { pickingSd = true },
                onTransfer = { mode ->
                    model.pending = PendingTransfer(selected.toList(), mode)
                    val verb = if (mode == TransferMode.COPY) "copy" else "move"
                    model.showMessage(
                        "${plural(selected.size, "item")} ready to $verb. Open a folder and tap ${pasteVerb(mode)}.",
                    )
                    stopSelecting()
                },
                onShare = { model.chooseShare(selected.toList()) },
            )
        }
    }

    if (pickingSd) {
        SdPickerSheet(model, selected.size, onDismiss = { pickingSd = false }) { destination ->
            if (model.startTransfer(selected.toList(), destination, TransferMode.COPY)) {
                pickingSd = false
                stopSelecting()
            }
        }
    }

    confirmingDelete?.let { targets ->
        DeleteDialog(targets, onDismiss = { confirmingDelete = null }) {
            confirmingDelete = null
            stopSelecting()
            model.delete(targets)
        }
    }

    if (creating) {
        TextDialog("New folder", "", "Folder name", onDismiss = { creating = false }) { name ->
            if (createFolder(dir, name) != null) model.refresh() else context.toast("Could not create that folder.")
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

/** Creates a direct child folder; null if the name is unusable or creation fails. */
fun createFolder(parent: File, rawName: String): File? {
    val name = rawName.trim()
    if (name.isEmpty() || '/' in name || name == "." || name == "..") return null
    return File(parent, name).takeIf { it.mkdir() }
}

@Composable
fun SelectionBar(
    model: AppViewModel,
    count: Int,
    allSelected: Boolean,
    canSelect: Boolean,
    canMove: Boolean,
    hasFiles: Boolean,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onDone: () -> Unit,
    onCopyToSd: () -> Unit,
    onTransfer: (TransferMode) -> Unit,
    onShare: () -> Unit,
    /** Null where deleting is not offered. */
    onDelete: (() -> Unit)? = null,
) {
    val card = model.sdCard
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        // Scrolls if the buttons wrap to more rows than a small screen can show.
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            Text(
                "$count selected",
                Modifier.padding(start = 16.dp, top = 8.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            ButtonBar {
                // File actions appear only once something is selected.
                if (count > 0) {
                    BigButton("Copy") { onTransfer(TransferMode.COPY) }
                    if (onDelete != null) {
                        BigButton("Delete", enabled = canMove && !model.deleting, onClick = onDelete)
                    }
                    BigButton("Move", enabled = canMove, outlined = true) { onTransfer(TransferMode.MOVE) }
                    BigButton(
                        when {
                            card == null -> "No SD Card"
                            !card.writable -> "SD Card Is Read-Only"
                            else -> "Copy to SD Card"
                        },
                        enabled = card?.writable == true,
                        outlined = true,
                        onClick = onCopyToSd,
                    )
                    if (Feature.WIFI_DROP in model.features) {
                        BigButton("Wi-Fi Drop", enabled = hasFiles, outlined = true, onClick = onShare)
                    }
                }
                BigButton("Select All", enabled = canSelect && !allSelected, outlined = true, onClick = onSelectAll)
                BigButton("Deselect All", enabled = count > 0, outlined = true, onClick = onDeselectAll)
                BigButton("Done", outlined = true, onClick = onDone)
            }
        }
    }
}

@Composable
private fun SortButton(model: AppViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        BigButton("Sort: ${model.sortOrder.label}", outlined = true) { open = true }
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

@Composable
private fun DeleteDialog(targets: List<File>, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Are you sure?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Permanently delete ${plural(targets.size, "item")}? This cannot be undone.")
                targets.take(100).forEach {
                    Text("\n" + it.name + if (it.isDirectory) " (folder and everything in it)" else "")
                }
                if (targets.size > 100) Text("\nAnd ${targets.size - 100} more.")
            }
        },
        confirmButton = { BigButton("Delete", onClick = onConfirm) },
        dismissButton = { BigButton("Cancel", outlined = true, onClick = onDismiss) },
    )
}

@Composable
fun Notice(title: String, detail: String) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(detail)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    name: String,
    detail: String,
    isFolder: Boolean,
    checked: Boolean = false,
    onCheck: ((Boolean) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = 12.dp),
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
