/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import android.content.Context
import android.os.Build
import android.os.storage.StorageManager
import java.io.File
import org.shopdeck.data.PRIMARY_VOLUME

data class Volume(
    val id: String,
    val label: String,
    val root: File,
    val removable: Boolean,
    val writable: Boolean,
)

object Volumes {
    /** Mounted volumes. Derived from app-specific dirs, which works on API 29 and later alike. */
    fun list(context: Context): List<Volume> {
        val storage = context.getSystemService(StorageManager::class.java)
        return context.getExternalFilesDirs(null).filterNotNull().mapNotNull { appDir ->
            val root = File(appDir.path.substringBefore("/Android/data/"))
            val info = storage.getStorageVolume(appDir) ?: return@mapNotNull null
            val id = if (info.isPrimary) PRIMARY_VOLUME else info.uuid ?: return@mapNotNull null
            Volume(
                id = id,
                label = if (info.isPrimary) "Internal storage" else info.getDescription(context),
                root = root,
                removable = info.isRemovable,
                // Android 10 does not let apps write to removable volumes by file path.
                writable = info.isPrimary || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
            )
        }
    }
}
