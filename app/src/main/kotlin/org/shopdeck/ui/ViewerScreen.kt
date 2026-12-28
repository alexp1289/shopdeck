/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.shopdeck.storage.MediaKind
import org.shopdeck.storage.TransferMode
import org.shopdeck.system.PdfDocument
import org.shopdeck.system.Printing
import org.shopdeck.system.decodeImage
import org.shopdeck.system.openPrintSettings
import org.shopdeck.system.openWithOtherApp
import org.shopdeck.system.shareFile

private const val MAX_RENDER_WIDTH = 2400

@Composable
fun ViewerScreen(model: AppViewModel, file: File) {
    when (MediaKind.of(file)) {
        MediaKind.VIDEO -> VideoViewer(model, file)
        MediaKind.PDF -> PdfViewer(model, file)
        MediaKind.TEXT -> TextViewer(model, file)
        else -> ImageViewer(model, file)
    }
}

/** Share, Copy to SD and the other actions for the file on screen. */
@Composable
fun ViewerActions(model: AppViewModel, file: File, extra: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    var pickingSd by remember { mutableStateOf<File?>(null) }
    val card = model.sdCard

    ButtonBar {
        extra()
        BigButton("Share", outlined = true) { context.shareFile(file) }
        BigButton(
            if (card == null) "No SD Card" else "Copy to SD Card",
            enabled = card?.writable == true,
            outlined = true,
        ) { pickingSd = file }
        if (Feature.WIFI_DROP in model.features) {
            BigButton("Wi-Fi Drop", outlined = true) { model.chooseShare(listOf(file)) }
        }
        BigButton("Open With…", outlined = true) { context.openWithOtherApp(file) }
    }
    pickingSd?.let { source ->
        SdPickerSheet(model, 1, onDismiss = { pickingSd = null }) { destination ->
            if (model.startTransfer(listOf(source), destination, TransferMode.COPY)) pickingSd = null
        }
    }
}

@Composable
private fun PrintButtons(file: File) {
    val context = LocalContext.current
    BigButton("Print") { (context as? Activity)?.let { Printing.print(it, file) } }
    BigButton("Printer Setup", outlined = true) { context.openPrintSettings() }
}

