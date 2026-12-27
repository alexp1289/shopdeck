/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.shopdeck.storage.pickSdCard

class SdCardTest {
    private fun pick(vararg volumes: Pair<String, Boolean>) =
        pickSdCard(volumes.toList(), { it.second }, { it.first })?.first

    @Test fun choosesTheCardNotInternalOrUsb() {
        assertEquals("SD card", pick("Internal storage" to false, "USB drive" to true, "SD card" to true))
        assertEquals("SanDisk SD card", pick("Other" to true, "SanDisk SD card" to true))
        assertEquals("Carte mémoire", pick("Carte mémoire" to true))
        assertNull(pick("Internal storage" to false, "SanDisk USB drive" to true))
    }
}
