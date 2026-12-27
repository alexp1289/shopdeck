/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

/**
 * Picks the microSD card among mounted volumes. Android has no public "is SD" flag, so this relies
 * on the system's volume description: prefer one naming "SD", never one naming "USB".
 */
fun <T> pickSdCard(volumes: List<T>, removable: (T) -> Boolean, label: (T) -> String): T? {
    val candidates = volumes.filter { removable(it) && !label(it).contains("usb", ignoreCase = true) }
    return candidates.firstOrNull { label(it).contains("sd", ignoreCase = true) }
        ?: candidates.firstOrNull()
}
