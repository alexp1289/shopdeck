/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File

/** What ShopDeck can show itself. */
enum class MediaKind(val extensions: Set<String>) {
    PHOTO(setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")),
    VIDEO(setOf("mp4", "mkv", "3gp", "webm")),
    PDF(setOf("pdf"));

    companion object {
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
