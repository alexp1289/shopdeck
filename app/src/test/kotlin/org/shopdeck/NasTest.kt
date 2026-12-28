/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.nas.BackupPlan
import org.shopdeck.nas.NasBackup
import org.shopdeck.nas.NasCodec
import org.shopdeck.nas.NasError
import org.shopdeck.nas.NasException
import org.shopdeck.nas.NasProfile
import org.shopdeck.nas.RemoteEntry
import org.shopdeck.nas.RemoteFs
import org.shopdeck.nas.RemoteStat
import org.shopdeck.nas.StoredNas
import org.shopdeck.storage.Conflict
import org.shopdeck.storage.Decision
import org.shopdeck.storage.Resolution
import org.shopdeck.storage.TransferListener
import org.shopdeck.storage.Verify

class NasTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A server in memory. [corrupt] damages uploads; [offline] drops the connection. */
    private class FakeFs(var corrupt: Boolean = false, var offline: Boolean = false) : RemoteFs {
        val files = HashMap<String, ByteArray>()
        val folders = HashSet<String>()
        override fun stat(path: String): RemoteStat? {
            if (offline) throw NasException(NasError.UNREACHABLE)
            return files[path]?.let { RemoteStat(it.size.toLong(), false) }
                ?: if (path in folders) RemoteStat(0, true) else null
        }
        override fun list(path: String) = emptyList<RemoteEntry>()
        override fun mkdir(path: String) {
            folders.add(path)
        }
        override fun create(path: String): OutputStream = object : ByteArrayOutputStream() {
            override fun close() {
                val bytes = toByteArray()
                if (corrupt && bytes.isNotEmpty()) bytes[0] = (bytes[0] + 1).toByte()
                files[path] = bytes
            }
        }
        override fun open(path: String): InputStream = ByteArrayInputStream(files.getValue(path))
        override fun rename(from: String, to: String, replace: Boolean) {
            check(replace || to !in files)
            files[to] = files.remove(from)!!
        }
        override fun delete(path: String) {
            files.remove(path)
        }
        override fun close() = Unit
    }

    private class Answer(private val resolution: Resolution) : TransferListener {
        override suspend fun onConflict(conflict: Conflict) = Decision(resolution)
    }

    private fun source(name: String, text: String) = File(tmp.root, name).apply { writeText(text) }

    private fun backUp(fs: FakeFs, files: List<File>, answer: Resolution = Resolution.CANCEL) = runBlocking {
        NasBackup(fs).run(BackupPlan.selection(files) { false }, "jobs", Verify.SHA256, Answer(answer))
    }

    @Test fun verifiesBeforeGivingAFileItsName() {
        val fs = FakeFs(corrupt = true)
        fs.files["jobs/a.txt"] = "old".toByteArray()
        val report = backUp(fs, listOf(source("a.txt", "new contents")), Resolution.OVERWRITE)
        assertEquals("Checksum check failed.", report.failures.single().reason)
        assertEquals(setOf("jobs/a.txt"), fs.files.keys)
        assertEquals("old", String(fs.files.getValue("jobs/a.txt")))
    }

    @Test fun skipsIdenticalFilesAndCanKeepBoth() {
        val fs = FakeFs()
        val file = source("a.txt", "one")
        assertEquals(1, backUp(fs, listOf(file)).done)
        assertEquals(1, backUp(fs, listOf(file)).skipped)
        file.writeText("two")
        assertTrue(backUp(fs, listOf(file)).cancelled)
        assertEquals(1, backUp(fs, listOf(file), Resolution.KEEP_BOTH).done)
        assertEquals(setOf("jobs/a.txt", "jobs/a (1).txt"), fs.files.keys)
    }

    @Test fun stopsWhenTheServerGoesAway() {
        val report = backUp(FakeFs(offline = true), listOf(source("a", "1"), source("b", "2"), source("c", "3")))
        assertEquals(0, report.done)
        assertEquals(2, report.failures.size)
        assertEquals("Stopped. Files not attempted: 2.", report.failures.last().reason)
    }

    @Test fun plansSafeNamesAndKeepsShortcutsApart() {
        val dir = tmp.newFolder("cam")
        File(dir, "12:30?.jpg").writeText("x")
        val shortcuts = BackupPlan.shortcuts(listOf("Jobs" to dir, "jobs" to dir)) { false }
        assertEquals(
            listOf("Favorite Folders/Jobs/12_30_.jpg", "Favorite Folders/jobs (2)/12_30_.jpg"),
            shortcuts.map { it.path },
        )
        val image = File(dir, "p.jpg")
        assertEquals(
            "Images/Internal Storage/cam/p.jpg",
            BackupPlan.category("Images", listOf(image), listOf("Internal Storage" to tmp.root)).single().path,
        )
    }

    @Test fun readsTypedProfilesAndStoredOnes() {
        val profile = NasProfile.parse("1", "", " smb://nas.local/ ", "", "\\backups\\", "a\\b/", "", "me").getOrThrow()
        assertEquals("nas.local", profile.host)
        assertEquals(445, profile.port)
        assertEquals("backups", profile.share)
        assertEquals("a/b", profile.folder)
        assertTrue(NasProfile.parse(null, "", "nas", "70000", "s", "", "", "").isFailure)
        assertTrue(NasProfile.parse(null, "", "nas", "", "a/b", "", "", "").isFailure)
        val entries = listOf(StoredNas(profile, "sealed"))
        assertEquals(entries, NasCodec.decode(NasCodec.encode(entries)))
        assertEquals(emptyList<StoredNas>(), NasCodec.decode("damaged"))
    }
}
