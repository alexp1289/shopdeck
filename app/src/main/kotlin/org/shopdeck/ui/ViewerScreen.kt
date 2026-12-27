/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.shopdeck.system.Printing
import org.shopdeck.system.decodeImage
import org.shopdeck.system.openPrintSettings
import org.shopdeck.system.openWithOtherApp

/** PdfRenderer allows one open page at a time and is not thread-safe, so all use is locked. */
private class PdfDocument(file: File) {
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
        if (closed) return null
        renderer.openPage(index).use { page ->
            val height = (width.toLong() * page.height / page.width).toInt().coerceIn(1, width * 4)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(AndroidColor.WHITE) // PDF pages are transparent by default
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

private const val MAX_RENDER_WIDTH = 2400

@Composable
fun ViewerScreen(model: AppViewModel, file: File) {
    val context = LocalContext.current
    var zoom by remember(file) { mutableStateOf(1f) }
    val isPdf = file.extension.equals("pdf", ignoreCase = true)

    Column(Modifier.fillMaxSize()) {
        TopBar(file.name, model)
        ButtonBar {
            BigButton("Print") { (context as? Activity)?.let { Printing.print(it, file) } }
            BigButton("Zoom +", enabled = zoom < 3f, outlined = true) { zoom += 0.5f }
            BigButton("Zoom −", enabled = zoom > 1f, outlined = true) { zoom -= 0.5f }
            if (Feature.WIFI_DROP in model.features) {
                BigButton("Wi-Fi Drop", outlined = true) { model.chooseShare(listOf(file)) }
            }
            BigButton("Open with…", outlined = true) { context.openWithOtherApp(file) }
            BigButton("Printer setup", outlined = true) { context.openPrintSettings() }
        }
        if (isPdf) PdfPages(file, zoom) else ImagePage(file, zoom)
    }
}

@Composable
private fun PdfPages(file: File, zoom: Float) {
    val opened = remember(file) { runCatching { PdfDocument(file) } }
    DisposableEffect(opened) { onDispose { opened.getOrNull()?.close() } }
    val document = opened.getOrNull()
    if (document == null) {
        val reason = if (opened.exceptionOrNull() is SecurityException) "This PDF is password protected."
        else "This PDF could not be opened."
        Text(reason, Modifier.padding(24.dp))
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.DarkGray)) {
        val width = maxWidth * zoom
        val pixels = with(LocalDensity.current) { width.roundToPx() }.coerceIn(1, MAX_RENDER_WIDTH)
        LazyColumn(
            Modifier.horizontalScroll(rememberScrollState()).width(width).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(document.pageCount) { index ->
                val page by produceState<Result<Bitmap?>?>(null, document, index, pixels) {
                    value = withContext(Dispatchers.Default) { runCatching { document.render(index, pixels) } }
                }
                val bitmap = page?.getOrNull()
                if (bitmap != null) {
                    Image(
                        bitmap.asImageBitmap(),
                        "Page ${index + 1}",
                        Modifier.width(width).aspectRatio(bitmap.width.toFloat() / bitmap.height),
                        contentScale = ContentScale.FillBounds,
                    )
                } else {
                    Text(
                        if (page == null) "Loading page ${index + 1}…" else "Page ${index + 1} could not be shown",
                        Modifier.width(width).aspectRatio(0.77f).padding(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ImagePage(file: File, zoom: Float) {
    val image by produceState<Result<Bitmap?>?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { decodeImage(file, MAX_RENDER_WIDTH) } }
    }
    val bitmap = image?.getOrNull()
    if (bitmap == null) {
        Text(if (image == null) "Loading…" else "This image could not be opened.", Modifier.padding(24.dp))
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth * zoom
        LazyColumn(Modifier.horizontalScroll(rememberScrollState()).width(width).fillMaxHeight()) {
            item {
                Image(
                    bitmap.asImageBitmap(),
                    file.name,
                    Modifier.width(width).aspectRatio(bitmap.width.toFloat() / bitmap.height),
                )
            }
        }
    }
}
