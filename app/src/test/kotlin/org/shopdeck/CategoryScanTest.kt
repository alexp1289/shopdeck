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

    private fun file(path: String, modified: Long = 1_000_000, size: Int = 30_000) = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeBytes(ByteArray(size))
        setLastModified(modified)
    }

    private fun scan(shortcuts: List<File> = emptyList()) =
        MediaScan.scan(File(tmp.root, "internal"), shortcuts, isRestricted = { it.name == "obb" })

    @Test fun takesUsefulFilesAndLeavesAppClutter() {
        val wanted = listOf(
            "internal/DCIM/photo.jpg",
            "internal/Download/a/b/c/d/e/f/deep.txt",
            "internal/loose.pdf",
            "internal/Scan/Data/PDF/autel.pdf",
            "internal/Scan/Data/Image/saved.jpg",
            "internal/MaxiSysData/Shoot/shot.png",
            "internal/cnlaunch/X431/shoot/launch.jpg",
            "internal/UnknownVendor/data/Reports/unknown.pdf",
            "card/pinned/clip.mp4",
        )
        wanted.forEach { file(it) }
        file("internal/UnknownVendor/pinned/icons/mine.png", size = 100)
        listOf(
            "internal/SomeApp/art.jpg",
            "internal/SomeApp/readme.pdf",
            "internal/Scan/Vehicle/Europe/BMW/images/Service/art.png",
            "internal/Scan/Vehicle/Asia/Toyota/Reports/manual.pdf",
            "internal/Scan/images/banner.png",
            "internal/cnlaunch/X431/images/car.jpg",
            "internal/cnlaunch/X431/diagnostic/help.pdf",
            "internal/MaxiSysData/Shoot/notes.txt",
            "internal/UnknownVendor/data/Reports/logo.jpg",
            "internal/cnlaunch/X431/diagnostic/config.txt",
            "internal/Pictures/.thumbnails/t.jpg",
            "internal/Pictures/cache/c.jpg",
            "internal/obb/Reports/blocked.pdf",
            "card/other.jpg",
        ).forEach { file(it) }
        file("internal/DCIM/tiny.png", size = 100)
        val found = scan(listOf(File(tmp.root, "card/pinned"), File(tmp.root, "internal/UnknownVendor/pinned")))
        assertEquals(
            (wanted.map { File(it).name } + "mine.png").sorted(),
            found.map { it.file.name }.sorted(),
        )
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
