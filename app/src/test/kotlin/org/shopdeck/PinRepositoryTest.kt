/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.data.PinCodec
import org.shopdeck.data.PinRepository
import org.shopdeck.data.PinnedFolder
import org.shopdeck.storage.Restricted

class PinRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun pin(path: String) = PinnedFolder(volumeId = "primary", relativePath = path)

    @Test fun persistsEditsAndOrder() {
        val file = File(tmp.root, "pins.json")
        val repo = PinRepository(file)
        val a = pin("Reports")
        val b = pin("Scans")
        assertTrue(repo.add(a))
        assertTrue(repo.add(b))
        assertFalse(repo.add(pin("reports")))
        repo.move(b.id, -1)
        repo.rename(a.id, "  Customer reports ")
        val reloaded = PinRepository(file).pins.value
        assertEquals(listOf("Scans", "Customer reports"), reloaded.map { it.displayName })
    }

    @Test fun backupRoundTripAndMerge() {
        val repo = PinRepository(File(tmp.root, "pins.json"))
        repo.add(pin("A"))
        val backup = File(tmp.root, "backup/pins.json")
        repo.exportTo(backup)
        repo.add(pin("B"))
        assertEquals(2, repo.import(backup, replace = false))
        assertEquals(1, repo.import(backup, replace = true))
    }

    @Test fun rejectsForeignAndUnsafeBackups() {
        assertThrows(IllegalArgumentException::class.java) { PinCodec.decode("{}") }
        assertThrows(IllegalArgumentException::class.java) { PinCodec.decode("not json") }
        val unsafe = PinCodec.encode(listOf(pin("a/../../b")))
        assertThrows(IllegalArgumentException::class.java) { PinCodec.decode(unsafe) }
    }

    @Test fun resolvesAgainstMountedVolumes() {
        val roots = mapOf("primary" to File("/storage/emulated/0"), "1A2B-3C4D" to File("/storage/1A2B-3C4D"))
        val found = PinnedFolder.fromDirectory(File("/storage/1A2B-3C4D/Jobs"), roots)!!
        assertEquals("1A2B-3C4D", found.volumeId)
        assertEquals("Jobs", found.relativePath)
        assertNull(found.resolve(mapOf("primary" to File("/storage/emulated/0"))))
    }

    @Test fun detectsRestrictedPaths() {
        fun r(p: String) = Restricted.isRestricted(File(p))
        assertTrue(r("/storage/emulated/0/Android/data"))
        assertTrue(r("/storage/emulated/0/android/DATA/com.x/files"))
        assertTrue(r("/storage/1A2B-3C4D/Android/obb/com.x"))
        assertTrue(r("/sdcard/Download/../Android/data"))
        assertFalse(r("/storage/emulated/0/Android/media"))
        assertFalse(r("/storage/emulated/0/Android/data/org.shopdeck/files"))
        assertFalse(r("/storage/emulated/0/Documents/Android/data"))
    }
}
