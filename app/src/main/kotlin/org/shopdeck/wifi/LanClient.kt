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
 *
 * [open] lets the app route the request over Wi-Fi.
 */
class LanClient(
    private val open: (URL) -> HttpURLConnection = { it.openConnection(Proxy.NO_PROXY) as HttpURLConnection },
) {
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
            links(link, page).ifEmpty { throw IOException("No PDF files are offered at this address") }
        } else {
            val name = headerName(connection) ?: decode(link.path.substringAfterLast('/'))
            val isPdf = connection.contentType.orEmpty().startsWith("application/pdf", ignoreCase = true) ||
                name.endsWith(".pdf", ignoreCase = true)
            if (!isPdf) throw IOException("This link is not a PDF")
            listOf(RemoteFile(safeName(name), link.url))
        }
    }

    /** Saves [file] into [folder] without overwriting anything. Blocking. */
    fun download(
        file: RemoteFile,
        folder: File,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): File = request(file.url) { connection ->
        val total = connection.contentLengthLong
        if (total > MAX_FILE) throw IOException("The file is too large")
        if (total > folder.usableSpace) throw IOException("Not enough free space")
        val temp = File(folder, ".shopdeck-${UUID.randomUUID()}.part")
        try {
            var done = 0L
            var head = ByteArray(0)
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) throw IOException("Download cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (head.size < 1024) head += buffer.copyOf(minOf(n, 1024 - head.size))
                        output.write(buffer, 0, n)
                        done += n
                        if (done > MAX_FILE) throw IOException("The file is too large")
                        onProgress(done, total)
                    }
                    output.fd.sync()
                }
            }
            if (total >= 0 && done != total) throw IOException("Download was cut off")
            if (!String(head, Charsets.ISO_8859_1).contains("%PDF-")) throw IOException("The file is not a PDF")
            moveToFreeName(temp, File(folder, safeName(file.name)))
        } finally {
            temp.delete()
        }
    }

    private fun <T> request(url: String, block: (HttpURLConnection) -> T): T {
        val connection = open(URL(url))
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept-Encoding", "identity") // keep Content-Length honest
            when (val status = connection.responseCode) {
                200 -> return block(connection)
                404 -> throw IOException("Not found. Check the code, and that sharing is still on")
                in 300..399 -> throw IOException("The link redirects elsewhere, which is not allowed")
                else -> throw IOException("The other device answered with error $status")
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
