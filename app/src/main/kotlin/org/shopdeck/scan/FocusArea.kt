/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.scan

import kotlin.math.roundToInt

/**
 * Converts a tap on the preview into the camera's focus-area coordinates: the sensor frame,
 * -1000..1000 on both axes, regardless of how the preview is rotated for display.
 *
 * @param x tap position as a fraction (0..1) of the preview's width
 * @param y tap position as a fraction (0..1) of the preview's height
 * @param rotation clockwise display orientation applied to the sensor image: 0, 90, 180 or 270
 * @return left, top, right, bottom of a square around the tap, kept inside the frame
 */
fun focusRect(x: Float, y: Float, rotation: Int, half: Int = 150): IntArray {
    val dx = x.coerceIn(0f, 1f) * 2000 - 1000
    val dy = y.coerceIn(0f, 1f) * 2000 - 1000
    val (sx, sy) = when (rotation) {
        90 -> dy to -dx
        180 -> -dx to -dy
        270 -> -dy to dx
        else -> dx to dy
    }
    val cx = sx.roundToInt().coerceIn(-1000 + half, 1000 - half)
    val cy = sy.roundToInt().coerceIn(-1000 + half, 1000 - half)
    return intArrayOf(cx - half, cy - half, cx + half, cy + half)
}
