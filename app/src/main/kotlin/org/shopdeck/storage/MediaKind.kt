/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File

/** The kinds of file the category screens list. */
enum class MediaKind(val extensions: Set<String>) {
    PHOTO(setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")),
    VIDEO(setOf("mp4", "mkv", "3gp", "webm")),
    PDF(setOf("pdf")),
    TEXT(setOf("txt", "log", "csv", "md")),
    /** Listed with documents, but opened by another app. */
    OFFICE(setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf"));

    val opensInApp: Boolean get() = this != OFFICE

    companion object {
        val DOCUMENTS = setOf(PDF, TEXT, OFFICE)

        val ALL_EXTENSIONS: Set<String> = entries.flatMap { it.extensions }.toSet()

        fun of(file: File): MediaKind? {
            val extension = file.extension.lowercase()
            return entries.firstOrNull { extension in it.extensions }
        }

        /** Folders scanned on every volume, relative to its root. */
        val COMMON_FOLDERS = listOf(
            "DCIM", "Pictures", "Movies", "Screenshots", "ScreenRecord", "ScreenRecords",
            "Download", "Documents",
        )
    }
}
