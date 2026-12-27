/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File

/** A listing entry with its stat results, so sorting never touches the disk. */
data class FileEntry(val file: File, val isFolder: Boolean, val size: Long, val modified: Long)

enum class SortOrder(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    NEWEST("Date Modified (Newest)"),
    OLDEST("Date Modified (Oldest)"),
    LARGEST("Size (Largest)"),
    SMALLEST("Size (Smallest)"),
    TYPE("Type"),
}

/**
 * Entries whose name contains [query], ignoring case, in [order]. Folders always come first; they
 * have no meaningful size, so the size orders list them by name. Ties are broken by name.
 */
fun List<FileEntry>.arranged(order: SortOrder, query: String = ""): List<FileEntry> {
    val byName = compareBy<FileEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.file.name }
    val chosen: Comparator<FileEntry> = when (order) {
        SortOrder.NAME_ASC -> byName
        SortOrder.NAME_DESC -> byName.reversed()
        SortOrder.NEWEST -> compareByDescending<FileEntry> { it.modified }.then(byName)
        SortOrder.OLDEST -> compareBy<FileEntry> { it.modified }.then(byName)
        SortOrder.LARGEST -> compareByDescending<FileEntry> { if (it.isFolder) 0L else it.size }.then(byName)
        SortOrder.SMALLEST -> compareBy<FileEntry> { if (it.isFolder) 0L else it.size }.then(byName)
        SortOrder.TYPE -> compareBy<FileEntry> {
            if (it.isFolder) "" else it.file.extension.lowercase()
        }.then(byName)
    }
    val wanted = query.trim()
    return filter { it.file.name.contains(wanted, ignoreCase = true) }
        .sortedWith(compareBy<FileEntry> { !it.isFolder }.then(chosen))
}
