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

    @Test fun searchesStandardFoldersAndShortcutsOnly() {
        file("internal/DCIM/a/b/c/d/e/f/deep.jpg")
        file("internal/Download/report.pdf")
        file("internal/Pictures/Screenshots/shot.png")
        file("internal/Download/.cache/hidden.jpg")
        file("internal/Scan/Vehicle/art.png")
        file("internal/loose.pdf")
        file("card/Download/other.jpg")
        file("card/pinned/clip.mp4")
        val names = scan(listOf(File(tmp.root, "card/pinned"), File(tmp.root, "internal/DCIM/a"))).map { it.file.name }
        assertEquals(listOf("clip.mp4", "deep.jpg", "report.pdf", "shot.png"), names.sorted())
    }

    @Test fun groupsByFolderAndHidesWholeTrees() {
        file("internal/Pictures/vendor/img/1.jpg", 1_000_000)
        file("internal/Pictures/vendor/img/2.jpg", 3_000_000)
        file("internal/Pictures/vendor/img/more/3.jpg", 5_000_000)
        file("internal/Pictures/shots/4.jpg", 4_000_000)
        file("internal/Pictures/vendorX/5.jpg", 2_000_000)
        val items = scan()
        val photos = setOf(MediaKind.PHOTO)
        val folders = MediaScan.folders(MediaScan.visible(items, photos, emptySet()))
        assertEquals(listOf("more", "shots", "img", "vendorX"), folders.map { it.dir.name })
        assertEquals(2, folders[2].count)
        val hidden = setOf(File(tmp.root, "internal/Pictures/vendor").path)
        assertEquals(
            listOf("4.jpg", "5.jpg"),
            MediaScan.visible(items, photos, hidden).map { it.file.name },
        )
    }
}
