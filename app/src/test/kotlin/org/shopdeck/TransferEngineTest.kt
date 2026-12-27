/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.storage.Conflict
import org.shopdeck.storage.Decision
import org.shopdeck.storage.Resolution
import org.shopdeck.storage.TransferEngine
import org.shopdeck.storage.TransferListener
import org.shopdeck.storage.TransferMode
import org.shopdeck.storage.Verify

class TransferEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private val engine = TransferEngine()

    private fun answer(resolution: Resolution) = object : TransferListener {
        override suspend fun onConflict(conflict: Conflict) = Decision(resolution)
    }

    private fun write(path: String, text: String) =
        File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    private fun dir(path: String) = File(tmp.root, path).apply { mkdirs() }

    private fun leftovers() = tmp.root.walk().filter { it.name.endsWith(".part") }.toList()

    @Test fun copiesTreeWithChecksumAndKeepsOriginals() = runTest {
        write("src/job/a.txt", "alpha")
        write("src/job/sub/b.txt", "beta")
        val report = engine.transfer(listOf(dir("src/job")), dir("dst"), TransferMode.COPY, Verify.SHA256, answer(Resolution.SKIP))
        assertEquals(2, report.done)
        assertEquals("beta", File(tmp.root, "dst/job/sub/b.txt").readText())
        assertTrue(File(tmp.root, "src/job/a.txt").exists())
        assertTrue(leftovers().isEmpty())
    }

    @Test fun moveKeepsSkippedOriginals() = runTest {
        write("src/job/a.txt", "new")
        write("src/job/b.txt", "beta")
        write("dst/job/a.txt", "old")
        val report = engine.transfer(listOf(dir("src/job")), dir("dst"), TransferMode.MOVE, Verify.SIZE, answer(Resolution.SKIP))
        assertEquals(1, report.skipped)
        assertEquals("old", File(tmp.root, "dst/job/a.txt").readText())
        assertTrue(File(tmp.root, "src/job/a.txt").exists())
        assertFalse(File(tmp.root, "src/job/b.txt").exists())
    }

    @Test fun overwriteAndKeepBoth() = runTest {
        val source = write("src/a.txt", "new")
        write("dst/a.txt", "old")
        engine.transfer(listOf(source), dir("dst"), TransferMode.COPY, Verify.SIZE, answer(Resolution.KEEP_BOTH))
        assertEquals("old", File(tmp.root, "dst/a.txt").readText())
        assertEquals("new", File(tmp.root, "dst/a (1).txt").readText())
        engine.transfer(listOf(source), dir("dst"), TransferMode.COPY, Verify.SIZE, answer(Resolution.OVERWRITE))
        assertEquals("new", File(tmp.root, "dst/a.txt").readText())
    }

    @Test fun cancelLeavesOriginalAndTargetAlone() = runTest {
        val source = write("src/a.txt", "new")
        write("dst/a.txt", "old")
        val report = engine.transfer(listOf(source), dir("dst"), TransferMode.MOVE, Verify.SIZE, answer(Resolution.CANCEL))
        assertTrue(report.cancelled)
        assertTrue(source.exists())
        assertEquals("old", File(tmp.root, "dst/a.txt").readText())
        assertTrue(leftovers().isEmpty())
    }

    @Test fun refusesFolderIntoItself() = runTest {
        write("src/a.txt", "x")
        val report = engine.transfer(listOf(dir("src")), dir("src/inner"), TransferMode.MOVE, Verify.SIZE, answer(Resolution.SKIP))
        assertEquals(1, report.failures.size)
        assertTrue(File(tmp.root, "src/a.txt").exists())
    }

    @Test fun moveOntoItselfIsANoOp() = runTest {
        val source = write("src/a.txt", "x")
        val report = engine.transfer(listOf(source), dir("src"), TransferMode.MOVE, Verify.SIZE, answer(Resolution.OVERWRITE))
        assertEquals(1, report.skipped)
        assertEquals("x", source.readText())
    }
}
