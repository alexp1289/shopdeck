/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.storage.MediaKind
import org.shopdeck.storage.MediaScan

class CategoryScanTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String, modified: Long = 1_000_000) = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeText("x")
        setLastModified(modified)
    }

    private fun scan(shortcuts: List<File> = emptyList()) =
        MediaScan.scan(File(tmp.root, "internal"), shortcuts, isRestricted = { it.name == "obb" })

    @Test fun searchesAllOfInternalStorageAndShortcutsOnly() {
        file("internal/a/b/c/d/e/f/g/deep.pdf")
        file("internal/top.jpg")
        file("internal/obb/blocked.jpg")
        file("internal/.cache/hidden.jpg")
        file("internal/vendor/notes.bin")
        file("card/other.jpg")
        file("card/pinned/clip.mp4")
        val names = scan(listOf(File(tmp.root, "card/pinned"), File(tmp.root, "internal/a"))).map { it.file.name }
        assertEquals(listOf("clip.mp4", "deep.pdf", "top.jpg"), names.sorted())
    }

    @Test fun groupsByFolderAndHidesWholeTrees() {
        file("internal/vendor/img/1.jpg", 1_000_000)
        file("internal/vendor/img/2.jpg", 3_000_000)
        file("internal/vendor/img/icons/3.jpg", 5_000_000)
        file("internal/shots/4.jpg", 4_000_000)
        file("internal/vendorX/5.jpg", 2_000_000)
        val items = scan()
        val photos = setOf(MediaKind.PHOTO)
        val folders = MediaScan.folders(MediaScan.visible(items, photos, emptySet()))
        assertEquals(listOf("icons", "shots", "img", "vendorX"), folders.map { it.dir.name })
        assertEquals(2, folders[2].count)
        val hidden = setOf(File(tmp.root, "internal/vendor").path)
        assertEquals(
            listOf("4.jpg", "5.jpg"),
            MediaScan.visible(items, photos, hidden).map { it.file.name },
        )
    }
}
