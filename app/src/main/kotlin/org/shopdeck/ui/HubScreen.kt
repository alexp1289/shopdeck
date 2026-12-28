/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import org.shopdeck.storage.MediaScan
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.shopdeck.data.PRIMARY_VOLUME
import org.shopdeck.data.PinnedFolder
import org.shopdeck.plural
import org.shopdeck.storage.FileScanner
import org.shopdeck.storage.FolderStats
import org.shopdeck.storage.Volume
import org.shopdeck.storage.folderStats
import org.shopdeck.system.toast

enum class Category(val title: String, val feature: Feature, val icon: () -> androidx.compose.ui.graphics.vector.ImageVector) {
    DOCUMENTS("Documents", Feature.MEDIA, { Glyphs.Document }),
    IMAGES("Images", Feature.MEDIA, { Glyphs.Image }),
    VIDEOS("Videos", Feature.MEDIA, { Glyphs.Video }),
    APPS("Apps", Feature.VAULT, { Glyphs.Apps }),
    RECENT("Recent", Feature.RECENT, { Glyphs.Recent }),
}

/** How many files a category holds; [capped] when the scan stopped at its limit. */
data class Tally(val count: Int, val bytes: Long, val capped: Boolean)

private fun tally(files: List<File>, capped: Boolean) = Tally(files.size, files.sumOf { it.length() }, capped)

/** Counts the categories that are not built from the media search. Blocking. */
private fun tallies(volumes: List<Volume>, pinned: List<File>): Map<Category, Tally> {
    val apks = FileScanner.find(vaultRoots(volumes, pinned), setOf("apk"))
    val recent = FileScanner.find(pinned, FileScanner.REPORT_EXTENSIONS)
    return mapOf(
        Category.APPS to tally(apks, apks.size >= 200),
        Category.RECENT to tally(recent, recent.size >= 200),
    )
}

fun vaultRoots(volumes: List<Volume>, pinned: List<File>): List<File> = pinned + volumes.flatMap {
    listOf(File(it.root, Environment.DIRECTORY_DOWNLOADS), File(it.root, "ShopDeck"))
}

