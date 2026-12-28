/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.system

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import org.shopdeck.storage.MediaKind

/** In-memory thumbnails; nothing is written to storage. */
object Thumbnails {
    private const val SIDE = 320
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val decoder = Dispatchers.IO.limitedParallelism(3)

    /** Null if the file cannot be decoded. */
    suspend fun load(file: File): Bitmap? = withContext(decoder) {
        val key = "${file.path}:${file.lastModified()}:${file.length()}"
        cache.get(key) ?: runCatching { create(file) }.getOrNull()?.also { cache.put(key, it) }
    }

    private fun create(file: File): Bitmap? = when (MediaKind.of(file)) {
        MediaKind.PHOTO -> ThumbnailUtils.createImageThumbnail(file, Size(SIDE, SIDE), null)
        MediaKind.VIDEO -> ThumbnailUtils.createVideoThumbnail(file, Size(SIDE, SIDE), null)
        MediaKind.PDF -> PdfDocument(file).let {
            try {
                it.render(0, SIDE)
            } finally {
                it.close()
            }
        }
        MediaKind.TEXT, MediaKind.OFFICE, null -> null
    }
}
