/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.nas

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import org.shopdeck.storage.Conflict
import org.shopdeck.storage.Failure
import org.shopdeck.storage.Progress
import org.shopdeck.storage.Resolution
import org.shopdeck.storage.Restricted
import org.shopdeck.storage.TransferListener
import org.shopdeck.storage.TransferReport
import org.shopdeck.storage.Verify

/** One file to send, and where it goes under the chosen NAS folder. */
data class BackupItem(val source: File, val path: String)

/** Works out what to send. Blocking: it walks folders. */
object BackupPlan {
    /** Characters a Windows or NAS file name cannot hold. */
    private val unsafe = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")

    fun safeName(name: String): String =
        name.replace(unsafe, "_").trimEnd('.', ' ').ifEmpty { "_" }

    private fun walk(
        file: File,
        path: String,
        out: MutableList<BackupItem>,
        isRestricted: (File) -> Boolean,
    ) {
        if (isRestricted(file) || Files.isSymbolicLink(file.toPath())) return
        if (file.isDirectory) {
            val children = file.listFiles() ?: throw IOException("Could not read the folder ${file.name}.")
            children.sortedBy { it.name }.forEach { walk(it, joinPath(path, safeName(it.name)), out, isRestricted) }
        } else {
            out.add(BackupItem(file, path))
        }
    }

    /** Selected files and folders, each under its own name. */
    fun selection(sources: List<File>, isRestricted: (File) -> Boolean = { Restricted.isRestricted(it) }) =
        buildList { sources.forEach { walk(it, safeName(it.name), this, isRestricted) } }

    /** Favorite Folders, each in a folder named after it. [folders] pairs a display name with the folder. */
    fun shortcuts(
        folders: List<Pair<String, File>>,
        isRestricted: (File) -> Boolean = { Restricted.isRestricted(it) },
    ) = buildList {
        val used = HashSet<String>()
        folders.forEach { (name, dir) ->
            val base = safeName(name)
            val unique = generateSequence(1) { it + 1 }
                .map { if (it == 1) base else "$base ($it)" }
                .first { used.add(it.lowercase()) }
            walk(dir, joinPath("Favorite Folders", unique), this, isRestricted)
        }
    }

    /** A category's files, keeping where each sits on its drive. [volumes] pairs a label with its root. */
    fun category(title: String, files: List<File>, volumes: List<Pair<String, File>>) = files.map { file ->
        val volume = volumes.firstOrNull { file.path.startsWith(it.second.path + "/") }
        val relative = volume?.let { file.path.removePrefix(it.second.path + "/") } ?: file.name
        val parts = listOf(title, volume?.first.orEmpty()) + relative.split('/')
        BackupItem(file, joinPath(*parts.filter { it.isNotEmpty() }.map(::safeName).toTypedArray()))
    }
}

/**
 * Sends files to a server with the same guarantees as a local copy: each is written under a
 * temporary name, checked by size (and SHA-256, read back from the server) and only then given its
 * real name, so an existing file survives a failed overwrite. A file already there with identical
 * contents is skipped.
 */
class NasBackup(private val fs: RemoteFs, private val location: (String) -> String = { it }) {

    private class Cancelled : Exception()