/** The home screen: storage, categories, favorite folders and a bottom toolbar. */
@Composable
fun HomeScreen(model: AppViewModel) {
    val context = LocalContext.current
    val pins by model.pins.pins.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<PinnedFolder?>(null) }
    BackHandler(enabled = editing) { editing = false }

    // Earlier figures stay on screen while these are recounted.
    LaunchedEffect(pins, model.volumes, model.refreshKey) {
        val pinned = pins.mapNotNull { pin -> pin.resolve(model.volumeRoots)?.takeIf { it.isDirectory } }
        model.tallies = withContext(Dispatchers.IO) { tallies(model.volumes, pinned) }
        model.pinStats = withContext(Dispatchers.IO) {
            pins.mapNotNull { pin ->
                pin.resolve(model.volumeRoots)?.takeIf { it.isDirectory }?.let { pin.id to folderStats(it) }
            }.toMap()
        }
    }

    LaunchedEffect(pins, model.volumes, model.refreshKey, model.features) {
        if (Feature.MEDIA in model.features) model.scanMedia()
    }
    val media = remember(model.media, model.hiddenFolders) {
        model.media?.let { items ->
            MediaCategory.entries.associate { category ->
                val files = MediaScan.visible(items, category.kinds, model.hiddenFolders)
                category.name to Tally(files.size, files.sumOf { it.size }, capped = false)
            }
        }
    }

    val card = model.sdCard
    val storage = remember(model.volumes, model.refreshKey) {
        model.volumes.mapNotNull { volume ->
            val total = volume.root.totalSpace
            // A card pulled a moment ago reports no size; show nothing rather than "0 B".
            if (total <= 0 && volume.removable) return@mapNotNull null
            val used = total - volume.root.usableSpace
            val readOnly = if (volume.writable) "" else "  •  Read-only"
            HubItem(
                key = volume.id,
                title = if (volume == card) "SD Card" else volume.label,
                subtitle = "${size(used)} / ${size(total)}$readOnly",
                icon = when {
                    volume.id == PRIMARY_VOLUME -> Glyphs.Phone
                    volume == card -> Glyphs.SdCard
                    else -> Glyphs.Usb
                },
            ) { model.open(Screen.Folder(volume.root)) }
        }
    }

    val categories = Category.entries.filter { it.feature in model.features }.map { category ->
        // The media categories share their names with MediaCategory.
        val tally = if (category.feature == Feature.MEDIA) media?.get(category.name) else model.tallies?.get(category)
        HubItem(
            key = category.name,
            title = category.title,
            subtitle = tally?.let {
                plural(it.count, "item").replaceFirst(" ", if (it.capped) "+ " else " ") + " | " + size(it.bytes)
            } ?: "Scanning…",
            icon = category.icon(),
        ) {
            when (category) {
                Category.DOCUMENTS -> model.openMedia(MediaCategory.DOCUMENTS)
                Category.IMAGES -> model.openMedia(MediaCategory.IMAGES)
                Category.VIDEOS -> model.openMedia(MediaCategory.VIDEOS)
                Category.APPS -> model.open(Screen.Vault)
                Category.RECENT -> model.open(Screen.Recent)
            }
        }
    }

    val shortcuts = pins.map { pin: PinnedFolder ->
        val dir = remember(pin, model.volumes, model.refreshKey) {
            pin.resolve(model.volumeRoots)?.takeIf { it.isDirectory }
        }
        val connected = pin.volumeId in model.volumeRoots
        val missing = if (connected) "Folder not found" else "Drive not connected"
        HubItem(
            key = pin.id,
            title = pin.displayName,
            subtitle = if (dir == null) missing else model.pinStats[pin.id]?.let(::describe) ?: "Scanning…",
            icon = Glyphs.Shortcut,
            available = dir != null,
        ) {
            if (dir != null) model.open(Screen.Folder(dir))
            else context.toast(
                if (connected) "This folder no longer exists."
                else "Insert or connect the drive that holds this folder.",
            )
        }
    }

    ShopDeckScreenFrame("ShopDeck", model, bottomBar = { HomeToolbar(model) }) {
        LazyColumn(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(ScreenPadding),
        ) {
            model.pending?.let { clip ->
                item(key = "clipboard") { ShopDeckSectionCard { ClipboardNote(model, clip) } }
            }
            item(key = "storage") {
                ShopDeckSectionCard {
                    HubHeader("Storage") {
                        TextButton({ model.refresh() }, Modifier.heightIn(min = 48.dp)) { Text("Rescan") }
                    }
                    HubGrid(storage)
                }
            }
            if (categories.isNotEmpty()) {
                item(key = "categories") {
                    ShopDeckSectionCard {
                        HubHeader("Categories")
                        HubGrid(categories)
                    }
                }
            }
            item(key = "pins") {
                ShopDeckSectionCard {
                    HubHeader("Favorite Folders") {
                        if (pins.isNotEmpty()) {
                            TextButton({ editing = !editing }, Modifier.heightIn(min = 48.dp)) {
                                Text(if (editing) "Done Editing" else "Edit Favorites")
                            }
                        }
                    }
                    if (editing) {
                        pins.forEach { pin -> PinEditor(model, pin, onRename = { renaming = pin }) }
                    } else {
                        HubGrid(shortcuts)
                    }
                    if (pins.isEmpty()) {
                        Text(
                            "No favorite folders yet. Open a folder, then tap \"Add Favorite\".",
                            Modifier.padding(16.dp),
                        )
                    }
                }
            }
            if (Feature.NETWORK in model.features) {
                item(key = "network") {
                    // Kept apart from Storage: a NAS is not a mounted drive.
                    ShopDeckSectionCard {
                        HubRow(
                            HubItem("nas", "Network Storage", "Back up to a shared folder", Glyphs.Nas) {
                                model.openNas()
                            },
                            null,
                            fill = true,
                        )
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
private fun HubGrid(items: List<HubItem>) {
    items.chunked(2).forEach { HubRow(it[0], it.getOrNull(1)) }
}

/** A size that never wraps between the number and its unit. */
private fun size(bytes: Long) = formatSize(bytes).replace(' ', '\u00A0')

private fun describe(stats: FolderStats): String =
    plural(stats.items, "item") + " | " + (if (stats.complete) "" else "Over ") + size(stats.bytes)
