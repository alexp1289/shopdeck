/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

enum class TransferMode { COPY, MOVE }
enum class Verify { SIZE, SHA256 }
enum class Resolution { OVERWRITE, SKIP, KEEP_BOTH, CANCEL }
data class Decision(val resolution: Resolution, val applyToAll: Boolean = false)
data class Conflict(
    val source: File,
    val target: File,
    val targetLocation: String = target.parent.orEmpty(),
    val targetSize: Long = target.length(),
)
data class Progress(val name: String, val bytesDone: Long, val bytesTotal: Long)
data class Failure(val path: String, val reason: String)
data class TransferReport(
    val done: Int,
    val skipped: Int,
    val failures: List<Failure>,
    val cancelled: Boolean,
)

interface TransferListener {
    suspend fun onConflict(conflict: Conflict): Decision
    fun onProgress(progress: Progress) {}
    fun isCancelled(): Boolean = false
}

/**
 * Copy/Move with these guarantees:
 *  - data is written to a temporary file, flushed and verified before it takes the target name,
 *    so an existing target survives a failed overwrite;
 *  - Move deletes an original only after its own copy passed verification;
 *  - a source directory is removed only once it is empty, so skipped or failed files remain.
 */
class TransferEngine(private val isRestricted: (File) -> Boolean = { Restricted.isRestricted(it) }) {

    private class Cancelled : Exception()

    private class Run(
        val mode: TransferMode,
        val verify: Verify,
        val listener: TransferListener,
        val total: Long,
    ) {
        var bytes = 0L
        var done = 0
        var skipped = 0
        var forAll: Resolution? = null
        val failures = mutableListOf<Failure>()

        fun checkCancelled() {
            if (listener.isCancelled()) throw Cancelled()
        }
    }

    suspend fun transfer(
        sources: List<File>,
        destination: File,
        mode: TransferMode,
        verify: Verify,
        listener: TransferListener,
    ): TransferReport {
        fun refused(reason: String) =
            TransferReport(0, 0, listOf(Failure(destination.path, reason)), false)

        if (isRestricted(destination)) return refused(Restricted.MESSAGE)
        if (!destination.isDirectory) return refused("Destination folder is not available.")
        val total = sources.sumOf { sizeOf(it) }
        // A move within one volume is a rename and needs no space, so only Copy is pre-checked.
        if (mode == TransferMode.COPY && total > destination.usableSpace) {
            return refused("Not enough free space on destination.")
        }

        val run = Run(mode, verify, listener, total)
        var cancelled = false
        try {
            for (source in sources) {
                run.checkCancelled()
                when {
                    !source.exists() -> run.failures += Failure(source.path, "No longer exists.")
                    source.isDirectory && isInside(destination, source) ->
                        run.failures += Failure(source.path, "Destination is inside this folder.")
                    else -> entry(run, source, File(destination, source.name))
                }
            }
        } catch (e: Cancelled) {
            cancelled = true
        }
        return TransferReport(run.done, run.skipped, run.failures, cancelled)
    }

    private suspend fun entry(run: Run, source: File, wanted: File) {
        run.checkCancelled()
        if (isRestricted(source)) {
            run.failures += Failure(source.path, Restricted.MESSAGE)
            return
        }
        if (Files.isSymbolicLink(source.toPath())) {
            run.failures += Failure(source.path, "Links are not transferred.")
            return
        }

        var target = wanted
        var overwrite = false
        if (target.exists()) {
            val same = Files.isSameFile(source.toPath(), target.toPath())
            if (same && run.mode == TransferMode.MOVE) {
                run.skipped++
                return
            }
            if (same) {
                target = freeName(target)
            } else if (source.isDirectory && target.isDirectory) {
                // Merge; conflicts are resolved per file below.
            } else if (source.isDirectory != target.isDirectory) {
                run.failures += Failure(source.path, "A file and a folder share this name.")
                return
            } else {
                val choice = run.forAll ?: run.listener.onConflict(Conflict(source, target)).let {
                    if (it.applyToAll) run.forAll = it.resolution
                    it.resolution
                }
                when (choice) {
                    Resolution.OVERWRITE -> overwrite = true
                    Resolution.KEEP_BOTH -> target = freeName(target)
                    Resolution.SKIP -> {
                        run.skipped++
                        return
                    }
                    Resolution.CANCEL -> throw Cancelled()
                }
            }
        }

        // Same-volume move: an atomic rename, nothing to verify. Fails across volumes.
        if (run.mode == TransferMode.MOVE && !target.exists()) {
            val size = sizeOf(source)
            if (source.renameTo(target)) {
                run.bytes += size
                run.done++
                run.listener.onProgress(Progress(source.name, run.bytes, run.total))
                return
            }
        }

        if (source.isDirectory) directory(run, source, target) else file(run, source, target, overwrite)
    }

