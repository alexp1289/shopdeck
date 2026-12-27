/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File
import java.nio.file.Files

object FileScanner {
    val REPORT_EXTENSIONS = MediaKind.PHOTO.extensions + MediaKind.PDF.extensions

    /**
     * Bounded recursive search, newest first. Skips hidden entries, links, restricted folders and
     * folders named *.splits (split-APK backups, which cannot be installed one file at a time).
     */
    fun find(
        roots: List<File>,
        extensions: Set<String>,
        limit: Int = 200,
        maxDepth: Int = 5,
        maxEntries: Int = 20_000,
        isRestricted: (File) -> Boolean = { Restricted.isRestricted(it) },
    ): List<File> {
        val found = HashMap<String, File>()
        var budget = maxEntries // directory entries, so a pinned volume root cannot stall the UI

        fun visit(dir: File, depth: Int) {
            if (depth > maxDepth || isRestricted(dir)) return
            for (file in dir.listFiles() ?: return) {
                if (budget-- <= 0) return
                if (file.name.startsWith(".") || Files.isSymbolicLink(file.toPath())) continue
                if (file.isDirectory) {
                    if (!file.name.endsWith(".splits")) visit(file, depth + 1)
                } else if (file.extension.lowercase() in extensions) {
                    found[file.path] = file
                }
            }
        }
        roots.forEach { visit(it, 0) }
        // Read each timestamp once; a stat per comparison is slow on SD cards.
        return found.values.map { it to it.lastModified() }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }
}
