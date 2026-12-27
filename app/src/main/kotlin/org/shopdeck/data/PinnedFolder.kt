/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.data

import java.io.File
import java.util.UUID

/** Volume id of built-in shared storage. Removable volumes use their UUID, e.g. "1A2B-3C4D". */
const val PRIMARY_VOLUME = "primary"

/**
 * A folder shortcut. The location is stored as (volume, relative path) so a backup stays valid
 * if the mount point differs. [alias] is display-only; the directory is never renamed.
 * Display order is the position in the list.
 */
data class PinnedFolder(
    val id: String = UUID.randomUUID().toString(),
    val volumeId: String,
    val relativePath: String,
    val alias: String? = null,
) {
    val displayName: String
        get() = alias?.takeIf { it.isNotBlank() }
            ?: relativePath.substringAfterLast('/').ifEmpty {
                if (volumeId == PRIMARY_VOLUME) "Internal storage" else "SD card $volumeId"
            }

    /** Null when the volume is not mounted. */
    fun resolve(volumeRoots: Map<String, File>): File? {
        val root = volumeRoots[volumeId] ?: return null
        return if (relativePath.isEmpty()) root else File(root, relativePath)
    }

    fun sameTarget(other: PinnedFolder) =
        volumeId == other.volumeId && relativePath.equals(other.relativePath, ignoreCase = true)

    companion object {
        /** Returns null if [dir] is not on any of the given volumes. */
        fun fromDirectory(dir: File, volumeRoots: Map<String, File>): PinnedFolder? =
            volumeRoots.entries.firstNotNullOfOrNull { (id, root) ->
                when {
                    dir.path == root.path -> PinnedFolder(volumeId = id, relativePath = "")
                    dir.path.startsWith(root.path + "/") ->
                        PinnedFolder(volumeId = id, relativePath = dir.path.removePrefix(root.path + "/"))
                    else -> null
                }
            }
    }
}
