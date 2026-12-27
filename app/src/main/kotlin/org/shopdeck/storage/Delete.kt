/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File
import java.nio.file.Files

/**
 * Permanently deletes [file], including a folder's contents. A link is removed without touching
 * what it points to, and Android's restricted folders are left alone.
 *
 * @return false if anything could not be deleted.
 */
fun deleteTree(file: File, isRestricted: (File) -> Boolean = { Restricted.isRestricted(it) }): Boolean {
    if (isRestricted(file)) return false
    var complete = true
    if (file.isDirectory && !Files.isSymbolicLink(file.toPath())) {
        val children = file.listFiles() ?: return false
        for (child in children) if (!deleteTree(child, isRestricted)) complete = false
    }
    return file.delete() && complete
}