    suspend fun run(
        items: List<BackupItem>,
        destination: String,
        verify: Verify,
        listener: TransferListener,
    ): TransferReport {
        val total = items.sumOf { it.source.length() }
        var bytes = 0L
        var done = 0
        var skipped = 0
        var forAll: Resolution? = null
        var cancelled = false
        val failures = mutableListOf<Failure>()
        val folders = HashSet<String>()

        fun checkCancelled() {
            if (listener.isCancelled()) throw Cancelled()
        }

        fun digestOf(input: InputStream): ByteArray {
            val digest = MessageDigest.getInstance("SHA-256")
            input.use {
                val buffer = ByteArray(BUFFER)
                while (true) {
                    checkCancelled()
                    val n = it.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest()
        }

        fun makeFolders(path: String) {
            var current = ""
            for (part in path.split('/').filter { it.isNotEmpty() }) {
                current = joinPath(current, part)
                if (current in folders) continue
                val there = fs.stat(current)
                if (there == null) fs.mkdir(current)
                else if (!there.isDirectory) throw IOException("A file is in the way of the folder $current.")
                folders.add(current)
            }
        }

        try {
            for ((index, item) in items.withIndex()) {
                checkCancelled()
                val source = item.source
                var temp: String? = null
                try {
                    val length = source.length()
                    val modified = source.lastModified()
                    if (!source.isFile) throw IOException("No longer exists.")
                    var target = joinPath(destination, item.path)
                    val parent = target.substringBeforeLast('/', "")
                    makeFolders(parent)

                    var replace = false
                    val there = fs.stat(target)
                    if (there != null) {
                        if (there.isDirectory) throw IOException("A folder on the NAS has this name.")
                        val identical = verify == Verify.SHA256 && there.size == length &&
                            digestOf(source.inputStream()).contentEquals(digestOf(fs.open(target)))
                        val choice = if (identical) {
                            Resolution.SKIP
                        } else {
                            forAll ?: listener.onConflict(
                                Conflict(source, File(target.substringAfterLast('/')), location(parent), there.size),
                            ).also { if (it.applyToAll) forAll = it.resolution }.resolution
                        }
                        when (choice) {
                            Resolution.OVERWRITE -> replace = true
                            Resolution.KEEP_BOTH -> target = freeName(target)
                            Resolution.SKIP -> {
                                skipped++
                                bytes += length
                                listener.onProgress(Progress(source.name, bytes, total))
                                continue
                            }
                            Resolution.CANCEL -> throw Cancelled()
                        }
                    }

                    val part = joinPath(parent, ".shopdeck-${UUID.randomUUID()}.part")
                    temp = part
                    val digest = MessageDigest.getInstance("SHA-256")
                    var written = 0L
                    source.inputStream().use { input ->
                        fs.create(part).use { output ->
                            val buffer = ByteArray(BUFFER)
                            while (true) {
                                checkCancelled()
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                                written += n
                                bytes += n
                                listener.onProgress(Progress(source.name, bytes, total))
                            }
                        }
                    }
                    if (written != length || fs.stat(part)?.size != length) throw IOException("Size check failed.")
                    if (verify == Verify.SHA256) {
                        listener.onProgress(Progress("Verifying ${source.name}", bytes, total))
                        if (!digest.digest().contentEquals(digestOf(fs.open(part)))) {
                            throw IOException("Checksum check failed.")
                        }
                    }
                    if (source.length() != length || source.lastModified() != modified) {
                        throw IOException("Original changed during transfer.")
                    }
                    fs.setModified(part, modified)
                    fs.rename(part, target, replace)
                    temp = null
                    done++
                } catch (e: IOException) {
                    failures += Failure(source.path, e.message ?: e.javaClass.simpleName)
                    // With the NAS gone, every remaining file would only time out in turn.
                    if (e is NasException && e.error in FATAL) {
                        val left = items.size - index - 1
                        if (left > 0) failures += Failure(location(destination), "Stopped. Files not attempted: $left.")
                        break
                    }
                } catch (e: SecurityException) {
                    failures += Failure(source.path, "Access denied.")
                } finally {
                    temp?.let { runCatching { if (fs.stat(it) != null) fs.delete(it) } }
                }
            }
        } catch (e: Cancelled) {
            cancelled = true
        }
        return TransferReport(done, skipped, failures, cancelled)
    }

    private fun freeName(path: String): String {
        val parent = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        return generateSequence(1) { it + 1 }
            .map { joinPath(parent, "${name.substring(0, dot)} ($it)${name.substring(dot)}") }
            .first { fs.stat(it) == null }
    }

    private companion object {
        const val BUFFER = 256 * 1024
        val FATAL = setOf(NasError.UNREACHABLE, NasError.DISK_FULL, NasError.AUTH)
    }
}
