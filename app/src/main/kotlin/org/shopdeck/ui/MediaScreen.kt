/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import org.shopdeck.plural
import org.shopdeck.storage.MediaScan
import org.shopdeck.storage.MediaItem
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.DateFormat
import java.util.Date
import org.shopdeck.storage.MediaKind
import org.shopdeck.storage.TransferMode
import org.shopdeck.system.Thumbnails
import org.shopdeck.system.openWithOtherApp

/** One of the home screen's file categories, each with a screen of its own. */
enum class MediaCategory(val title: String, val kinds: Set<MediaKind>) {
    DOCUMENTS("Documents", MediaKind.DOCUMENTS),
    IMAGES("Images", setOf(MediaKind.PHOTO)),
    VIDEOS("Videos", setOf(MediaKind.VIDEO)),
}

/** A category as the folders that hold its files. */
@Composable
fun MediaScreen(model: AppViewModel) {
    val pins by model.pins.pins.collectAsState()
    LaunchedEffect(pins, model.volumes, model.refreshKey) { model.scanMedia() }
    val category = model.mediaCategory
    val all = model.media
    val folders = remember(all, category, model.hiddenFolders) {
        all?.let { MediaScan.folders(MediaScan.visible(it, category.kinds, model.hiddenFolders)) }
    }
    val noun = category.title.lowercase().removeSuffix("s")
    val hidden = model.hiddenFolders.size

    ShopDeckScreenFrame(category.title, model) {
        if (model.scanning) {
            Text("Searching internal storage…", Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp))
        }
        ShopDeckSectionCard(Modifier.padding(ScreenPadding).weight(1f, fill = false)) {
            when {
                folders == null -> Text("Scanning…", Modifier.padding(24.dp))
                folders.isEmpty() -> Text("No ${category.title.lowercase()} yet.", Modifier.padding(24.dp))
                else -> LazyColumn(state = model.mediaList) {
                    items(folders, key = { it.dir.path }) { folder ->
                        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(folder.newest))
                        // Hiding a whole drive would hide everything, so its top level has no menu.
                        val isDrive = model.volumeRoots.values.any { it == folder.dir }
                        FileRow(
                            name = folderName(model, folder.dir),
                            detail = location(model, folder.dir) + "\n" +
                                "${plural(folder.count, noun)}  •  $date",
                            isFolder = true,
                            trailing = if (isDrive) null else {
                                { HideMenu { model.hideFolder(folder.dir) } }
                            },
                        ) { model.openMediaFolder(folder.dir) }
                    }
                }
            }
        }
        if (hidden > 0) {
            TextButton({ model.open(Screen.HiddenFolders) }, Modifier.heightIn(min = 56.dp)) {
                Text(plural(hidden, "hidden folder"))
            }
        }
    }
}

private fun folderName(model: AppViewModel, dir: File): String =
    model.volumes.firstOrNull { it.root == dir }?.label ?: dir.name

/** Where a folder is, from the top of its drive, such as "Internal Storage/VendorApp/reports". */
private fun location(model: AppViewModel, dir: File): String {
    val volume = model.volumeOf(dir) ?: return dir.path
    return volume.label + dir.path.removePrefix(volume.root.path)
}

@Composable
private fun HideMenu(onHide: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.size(56.dp)) { Icon(Icons.Filled.MoreVert, "Folder options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Hide Folder") },
                onClick = {
                    open = false
                    onHide()
                },
                modifier = Modifier.heightIn(min = 56.dp),
            )
        }
    }
}

/** Folders kept out of the categories, each of which can be brought back. */
@Composable
fun HiddenFoldersScreen(model: AppViewModel) {
    ShopDeckScreenFrame("Hidden Folders", model) {
        Text(
            "These folders and their subfolders are left out of Documents, Images and Videos. " +
                "Nothing in them was moved or deleted.",
            Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
        )
        ShopDeckSectionCard(Modifier.padding(ScreenPadding).weight(1f, fill = false)) {
            if (model.hiddenFolders.isEmpty()) {
                Text("No hidden folders.", Modifier.padding(24.dp))
            } else {
                LazyColumn {
                    items(model.hiddenFolders.sorted(), key = { it }) { path ->
                        val dir = File(path)
                        FileRow(
                            name = dir.name,
                            detail = location(model, dir),
                            isFolder = true,
                            trailing = { TextButton({ model.showFolder(path) }) { Text("Show") } },
                        ) { model.open(Screen.Folder(dir)) }
                    }
                }
            }
        }
    }
}

