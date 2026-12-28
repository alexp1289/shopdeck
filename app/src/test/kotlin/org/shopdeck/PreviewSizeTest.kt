/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import org.junit.Assert.assertEquals
import org.junit.Test
import org.shopdeck.system.previewSize

class PreviewSizeTest {
    @Test fun keepsTheShorterEdgeSharp() {
        assertEquals(540 to 1170, previewSize(1080, 2340, 540))
        assertEquals(960 to 540, previewSize(1920, 1080, 540))
        assertEquals(300 to 200, previewSize(300, 200, 540))
    }
}
