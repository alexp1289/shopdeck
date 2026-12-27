/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File
import java.nio.file.Files

/** [items] directly inside a folder, and the [bytes] of everything under it. */
data class FolderStats(val items: Int, val bytes: Long, val complete: Boolean)

/**
 * Sizes a folder without following links or entering restricted folders. Looks at no more than
 * [maxEntries] entries, so a huge folder cannot stall; [FolderStats.complete] is then false.
 */
fun folderStats(
    dir: File,
    maxEntries: Int = 20_000,
    isRestricted: (File) -> Boolean = { Restricted.isRestricted(it) },
): FolderStats {
    var budget = maxEntries
    var bytes = 0L
    var complete = true
    val waiting = ArrayDeque<File>()
    val top = if (isRestricted(dir)) emptyArray() else dir.listFiles().orEmpty()

    fun add(files: Array<out File>) {
        for (file in files) {
            if (budget-- <= 0) {
                complete = false
                return
            }
            if (Files.isSymbolicLink(file.toPath())) continue
            if (file.isDirectory) waiting.add(file) else bytes += file.length()
        }
    }
    add(top)
    while (complete && waiting.isNotEmpty()) {
        val next = waiting.removeLast()
        if (!isRestricted(next)) add(next.listFiles().orEmpty())
    }
    return FolderStats(top.size, bytes, complete)
}
