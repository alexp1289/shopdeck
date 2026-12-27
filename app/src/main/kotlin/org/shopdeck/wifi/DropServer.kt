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
 */
class DropServer(
    private val files: List<File>,
    private val idleTimeoutMillis: Long = 10 * 60_000L,
    private val onStopped: () -> Unit = {},
) {
    /** Short enough to type by hand on the receiving device. */
    val token: String = ByteArray(4).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    private val stopped = AtomicBoolean(false)
    private val active = AtomicInteger()
    @Volatile private var lastActivity = 0L
    private var server: ServerSocket? = null
    private val clients = java.util.Collections.synchronizedSet(HashSet<Socket>())
    private val pool = ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS, ArrayBlockingQueue(16))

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
                Thread.sleep(minOf(1_000L, idleTimeoutMillis))
                val idle = System.currentTimeMillis() - lastActivity
                if (active.get() == 0 && idle >= idleTimeoutMillis) stop()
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
        active.incrementAndGet()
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
            active.decrementAndGet()
        }
    }

    /** Reads the request head (bounded) and returns the request line. */
    private fun readHead(input: InputStream): String? {
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val c = input.read()
            if (c < 0 || head.length > 8192) return null
            head.append(c.toChar())
        }
        return head.substring(0, head.indexOf("\r\n"))
    }

    private fun respond(requestLine: String, out: OutputStream) {
        val parts = requestLine.split(' ')
        if (parts.size != 3 || parts[0] !in setOf("GET", "HEAD")) {
            return send(out, "405 Method Not Allowed", "text/plain", "Read only".toByteArray(), true)
        }
        val body = parts[0] == "GET"
        val segments = parts[1].substringBefore('?').split('/').filter { it.isNotEmpty() }
        if (segments.firstOrNull() != token) return notFound(out, body)
        lastActivity = System.currentTimeMillis() // only token holders keep the server alive

        if (segments.size == 1) {
            return send(out, "200 OK", "text/html; charset=utf-8", index().toByteArray(), body)
        }
        val file = segments.getOrNull(2)?.toIntOrNull()
            ?.takeIf { segments[1] == "f" }
            ?.let { files.getOrNull(it) }
            ?.takeIf { it.isFile }
            ?: return notFound(out, body)

        val name = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        val length = file.length()
        file.inputStream().use { input ->
            header(out, "200 OK", "application/octet-stream", length, "Content-Disposition: attachment; filename*=UTF-8''$name")
            if (body) {
                val buffer = ByteArray(64 * 1024)
                var remaining = length
                while (remaining > 0) {
                    val n = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    remaining -= n
                    lastActivity = System.currentTimeMillis()
                }
            }
            out.flush()
        }
    }

    private fun notFound(out: OutputStream, body: Boolean) =
        send(out, "404 Not Found", "text/plain", "Not found".toByteArray(), body)

    private fun header(out: OutputStream, status: String, type: String, length: Long, extra: String = "") {
        val lines = listOf(
            "HTTP/1.1 $status",
            "Content-Type: $type",
            "Content-Length: $length",
            "Cache-Control: no-store",
            "X-Content-Type-Options: nosniff",
            "Connection: close",
            extra,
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
            "<h1>ShopDeck Wi-Fi Drop</h1><ul>$rows</ul>"
    }
}
