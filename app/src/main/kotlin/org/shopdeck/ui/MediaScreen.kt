/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.TextButton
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.shopdeck.storage.FileScanner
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

data class MediaItem(val file: File, val kind: MediaKind, val modified: Long)

const val MEDIA_LIMIT = 2000

@Composable
fun MediaScreen(model: AppViewModel) {
    val pins by model.pins.pins.collectAsState()
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<File>()) }
    var pickingSd by remember { mutableStateOf(false) }

    // The previous result stays on screen while rescanning.
    LaunchedEffect(pins, model.volumes, model.refreshKey) {
        val roots = mediaRoots(model.volumes, pins.mapNotNull { it.resolve(model.volumeRoots) })
        model.media = withContext(Dispatchers.IO) {
            FileScanner.find(roots, MediaKind.ALL_EXTENSIONS, limit = MEDIA_LIMIT, maxEntries = 50_000)
                .mapNotNull { file -> MediaKind.of(file)?.let { MediaItem(file, it, file.lastModified()) } }
        }
        selected = selected.filter { it.exists() }.toSet()
    }
    val all = model.media
    val category = model.mediaCategory
    val shown = all.orEmpty().filter { it.kind in category.kinds }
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
                onDone = { stopSelecting() },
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
        category.title,
        model,
        onBack = { if (selecting) stopSelecting() else model.back() },
        bottomBar = selectionBar,
        actions = {
            TextButton(
                onClick = { if (selecting) stopSelecting() else selecting = true },
                modifier = Modifier.heightIn(min = 56.dp),
            ) { Text(if (selecting) "Cancel" else "Select") }
        },
    ) {
        if (all != null && all.size >= MEDIA_LIMIT) {
            Text("Showing the newest $MEDIA_LIMIT files.", Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp))
        }
        ShopDeckSectionCard(Modifier.padding(ScreenPadding).weight(1f, fill = false)) {
            when {
                all == null -> Text("Scanning…", Modifier.padding(24.dp))
                shown.isEmpty() -> Text("No ${category.title.lowercase()} yet.", Modifier.padding(24.dp))
                else -> LazyVerticalGrid(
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