/** One folder's files of the current category. */
@Composable
fun MediaFolderScreen(model: AppViewModel, dir: File) {
    val pins by model.pins.pins.collectAsState()
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<File>()) }
    var pickingSd by remember { mutableStateOf(false) }

    LaunchedEffect(pins, model.volumes, model.refreshKey) { model.scanMedia() }
    val category = model.mediaCategory
    val all = model.media
    val shown = remember(all, category, dir) {
        all.orEmpty().filter { it.kind in category.kinds && it.file.parentFile == dir }
    }
    LaunchedEffect(shown) { selected = selected.filter { it.exists() }.toSet() }
    val context = LocalContext.current

    fun stopSelecting() {
        selecting = false
        selected = emptySet()
    }
    BackHandler(enabled = selecting) { stopSelecting() }

    val selectionBar: (@Composable () -> Unit)? = if (!selecting) null else {
        {
            val visible = shown.map { it.file }
            SelectionBar(
                model = model,
                count = selected.size,
                allSelected = visible.isNotEmpty() && selected.containsAll(visible),
                canSelect = visible.isNotEmpty(),
                canMove = selected.all { model.volumeOf(it)?.writable == true },
                hasFiles = selected.isNotEmpty(),
                onSelectAll = { selected = selected + visible },
                onDeselectAll = { selected = emptySet() },
                onCopyToSd = { pickingSd = true },
                onTransfer = { mode ->
                    model.pending = PendingTransfer(selected.toList(), mode)
                    stopSelecting()
                    model.home() // choose the destination from there
                },
                onShare = { model.chooseShare(selected.toList()) },
                onBackUp = {
                    model.openNas(selected.toList())
                    stopSelecting()
                },
            )
        }
    }

    ShopDeckScreenFrame(
        folderName(model, dir),
        model,
        onBack = { if (selecting) stopSelecting() else model.back() },
        bottomBar = selectionBar,
        actions = {
            TopBarAction(if (selecting) "Cancel" else "Select") {
                if (selecting) stopSelecting() else selecting = true
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(location(model, dir), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton({ model.open(Screen.Folder(dir)) }, Modifier.heightIn(min = 56.dp)) { Text("Open Folder") }
        }
        ShopDeckSectionCard(
            Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding)
                .weight(1f, fill = false),
        ) {
            if (shown.isEmpty()) {
                Text("No ${category.title.lowercase()} in this folder.", Modifier.padding(24.dp))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    state = model.mediaGrid,
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.file.path }) { item ->
                        val checked = item.file in selected
                        MediaCell(item, selecting, checked) {
                            when {
                                selecting -> selected = if (checked) selected - item.file else selected + item.file
                                item.kind.opensInApp -> model.open(Screen.Viewer(item.file))
                                else -> context.openWithOtherApp(item.file)
                            }
                        }
                    }
                }
            }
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
}

@Composable
private fun MediaCell(item: MediaItem, selecting: Boolean, checked: Boolean, onClick: () -> Unit) {
    val thumbnail by produceState<Bitmap?>(null, item) { value = Thumbnails.load(item.file) }
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        border = if (checked) BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
        else BorderStroke(Hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
            val bitmap = thumbnail
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Text(item.file.extension.uppercase(), style = MaterialTheme.typography.titleLarge)
            }
            if (item.kind == MediaKind.VIDEO) {
                Surface(shape = MaterialTheme.shapes.large) {
                    Icon(Icons.Filled.PlayArrow, "Video", Modifier.size(48.dp))
                }
            }
            if (selecting) {
                Surface(Modifier.align(Alignment.TopStart).padding(4.dp), shape = MaterialTheme.shapes.small) {
                    Checkbox(checked, { onClick() }, Modifier.size(48.dp))
                }
            }
        }
        Column(Modifier.padding(8.dp)) {
            Text(item.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(item.modified)),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
            )
        }
    }
}
