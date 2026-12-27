/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.system

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File

/** PdfRenderer allows one open page at a time and is not thread-safe, so all use is locked. */
class PdfDocument(file: File) {
    private val renderer: PdfRenderer
    private var closed = false

    init {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = try {
            PdfRenderer(descriptor) // owns the descriptor from here on
        } catch (e: Exception) {
            descriptor.close()
            throw e
        }
    }

    val pageCount = renderer.pageCount

    @Synchronized
    fun render(index: Int, width: Int): Bitmap? {
        if (closed || index !in 0 until pageCount) return null
        renderer.openPage(index).use { page ->
            val height = (width.toLong() * page.height / page.width).toInt().coerceIn(1, width * 4)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE) // PDF pages are transparent by default
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        }
    }

    @Synchronized
    fun close() {
        if (!closed) {
            closed = true
            renderer.close()
        }
    }
}
