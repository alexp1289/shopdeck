/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File

/**
 * Android 11+ hides Android/data and Android/obb on every volume from other apps, even with
 * All files access. Detect those paths up front so the UI can say so.
 */
object Restricted {
    const val MESSAGE = "Restricted by Android OS."

    private val pattern = Regex(
        "^/(storage/emulated/\\d+|storage/self/primary|storage/[^/]+|sdcard)/Android/(data|obb)(/.*)?$",
        RegexOption.IGNORE_CASE, // shared storage and FAT/exFAT are case-insensitive
    )

    fun isRestricted(file: File, ownPackage: String = "org.shopdeck"): Boolean {
        val path = file.absoluteFile.toPath().normalize().toString()
        val match = pattern.matchEntire(path) ?: return false
        val rest = match.groupValues[3].trimStart('/')
        return rest.substringBefore('/') != ownPackage
    }
}
