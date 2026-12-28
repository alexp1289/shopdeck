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
 * Finds the documents, pictures and videos for the home screen categories. A diagnostic tablet is
 * full of artwork and manuals that came with its software, so only what the user is likely to have
 * saved counts:
 *
 * - everything in the usual Android folders and in folder shortcuts;
 * - pictures and videos in screenshot and screen recording folders, at any depth;
 * - documents (PDF, office and CSV files) in report folders, at any depth, or loose at the top of
 *   internal storage;
 * - pictures, videos and documents in Scan/Data, where Autel's software saves the user's work.
 *
 * SD cards and USB drives are searched only where a shortcut points. Hidden files, links,
 * restricted folders, split-APK backups, artwork folders and Autel's vehicle software are skipped,
 * as are tiny images.
 */
object MediaScan {
    private const val PROGRESS_MILLIS = 500L

    /** Smaller pictures outside folder shortcuts are taken to be icons. */
    const val SMALLEST_PICTURE = 20L * 1024

    /** Folders at the top of internal storage, in lower case. */
    private val COMMON = setOf(
        "dcim", "pictures", "movies", "screenshots", "screenrecord", "screenrecords", "screenrecording",
        "download", "documents",
    )

    /** Names of screenshot and recording folders, in lower case. Autel uses "Shoot". */
    private val CAPTURES = setOf(
        "screenshot", "screenshots", "screenshoot", "shoot", "screenrecord", "screenrecords", "screenrecording",
    )

    /** Names of report folders, in lower case. */
    private val REPORTS = setOf(
        "report", "reports", "healthreport", "healthreports", "diagnosticreport", "diagnosticreports", "pdf",
    )

    /** Folders of app artwork and leftovers, in lower case. */
    private val JUNK = setOf("icon", "icons", "res", "assets", "cache", "thumb", "thumbs", "thumbnails", "temp", "tmp")

    private val DOCUMENT_TYPES =
        setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "csv")

    private class Folder(
        val dir: File,
        val depth: Int,
        val takeAll: Boolean = false,
        val captures: Boolean = false,
        val reports: Boolean = false,
        val shortcut: Boolean = false,
    )

    private fun child(parent: Folder, dir: File): Folder? {
        val name = dir.name.lowercase()
        if (name.endsWith(".splits")) return null
        if (!parent.shortcut) {
            if (name in JUNK || name.startsWith("drawable")) return null
            // Autel keeps its software for each car make here: thousands of pictures and manuals.
            if (parent.depth == 1 && name == "vehicle" && parent.dir.name.equals("scan", ignoreCase = true)) return null
        }
        val autelData = parent.depth == 1 && name == "data" && parent.dir.name.equals("scan", ignoreCase = true)
        return Folder(
            dir,
            parent.depth + 1,
            takeAll = parent.takeAll || (parent.depth == 0 && name in COMMON),
            captures = parent.captures || name in CAPTURES || autelData,
            reports = parent.reports || name in REPORTS || autelData,
            shortcut = parent.shortcut,
        )
    }

    private fun wanted(folder: Folder, file: File): MediaItem? {
        val kind = MediaKind.of(file) ?: return null
        val picture = kind == MediaKind.PHOTO || kind == MediaKind.VIDEO
        val saved = folder.takeAll || (folder.captures && picture) ||
            ((folder.reports || folder.depth == 0) && file.extension.lowercase() in DOCUMENT_TYPES)
        if (!saved) return null
        val size = file.length()
        if (kind == MediaKind.PHOTO && !folder.shortcut && size < SMALLEST_PICTURE) return null
        return MediaItem(file, kind, file.lastModified(), size)
    }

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
        // Shortcuts go first: one inside internal storage is then read without the rules above.
        val queue = ArrayDeque(shortcuts.map { Folder(it, 1, takeAll = true, shortcut = true) })
        internal?.let { queue.add(Folder(it, 0)) }
        val seen = HashSet<String>()
        var reported = System.currentTimeMillis()
        while (queue.isNotEmpty() && !isCancelled()) {
            val folder = queue.removeFirst()
            if (!seen.add(folder.dir.path) || isRestricted(folder.dir)) continue
            for (file in folder.dir.listFiles() ?: continue) {
                if (file.name.startsWith(".") || Files.isSymbolicLink(file.toPath())) continue
                if (file.isDirectory) child(folder, file)?.let { queue.add(it) }
                else wanted(folder, file)?.let { found.add(it) }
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