@Composable
private fun PdfViewer(model: AppViewModel, file: File) {
    var zoom by remember(file) { mutableStateOf(1f) }
    var live by remember(file) { mutableStateOf(1f) } // factor of the pinch in progress
    val opened = remember(file) { runCatching { PdfDocument(file) } }
    DisposableEffect(opened) { onDispose { opened.getOrNull()?.close() } }
    val document = opened.getOrNull()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val page by remember { derivedStateOf { list.firstVisibleItemIndex } }

    val pageBar: (@Composable () -> Unit)? = if (document == null) null else {
        {
            ButtonBar {
                BigButton("◀ Page", enabled = page > 0, outlined = true) {
                    scope.launch { list.animateScrollToItem(page - 1) }
                }
                Text("${page + 1} / ${document.pageCount}", Modifier.padding(horizontal = 8.dp, vertical = 20.dp))
                BigButton("Page ▶", enabled = page < document.pageCount - 1, outlined = true) {
                    scope.launch { list.animateScrollToItem(page + 1) }
                }
                BigButton("Zoom −", enabled = zoom > 1f, outlined = true) { zoom = (zoom - 0.5f).coerceAtLeast(1f) }
                BigButton("Zoom +", enabled = zoom < MAX_ZOOM, outlined = true) {
                    zoom = (zoom + 0.5f).coerceAtMost(MAX_ZOOM)
                }
            }
        }
    }

    ShopDeckScreenFrame(file.name, model, bottomBar = pageBar) {
        ViewerActions(model, file) { PrintButtons(file) }
        if (document == null) {
            val reason = if (opened.exceptionOrNull() is SecurityException) "This PDF is password protected."
            else "This PDF could not be opened."
            Text(reason, Modifier.padding(24.dp))
            return@ShopDeckScreenFrame
        }

        BoxWithConstraints(
            Modifier.weight(1f).clipToBounds().background(Color.DarkGray)
                .pinch(
                    onZoom = { live = (live * it).coerceIn(1f / zoom, MAX_ZOOM / zoom) },
                    onEnd = {
                        zoom = (zoom * live).coerceIn(1f, MAX_ZOOM)
                        live = 1f
                    },
                ),
        ) {
            val width = maxWidth * zoom
            val pixels = with(LocalDensity.current) { width.roundToPx() }.coerceIn(1, MAX_RENDER_WIDTH)
            LazyColumn(
                Modifier
                    .graphicsLayer {
                        scaleX = live
                        scaleY = live
                    }
                    .horizontalScroll(rememberScrollState())
                    .width(width)
                    .fillMaxHeight(),
                state = list,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(document.pageCount) { index ->
                    // The previous bitmap stays up while a sharper one renders after zooming.
                    val rendered by produceState<Result<Bitmap?>?>(null, document, index, pixels) {
                        value = withContext(Dispatchers.Default) { runCatching { document.render(index, pixels) } }
                    }
                    val bitmap = rendered?.getOrNull()
                    if (bitmap != null) {
                        Image(
                            bitmap.asImageBitmap(),
                            "Page ${index + 1}",
                            Modifier.width(width).aspectRatio(bitmap.width.toFloat() / bitmap.height),
                            contentScale = ContentScale.FillBounds,
                        )
                    } else {
                        Text(
                            if (rendered == null) "Loading page ${index + 1}…" else "Page ${index + 1} could not be shown.",
                            Modifier.width(width).aspectRatio(0.77f).padding(24.dp),
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageViewer(model: AppViewModel, file: File) {
    // All images in the same folder, in the file browser's name order.
    val siblings by produceState<List<File>?>(null, file) {
        value = withContext(Dispatchers.IO) {
            val found = file.parentFile?.listFiles()
                ?.filter { it.isFile && !it.name.startsWith(".") && MediaKind.of(it) == MediaKind.PHOTO }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
            if (file in found) found else listOf(file)
        }
    }
    // The picture opens clean; a tap brings up the controls, and they leave again on their own.
    var controls by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val images = siblings
    if (images == null) {
        MediaStage(model, file, file.name, controls, bottomControls = {}) { Text("Loading…") }
        return
    }

    val pager = rememberPagerState(initialPage = images.indexOf(file).coerceAtLeast(0)) { images.size }
    val current = images[pager.currentPage.coerceIn(0, images.lastIndex)]
    val zoom = remember(current) { ZoomState() }

    // Swiping to another picture or zooming starts the countdown again.
    LaunchedEffect(controls, busy, current, zoom.scale) {
        if (controls && !busy) {
            delay(HIDE_CONTROLS_AFTER)
            controls = false
        }
    }

    MediaStage(
        model,
        current,
        "${current.name}  (${pager.currentPage + 1}/${images.size})",
        controls,
        onBusy = { busy = it },
        canPrint = true,
        bottomControls = {
            Row(
                Modifier.padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BigButton("Zoom −", enabled = zoom.scale > 1f, outlined = true) { zoom.change(1f / 1.5f) }
                BigButton("Fit", enabled = zoom.scale > 1f, outlined = true) { zoom.reset() }
                BigButton("Zoom +", enabled = zoom.scale < MAX_ZOOM, outlined = true) { zoom.change(1.5f) }
            }
        },
    ) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize().clipToBounds(),
            userScrollEnabled = zoom.scale == 1f,
            key = { images[it].path },
        ) { index ->
            ZoomableImage(
                images[index],
                if (images[index] == current) zoom else remember { ZoomState() },
                onTap = { controls = !controls },
            )
        }
    }
}

@Composable
private fun ZoomableImage(file: File, zoom: ZoomState, onTap: () -> Unit) {
    val image by produceState<Result<Bitmap?>?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { decodeImage(file, MAX_RENDER_WIDTH) } }
    }
    val bitmap = image?.getOrNull()
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { zoom.size = it }
            .zoomAndPan(zoom)
            .pointerInput(zoom) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { at ->
                        // Zooms into the spot that was tapped.
                        if (zoom.scale > 1f) zoom.reset()
                        else zoom.change(2.5f, centroid = at - Offset(size.width / 2f, size.height / 2f))
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap == null) {
            Text(if (image == null) "Loading…" else "This image could not be opened.", Modifier.padding(24.dp))
        } else {
            Image(
                bitmap.asImageBitmap(),
                file.name,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                },
                contentScale = ContentScale.Fit,
            )
        }
    }
}
