/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.storage.FileEntry
import org.shopdeck.storage.SortOrder
import org.shopdeck.storage.arranged
import org.shopdeck.storage.deleteTree

class FileManagementTest {
    @get:Rule val tmp = TemporaryFolder()

    private val entries = listOf(
        FileEntry(File("b.pdf"), false, 10, 3),
        FileEntry(File("A.mp4"), false, 30, 1),
        FileEntry(File("zeta"), true, 4096, 2),
        FileEntry(File("c.PDF"), false, 20, 2),
    )

    private fun names(order: SortOrder, query: String = "") =
        entries.arranged(order, query).map { it.file.name }

    @Test fun sortsWithFoldersFirst() {
        assertEquals(listOf("zeta", "A.mp4", "b.pdf", "c.PDF"), names(SortOrder.NAME_ASC))
        assertEquals(listOf("zeta", "c.PDF", "b.pdf", "A.mp4"), names(SortOrder.NAME_DESC))
        assertEquals(listOf("zeta", "b.pdf", "c.PDF", "A.mp4"), names(SortOrder.NEWEST))
        assertEquals(listOf("zeta", "A.mp4", "c.PDF", "b.pdf"), names(SortOrder.OLDEST))
        assertEquals(listOf("zeta", "A.mp4", "c.PDF", "b.pdf"), names(SortOrder.LARGEST))
        assertEquals(listOf("zeta", "b.pdf", "c.PDF", "A.mp4"), names(SortOrder.SMALLEST))
        assertEquals(listOf("zeta", "A.mp4", "b.pdf", "c.PDF"), names(SortOrder.TYPE))
    }

    @Test fun filtersByPartialNameIgnoringCase() {
        assertEquals(listOf("b.pdf", "c.PDF"), names(SortOrder.NAME_ASC, " pdf "))
        assertEquals(emptyList<String>(), names(SortOrder.NAME_ASC, "missing"))
    }

    @Test fun deletesAFolderWithoutFollowingLinks() {
        val outside = tmp.newFolder("keep")
        val precious = File(outside, "report.pdf").apply { writeText("x") }
        val doomed = tmp.newFolder("doomed")
        File(doomed, "sub").mkdir()
        File(doomed, "sub/a.txt").writeText("a")
        Files.createSymbolicLink(File(doomed, "link").toPath(), outside.toPath())
        assertTrue(deleteTree(doomed))
        assertFalse(doomed.exists())
        assertTrue(precious.exists())
    }

    @Test fun leavesRestrictedFoldersAndReportsIt() {
        val dir = tmp.newFolder("d")
        val blocked = File(dir, "blocked").apply { mkdir() }
        assertFalse(deleteTree(dir) { it == blocked })
        assertTrue(blocked.exists())
    }
}

class FolderStatsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun countsDirectItemsAndSizesTheWholeTree() {
        val dir = tmp.newFolder("d")
        File(dir, "a.txt").writeText("12345")
        File(dir, "sub").mkdir()
        File(dir, "sub/b.txt").writeText("123")
        val outside = tmp.newFolder("outside").also { File(it, "big").writeText("x".repeat(100)) }
        Files.createSymbolicLink(File(dir, "link").toPath(), outside.toPath())

        val all = org.shopdeck.storage.folderStats(dir)
        assertEquals(3, all.items)
        assertEquals(8L, all.bytes)
        assertTrue(all.complete)
        assertFalse(org.shopdeck.storage.folderStats(dir, maxEntries = 1).complete)
    }
}
