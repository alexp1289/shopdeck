/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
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
    /** Mounted internal storage, SD cards and USB OTG drives. */
    fun list(context: Context): List<Volume> {
        val storage = context.getSystemService(StorageManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // With All files access this includes USB drives, which have no app-specific dir.
            storage.storageVolumes.mapNotNull { info ->
                // Absent, ejecting and unformatted volumes are left out entirely.
                if (!isMounted(info.state)) return@mapNotNull null
                val root = info.directory ?: return@mapNotNull null
                volume(context, info, root, writable = info.state == Environment.MEDIA_MOUNTED)
            }
        } else {
            // Android 10 has no StorageVolume.directory, and cannot write removable volumes by path.
            context.getExternalFilesDirs(null).filterNotNull().mapNotNull { appDir ->
                val info = storage.getStorageVolume(appDir)?.takeIf { isMounted(it.state) }
                    ?: return@mapNotNull null
                val root = File(appDir.path.substringBefore("/Android/data/"))
                volume(context, info, root, writable = info.isPrimary)
            }
        }
    }

    private fun isMounted(state: String) =
        state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY

    private fun volume(context: Context, info: StorageVolume, root: File, writable: Boolean): Volume? {
        val id = if (info.isPrimary) PRIMARY_VOLUME else info.uuid ?: return null
        return Volume(
            id = id,
            label = if (info.isPrimary) "Internal Storage"
            else info.getDescription(context).orEmpty().ifBlank { "USB Drive" },
            root = root,
            removable = info.isRemovable,
            writable = writable,
        )
    }
}
