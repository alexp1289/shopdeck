/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File
import java.nio.file.Files

data class MediaItem(val file: File, val kind: MediaKind, val modified: Long, val size: Long = 0)

/** A folder that directly holds files of one category. */
data class MediaFolder(val dir: File, val count: Int, val size: Long, val newest: Long)

/**
 * Finds the documents, pictures and videos for the home screen categories, in Android's standard
 * folders on internal storage and in the folder shortcuts. Nothing else is searched, so there is no
 * guessing where each tablet maker's software keeps its files. Hidden files, links, restricted
 * folders and split-APK backups are skipped.
 */
object MediaScan {
    private const val PROGRESS_MILLIS = 500L

    /** Android's standard folders, and the ones screen recorders commonly use. */
    private val DEFAULT_FOLDERS = listOf(
        "DCIM", "Pictures", "Movies", "Screenshots", "ScreenRecord", "ScreenRecords", "ScreenRecording",
        "Download", "Documents",
    )

    /**
     * Blocking. Shallow folders are read first, and [onProgress] is given what has been found so
     * far about twice a second. Returns newest first.
     */
    fun scan(
        internal: File?,
        shortcuts: List<File>,
        isRestricted: (File) -> Boolean = { Restricted.isRestricted(it) },
        isCancelled: () -> Boolean = { false },
        onProgress: (List<MediaItem>) -> Unit = {},
    ): List<MediaItem> {
        val found = ArrayList<MediaItem>()
        val defaults = internal?.let { root -> DEFAULT_FOLDERS.map { File(root, it) } }.orEmpty()
        val queue = ArrayDeque(defaults + shortcuts)
        val seen = HashSet<String>() // a shortcut may lie inside a default folder
        var reported = System.currentTimeMillis()
        while (queue.isNotEmpty() && !isCancelled()) {
            val dir = queue.removeFirst()
            if (!seen.add(dir.path) || isRestricted(dir)) continue
            for (file in dir.listFiles() ?: continue) {
                if (file.name.startsWith(".") || Files.isSymbolicLink(file.toPath())) continue
                if (file.isDirectory) {
                    if (!file.name.endsWith(".splits")) queue.add(file)
                } else {
                    val kind = MediaKind.of(file) ?: continue
                    found.add(MediaItem(file, kind, file.lastModified(), file.length()))
                }
            }
            if (System.currentTimeMillis() - reported >= PROGRESS_MILLIS) {
                onProgress(newestFirst(found))
                reported = System.currentTimeMillis()
            }
        }
        return newestFirst(found)
    }

    private fun newestFirst(items: List<MediaItem>) = items.sortedByDescending { it.modified }

    /** Whether [file] is in a hidden folder, at any depth. [hidden] holds folder paths. */
    fun isHidden(file: File, hidden: Set<String>): Boolean =
        hidden.isNotEmpty() && generateSequence(file.parentFile) { it.parentFile }.any { it.path in hidden }

    /** What a category shows: files of [kinds] that are not in a hidden folder. */
    fun visible(items: List<MediaItem>, kinds: Set<MediaKind>, hidden: Set<String>): List<MediaItem> =
        items.filter { it.kind in kinds && !isHidden(it.file, hidden) }

    /** The folders holding [items], the one with the newest file first. */
    fun folders(items: List<MediaItem>): List<MediaFolder> =
        items.groupBy { it.file.parentFile!! }
            .map { (dir, files) ->
                MediaFolder(dir, files.size, files.sumOf { it.size }, files.maxOf { it.modified })
            }
            .sortedByDescending { it.newest }
}
