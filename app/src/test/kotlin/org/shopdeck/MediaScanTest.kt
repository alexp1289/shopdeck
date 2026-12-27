/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.storage.FileScanner
import org.shopdeck.storage.MediaKind

class MediaScanTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun classifiesByExtension() {
        assertEquals(MediaKind.VIDEO, MediaKind.of(File("Screen_Recording.MKV")))
        assertEquals(MediaKind.PHOTO, MediaKind.of(File("a.JPG")))
        assertEquals(MediaKind.PDF, MediaKind.of(File("r.pdf")))
        assertNull(MediaKind.of(File("notes.txt")))
    }

    @Test fun findsMediaNewestFirstAcrossOverlappingRoots() {
        fun file(path: String, modified: Long) = File(tmp.root, path).apply {
            parentFile!!.mkdirs()
            writeText("x")
            setLastModified(modified)
        }
        file("DCIM/Camera/a.jpg", 1_000_000)
        file("DCIM/Camera/b.mp4", 3_000_000)
        file("DCIM/.thumbnails/t.jpg", 4_000_000)
        file("DCIM/notes.txt", 5_000_000)
        file("DCIM/c.pdf", 2_000_000)
        val roots = listOf(File(tmp.root, "DCIM"), File(tmp.root, "DCIM/Camera"), File(tmp.root, "Movies"))
        val found = FileScanner.find(roots, MediaKind.ALL_EXTENSIONS)
        assertEquals(listOf("b.mp4", "c.pdf", "a.jpg"), found.map { it.name })
    }
}
