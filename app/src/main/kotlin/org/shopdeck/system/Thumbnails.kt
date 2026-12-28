/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.system

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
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
    /** Pixels across a preview: a little more than the widest tile, so it is never stretched. */
    private const val SIDE = 540
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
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
        MediaKind.PHOTO -> photo(file)
        // The frame is fitted inside this, so allow for the long side of a widescreen video.
        MediaKind.VIDEO -> ThumbnailUtils.createVideoThumbnail(file, Size(SIDE * 16 / 9, SIDE * 16 / 9), null)
        MediaKind.PDF -> PdfDocument(file).let {
            try {
                it.render(0, SIDE)
            } finally {
                it.close()
            }
        }
        MediaKind.TEXT, MediaKind.OFFICE, null -> null
    }

    /**
     * The middle square of a picture, as the tiles show it, scaled from the original. Android's own
     * thumbnails can come from a tiny embedded preview or shrink a tall screenshot too far.
     */
    private fun photo(file: File): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val (width, height) = previewSize(info.size.width, info.size.height, SIDE)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(width, height)
            val side = minOf(width, height)
            val left = (width - side) / 2
            val top = (height - side) / 2
            decoder.crop = Rect(left, top, left + side, top + side)
        }
}

/** Scales a picture so that its shorter edge is [side] pixels; small pictures are left alone. */
fun previewSize(width: Int, height: Int, side: Int): Pair<Int, Int> {
    val short = minOf(width, height)
    if (short <= side) return width to height
    fun scaled(edge: Int) = (edge.toLong() * side / short).toInt()
    return scaled(width) to scaled(height)
}
