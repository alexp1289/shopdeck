/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntSize

const val MAX_ZOOM = 4f

/** Scale and pan of one picture. */
class ZoomState {
    var scale by mutableStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    var size = IntSize.Zero

    /** Zooms about [centroid] (relative to the view's centre) and keeps the picture on screen. */
    fun change(factor: Float, pan: Offset = Offset.Zero, centroid: Offset = Offset.Zero) {
        val next = (scale * factor).coerceIn(1f, MAX_ZOOM)
        val moved = (offset - centroid) * (next / scale) + centroid + pan
        val maxX = size.width * (next - 1) / 2
        val maxY = size.height * (next - 1) / 2
        scale = next
        offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }
}

/**
 * Pinch to zoom and, once zoomed, drag to pan. A one-finger drag at normal size is left alone so a
 * surrounding pager can still swipe.
 */
fun Modifier.zoomAndPan(state: ZoomState): Modifier = pointerInput(state) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            val fingers = event.changes.count { it.pressed }
            if (fingers > 1 || state.scale > 1f) {
                val middle = Offset(size.width / 2f, size.height / 2f)
                val centroid = event.calculateCentroid()
                state.change(
                    event.calculateZoom(),
                    event.calculatePan(),
                    if (centroid == Offset.Unspecified) Offset.Zero else centroid - middle,
                )
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

/**
 * Two-finger pinch over scrolling content. Reports the live factor and then the end of the gesture;
 * one-finger scrolling is untouched.
 */
fun Modifier.pinch(onZoom: (Float) -> Unit, onEnd: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var pinched = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } > 1) {
                pinched = true
                onZoom(event.calculateZoom())
            }
            // Once pinching, keep the remaining finger from starting a scroll.
            if (pinched) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
        if (pinched) onEnd()
    }
}
