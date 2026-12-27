/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.shopdeck.scan.focusRect

class FocusAreaTest {
    @Test fun centreStaysCentredAtEveryRotation() {
        for (rotation in listOf(0, 90, 180, 270)) {
            assertArrayEquals(intArrayOf(-150, -150, 150, 150), focusRect(0.5f, 0.5f, rotation))
        }
    }

    @Test fun cornersFollowTheRotationAndStayInside() {
        // Top-right of an upright portrait preview is the sensor's top-left.
        assertArrayEquals(intArrayOf(-1000, -1000, -700, -700), focusRect(1f, 0f, 90))
        assertArrayEquals(intArrayOf(700, -1000, 1000, -700), focusRect(1f, 0f, 0))
        assertArrayEquals(intArrayOf(-1000, 700, -700, 1000), focusRect(1f, 0f, 180))
        assertArrayEquals(intArrayOf(700, 700, 1000, 1000), focusRect(1f, 0f, 270))
    }
}
