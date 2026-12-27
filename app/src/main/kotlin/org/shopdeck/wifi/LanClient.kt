/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.wifi

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.UUID

/** A PDF offered by the other device. */
data class RemoteFile(val name: String, val url: String)

/**
 * Fetches PDFs from a [LanLink]. Redirects are refused so a link cannot lead off the local network,
 * and a download only takes its final name after it is complete and looks like a PDF.
 * A download that loses the connection is retried, resuming where the server allows it.
 *
 * [open] lets the app route the request over Wi-Fi.
 */
class LanClient(
    private val retryDelayMillis: Long = 2_000,
    private val open: (URL) -> HttpURLConnection = { it.openConnection(Proxy.NO_PROXY) as HttpURLConnection },
) {
    /** A failure that trying again cannot fix. */
    private class Refused(message: String) : IOException(message)

    /** Connects and lists what can be saved: the link itself, or the PDFs on the page it shows. */
    fun list(link: LanLink): List<RemoteFile> = request(link.url) { connection ->
        if (connection.contentType.orEmpty().startsWith("text/html", ignoreCase = true)) {
            val page = connection.inputStream.use { input ->
                val bytes = ByteArray(MAX_PAGE)
                var n = 0
                while (n < bytes.size) {
                    val read = input.read(bytes, n, bytes.size - n)
                    if (read < 0) break
                    n += read
                }
                String(bytes, 0, n, Charsets.UTF_8)
            }
            links(link, page).ifEmpty { throw IOException("No PDF files are offered at this address.") }
        } else {
            val name = headerName(connection) ?: decode(link.path.substringAfterLast('/'))
            val isPdf = connection.contentType.orEmpty().startsWith("application/pdf", ignoreCase = true) ||
                name.endsWith(".pdf", ignoreCase = true)
            if (!isPdf) throw IOException("This link is not a PDF.")
            listOf(RemoteFile(safeName(name), link.url))
        }
    }

    /**
     * Saves [file] into [folder] without overwriting anything. Blocking. [onRetry] is told before
     * each new attempt after the connection was lost.
     */
    fun download(
        file: RemoteFile,
        folder: File,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        onRetry: (attempt: Int, of: Int) -> Unit = { _, _ -> },
    ): File {
        val temp = File(folder, ".shopdeck-${UUID.randomUUID()}.part")
        var tag: String? = null // identifies the server's copy, so resuming cannot mix two files
        var attempt = 0
        try {
            while (true) {
                val had = temp.length()
                try {
                    val resume = tag?.takeIf { had > 0 }
                    request(file.url, resume?.let { mapOf("Range" to "bytes=$had-", "If-Range" to it) }) {
                        val appending = it.responseCode == 206
                        if (appending && it.getHeaderField("Content-Range")?.startsWith("bytes $had-") != true) {
                            throw Refused("The other device sent the wrong part of the file.")
                        }
                        tag = it.getHeaderField("ETag")
                        receive(it, temp, if (appending) had else 0, onProgress, isCancelled)
                    }
                    break
                } catch (e: Refused) {
                    throw e
                } catch (e: IOException) {
                    // Progress since the last attempt earns a fresh set of retries.
                    if (temp.length() > had) attempt = 0
                    if (++attempt > RETRIES) throw IOException("Connection lost.", e)
                    onRetry(attempt, RETRIES)
                    pause(retryDelayMillis * attempt, isCancelled)
                }
            }
            val head = ByteArray(1024)
            val n = temp.inputStream().use { it.read(head) }
            if (!String(head, 0, maxOf(n, 0), Charsets.ISO_8859_1).contains("%PDF-")) {
                throw Refused("The file is not a PDF.")
            }
            return moveToFreeName(temp, File(folder, safeName(file.name)))
        } finally {
            temp.delete()
        }
    }

    private fun receive(
        connection: HttpURLConnection,
        temp: File,
        offset: Long,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean,
    ) {
        val length = connection.contentLengthLong
        val total = if (length < 0) -1 else offset + length
        if (total > MAX_FILE) throw Refused("The file is too large.")
        if (length > temp.parentFile!!.usableSpace) throw Refused("Not enough free space.")
        var done = offset
        connection.inputStream.use { input ->
            FileOutputStream(temp, offset > 0).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (isCancelled()) throw Refused("Download cancelled.")
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    done += n
                    if (done > MAX_FILE) throw Refused("The file is too large.")
                    onProgress(done, total)
                }
                output.fd.sync()
            }
        }
        if (total >= 0 && done != total) throw IOException("Download was cut off.")
    }

    private fun pause(millis: Long, isCancelled: () -> Boolean) {
        val until = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < until) {
            if (isCancelled()) throw Refused("Download cancelled.")
            Thread.sleep(minOf(200L, maxOf(1L, until - System.currentTimeMillis())))
        }
    }

    private fun <T> request(
        url: String,
        headers: Map<String, String>? = null,
        block: (HttpURLConnection) -> T,
    ): T {
        val connection = open(URL(url))
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept-Encoding", "identity") // keep Content-Length honest
            headers?.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            when (val status = connection.responseCode) {
                200, 206 -> return block(connection)
                404 -> throw Refused("Not found. Check the code, and that sharing is still on.")
                in 300..399 -> throw Refused("The link redirects elsewhere, which is not allowed.")
                else -> throw Refused("The other device answered with error $status.")
            }
        } finally {
            connection.disconnect()
        }
    }

    /** PDF links on the same host and port as [page]. */
    private fun links(page: LanLink, html: String): List<RemoteFile> {
        val base = URI(page.url)
        return ANCHOR.findAll(html).mapNotNull { match ->
            val target = runCatching { base.resolve(unescape(match.groupValues[1])) }.getOrNull()
                ?: return@mapNotNull null
            val port = if (target.port == -1) 80 else target.port
            if (target.scheme != "http" || target.host != page.host || port != page.port) return@mapNotNull null
            val text = unescape(match.groupValues[2]).trim()
            val fromPath = decode(target.rawPath.substringAfterLast('/'))
            val name = listOf(text, fromPath).firstOrNull { it.endsWith(".pdf", ignoreCase = true) }
                ?: return@mapNotNull null
            RemoteFile(safeName(name), target.toString())
        }.distinctBy { it.url }.take(200).toList()
    }

    private fun headerName(connection: HttpURLConnection): String? {
        val header = connection.getHeaderField("Content-Disposition") ?: return null
        Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(header)
            ?.let { return decode(it.groupValues[1].trim()) }
        return Regex("filename=\"?([^\";]+)", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)
    }

    private fun decode(text: String): String =
        runCatching { URLDecoder.decode(text.replace("+", "%2B"), "UTF-8") }.getOrDefault(text)

    private fun unescape(text: String) = text.replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&amp;", "&")

    private fun moveToFreeName(source: File, wanted: File): File {
        val stem = wanted.name.dropLast(4)
        var target = wanted
        var n = 1
        while (true) {
            try {
                Files.move(source.toPath(), target.toPath()) // fails rather than overwrite
                return target
            } catch (e: FileAlreadyExistsException) {
                target = File(wanted.parentFile, "$stem (${n++}).pdf")
            }
        }
    }

    companion object {
        private const val MAX_PAGE = 512 * 1024
        private const val RETRIES = 5
        private const val MAX_FILE = 2L shl 30
        private val ANCHOR = Regex("<a\\s[^>]*href=\"([^\"]*)\"[^>]*>([^<]*)</a>", RegexOption.IGNORE_CASE)

        /** A plain file name ending in .pdf, valid on internal storage and FAT/exFAT cards. */
        fun safeName(raw: String): String {
            val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
                .map { if (it.isISOControl() || it in ":*?\"<>|") '_' else it }
                .joinToString("")
                .trim().trimStart('.')
            val stem = if (cleaned.endsWith(".pdf", ignoreCase = true)) cleaned.dropLast(4) else cleaned
            return stem.take(60).ifBlank { "download" } + ".pdf"
        }
    }
}