    private suspend fun directory(run: Run, source: File, target: File) {
        if (!target.isDirectory && !target.mkdir()) {
            run.failures += Failure(target.path, "Could not create folder.")
            return
        }
        val children = source.listFiles()
        if (children == null) {
            run.failures += Failure(source.path, "Folder could not be read.")
            return
        }
        for (child in children) entry(run, child, File(target, child.name))
        if (run.mode == TransferMode.MOVE && source.list()?.isEmpty() == true) source.delete()
    }

    private fun file(run: Run, source: File, target: File, overwrite: Boolean) {
        val temp = File(target.parentFile, ".shopdeck-${UUID.randomUUID()}.part")
        try {
            val length = source.length()
            val modified = source.lastModified()
            if (length > temp.parentFile!!.usableSpace) throw IOException("Not enough free space.")

            val digest = if (run.verify == Verify.SHA256) sha256() else null
            var written = 0L
            FileInputStream(source).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        run.checkCancelled()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest?.update(buffer, 0, n)
                        written += n
                        run.bytes += n
                        run.listener.onProgress(Progress(source.name, run.bytes, run.total))
                    }
                    output.fd.sync()
                }
            }

            if (written != length || temp.length() != length) throw IOException("Size check failed.")
            if (digest != null && !digest.digest().contentEquals(hash(run, temp))) {
                throw IOException("Checksum check failed.")
            }
            if (source.length() != length || source.lastModified() != modified) {
                throw IOException("Original changed during transfer.")
            }

            temp.setLastModified(modified)
            if (overwrite) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(temp.toPath(), target.toPath())
            }

            if (run.mode == TransferMode.MOVE && !source.delete()) {
                run.failures += Failure(source.path, "Copied, but the original could not be deleted.")
            } else {
                run.done++
            }
        } catch (e: IOException) {
            run.failures += Failure(source.path, e.message ?: e.javaClass.simpleName)
        } catch (e: SecurityException) {
            run.failures += Failure(source.path, "Access denied.")
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun hash(run: Run, file: File): ByteArray {
        val digest = sha256()
        FileInputStream(file).use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                run.checkCancelled()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest()
    }

    private fun sha256() = MessageDigest.getInstance("SHA-256")

    private fun sizeOf(file: File): Long = when {
        Files.isSymbolicLink(file.toPath()) || isRestricted(file) -> 0
        file.isDirectory -> file.listFiles()?.sumOf { sizeOf(it) } ?: 0
        else -> file.length()
    }

    /** True if [dir] is [ancestor] or lies under it. Uses file identity, so case aliases count. */
    private fun isInside(dir: File, ancestor: File): Boolean =
        generateSequence(dir.canonicalFile) { it.parentFile }
            .any { Files.isSameFile(it.toPath(), ancestor.toPath()) }

    private fun freeName(file: File): File {
        val stem = if (file.isDirectory) file.name else file.nameWithoutExtension.ifEmpty { file.name }
        val ext = if (file.isDirectory || file.nameWithoutExtension.isEmpty()) "" else
            file.extension.let { if (it.isEmpty()) "" else ".$it" }
        return generateSequence(1) { it + 1 }
            .map { File(file.parentFile, "$stem ($it)$ext") }
            .first { !it.exists() }
    }
}
