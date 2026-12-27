/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.wifi

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal read-only HTTP server for a fixed list of files.
 *
 * Requests address files by index, never by path, so nothing outside [files] is reachable.
 * Every URL carries a random token. Traffic is plain HTTP: use it on trusted networks only.
 * Downloads can be resumed (byte ranges), and the page warns when it loses the connection.
 *
 * It stops after [idleTimeoutMillis] without progress, even if a stalled client is still attached,
 * or [completedGraceMillis] after every file has been sent once.
 */
class DropServer(
    private val files: List<File>,
    private val idleTimeoutMillis: Long = 10 * 60_000L,
    private val completedGraceMillis: Long = 2 * 60_000L,
    private val onStopped: () -> Unit = {},
) {
    /** Short enough to type by hand on the receiving device. */
    val token: String = ByteArray(4).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    private val stopped = AtomicBoolean(false)
    private val sending = AtomicInteger()
    private val completed = java.util.Collections.synchronizedSet(HashSet<Int>())
    @Volatile private var lastActivity = 0L
    private var server: ServerSocket? = null
    private val clients = java.util.Collections.synchronizedSet(HashSet<Socket>())
    private val pool = ThreadPoolExecutor(8, 8, 0, TimeUnit.SECONDS, ArrayBlockingQueue(16))

    /** @return the URL to open on the other device. */
    fun start(address: InetAddress): String {
        val socket = ServerSocket(0, 16, address)
        server = socket
        lastActivity = System.currentTimeMillis()
        daemon("drop-accept") {
            while (!stopped.get()) {
                val client = try { socket.accept() } catch (e: IOException) { break }
                try {
                    pool.execute { handle(client) }
                } catch (e: RejectedExecutionException) {
                    client.close()
                }
            }
        }
        daemon("drop-idle") {
            while (!stopped.get()) {
                Thread.sleep(minOf(1_000L, idleTimeoutMillis, completedGraceMillis))
                val done = files.isNotEmpty() && completed.size == files.size && sending.get() == 0
                val limit = if (done) minOf(completedGraceMillis, idleTimeoutMillis) else idleTimeoutMillis
                if (System.currentTimeMillis() - lastActivity >= limit) stop()
            }
        }
        return "http://${address.hostAddress}:${socket.localPort}/$token/"
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        server?.close()
        synchronized(clients) { clients.forEach { runCatching { it.close() } } }
        pool.shutdownNow()
        onStopped()
    }

    private fun daemon(name: String, block: () -> Unit) =
        Thread(block, name).apply { isDaemon = true }.start()

    private fun handle(client: Socket) {
        clients.add(client)
        try {
            client.use {
                it.soTimeout = 15_000
                val request = readHead(it.getInputStream()) ?: return
                respond(request, it.getOutputStream())
            }
        } catch (e: IOException) {
            // Client went away.
        } finally {
            clients.remove(client)
        }
    }

    /** Reads the request head (bounded). */
    private fun readHead(input: InputStream): String? {
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val c = input.read()
            if (c < 0 || head.length > 8192) return null
            head.append(c.toChar())
        }
        return head.toString()
    }

    private fun respond(head: String, out: OutputStream) {
        val lines = head.split("\r\n")
        val parts = lines.first().split(' ')
        if (parts.size != 3 || parts[0] !in setOf("GET", "HEAD")) {
            return send(out, "405 Method Not Allowed", "text/plain", "Read only".toByteArray(), true)
        }
        val body = parts[0] == "GET"
        val segments = parts[1].substringBefore('?').split('/').filter { it.isNotEmpty() }
        if (segments.firstOrNull() != token) return notFound(out, body)
        // The page's connection check must not keep an idle server (and the device) awake.
        if (segments.size == 2 && segments[1] == "ping") {
            return send(out, "200 OK", "text/plain", "ok".toByteArray(), body)
        }
        lastActivity = System.currentTimeMillis() // only token holders keep the server alive

        if (segments.size == 1) {
            return send(out, "200 OK", "text/html; charset=utf-8", index().toByteArray(), body)
        }
        val index = segments.getOrNull(2)?.toIntOrNull()?.takeIf { segments[1] == "f" }
        val file = index?.let { files.getOrNull(it) }?.takeIf { it.isFile } ?: return notFound(out, body)
        val headers = lines.drop(1).mapNotNull {
            val colon = it.indexOf(':')
            if (colon < 0) null else it.substring(0, colon).lowercase() to it.substring(colon + 1).trim()
        }.toMap()
        sendFile(out, file, index, body, headers["range"], headers["if-range"])
    }

    private fun sendFile(
        out: OutputStream,
        file: File,
        index: Int,
        body: Boolean,
        range: String?,
        ifRange: String?,
    ) {
        val name = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        val length = file.length()
        val tag = "\"$length-${file.lastModified()}\""
        // A range is honoured only if the file is still the one the client started on.
        val match = range?.takeIf { ifRange == null || ifRange == tag }
            ?.let { Regex("bytes=(\\d+)-(\\d*)").matchEntire(it) }
        val start = match?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val end = minOf(match?.groupValues?.get(2)?.toLongOrNull() ?: (length - 1), length - 1)
        if (match != null && (start >= length || end < start)) {
            header(out, "416 Range Not Satisfiable", "text/plain", 0, "Content-Range: bytes */$length")
            return out.flush()
        }
        val count = end - start + 1

        sending.incrementAndGet()
        try {
            file.inputStream().use { input ->
                header(
                    out,
                    if (match == null) "200 OK" else "206 Partial Content",
                    "application/octet-stream",
                    count,
                    "Content-Disposition: attachment; filename*=UTF-8''$name",
                    "Accept-Ranges: bytes",
                    "ETag: $tag",
                    if (match == null) "" else "Content-Range: bytes $start-$end/$length",
                )
                if (body) {
                    var skipped = 0L
                    while (skipped < start) {
                        val n = input.skip(start - skipped)
                        if (n <= 0) return
                        skipped += n
                    }
                    val buffer = ByteArray(64 * 1024)
                    var remaining = count
                    while (remaining > 0) {
                        val n = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        remaining -= n
                        lastActivity = System.currentTimeMillis()
                    }
                    if (remaining == 0L && end == length - 1) completed.add(index)
                }
                out.flush()
            }
        } finally {
            sending.decrementAndGet()
        }
    }

    private fun notFound(out: OutputStream, body: Boolean) =
        send(out, "404 Not Found", "text/plain", "Not found".toByteArray(), body)

    private fun header(out: OutputStream, status: String, type: String, length: Long, vararg extra: String) {
        val lines = listOf(
            "HTTP/1.1 $status",
            "Content-Type: $type",
            "Content-Length: $length",
            "Cache-Control: no-store",
            "X-Content-Type-Options: nosniff",
            "Connection: close",
            *extra,
        ).filter { it.isNotEmpty() }
        out.write((lines.joinToString("\r\n") + "\r\n\r\n").toByteArray())
    }

    private fun send(out: OutputStream, status: String, type: String, content: ByteArray, body: Boolean) {
        header(out, status, type, content.size.toLong())
        if (body) out.write(content)
        out.flush()
    }

    private fun index(): String {
        fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;")
        val rows = files.withIndex().joinToString("") { (i, f) ->
            "<li><a href=\"f/$i\">${escape(f.name)}</a> (${f.length() / 1024} KB)</li>"
        }
        return "<!doctype html><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width\">" +
            "<title>ShopDeck Wi-Fi Drop</title>" +
            "<style>body{font:18px sans-serif}li{margin:16px 0}</style>" +
            "<h1>ShopDeck Wi-Fi Drop</h1>" +
            "<p id=\"s\" role=\"status\"></p><ul>$rows</ul>" +
            "<script>$CONNECTION_SCRIPT</script>"
    }

    private companion object {
        /**
         * Checks the connection every few seconds and before following a link, so a dropped
         * connection shows a message here instead of the browser's error page.
         */
        const val CONNECTION_SCRIPT = """
var s=document.getElementById('s');
function show(ok){s.textContent=ok?'':'Connection lost. Keep both devices on the same Wi-Fi. This page reconnects by itself; if sharing has stopped, start it again in ShopDeck and scan the new code.';s.style.color='#b00020'}
function ping(){var c=new AbortController(),t=setTimeout(function(){c.abort()},4000);
return fetch('ping',{cache:'no-store',signal:c.signal}).then(function(r){clearTimeout(t);show(r.ok);return r.ok},function(){clearTimeout(t);show(false);return false})}
setInterval(ping,3000);
document.querySelectorAll('a').forEach(function(a){a.addEventListener('click',function(e){e.preventDefault();ping().then(function(ok){if(ok)location.href=a.href})})});
"""
    }
}
