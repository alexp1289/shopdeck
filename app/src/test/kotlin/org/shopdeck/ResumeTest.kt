/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.wifi.DropServer
import org.shopdeck.wifi.LanClient
import org.shopdeck.wifi.RemoteFile

class ResumeTest {
    @get:Rule val tmp = TemporaryFolder()

    private val loopback = InetAddress.getByName("127.0.0.1")

    private fun open(url: String, vararg headers: Pair<String, String>) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            headers.forEach { setRequestProperty(it.first, it.second) }
        }

    private fun HttpURLConnection.text() = inputStream.bufferedReader().readText()

    @Test fun servesRangesOnlyForTheSameFile() {
        val server = DropServer(listOf(tmp.newFile("a.pdf").apply { writeText("0123456789") }))
        val url = server.start(loopback) + "f/0"
        try {
            val tag = open(url).getHeaderField("ETag")
            val rest = open(url, "Range" to "bytes=4-", "If-Range" to tag)
            assertEquals(206, rest.responseCode)
            assertEquals("bytes 4-9/10", rest.getHeaderField("Content-Range"))
            assertEquals("456789", rest.text())
            val changed = open(url, "Range" to "bytes=4-", "If-Range" to "\"other\"")
            assertEquals(200, changed.responseCode)
            assertEquals("0123456789", changed.text())
            assertEquals(416, open(url, "Range" to "bytes=99-").responseCode)
        } finally {
            server.stop()
        }
    }

    @Test fun stopsSoonAfterEverythingIsSentButPingsDoNotKeepItAlive() {
        val stopped = CountDownLatch(1)
        val server = DropServer(
            listOf(tmp.newFile("a.pdf").apply { writeText("x") }),
            idleTimeoutMillis = 60_000,
            completedGraceMillis = 300,
        ) { stopped.countDown() }
        val url = server.start(loopback)
        assertEquals("x", open(url + "f/0").text())
        repeat(3) { runCatching { open(url + "ping").text() } }
        assertTrue(stopped.await(3, TimeUnit.SECONDS))
    }

    @Test fun resumesAfterTheConnectionDrops() {
        val content = "%PDF-" + "z".repeat(5000)
        val socket = ServerSocket(0, 4, loopback)
        val requests = mutableListOf<String>()
        // First answer is cut off half-way; the second must ask for the rest.
        thread {
            repeat(2) { attempt ->
                socket.accept().use { client ->
                    val input = client.getInputStream().bufferedReader()
                    val head = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }.toList()
                    requests += head.joinToString("\n")
                    val range = head.firstOrNull { it.startsWith("Range:") }
                    val from = range?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
                    val status = if (range == null) "200 OK" else "206 Partial Content"
                    val extra = if (range == null) "" else "Content-Range: bytes $from-${content.length - 1}/${content.length}\r\n"
                    client.getOutputStream().apply {
                        write("HTTP/1.1 $status\r\nETag: \"v1\"\r\nContent-Length: ${content.length - from}\r\n${extra}Connection: close\r\n\r\n".toByteArray())
                        write(content.substring(from, if (attempt == 0) 2000 else content.length).toByteArray())
                        flush()
                    }
                }
            }
        }
        val folder = tmp.newFolder("pinned")
        var retries = 0
        val saved: File = LanClient(retryDelayMillis = 10).download(
            RemoteFile("r.pdf", "http://127.0.0.1:${socket.localPort}/r.pdf"),
            folder,
            onRetry = { _, _ -> retries++ },
        )
        socket.close()
        assertEquals(content, saved.readText())
        assertEquals(1, retries)
        assertTrue(requests[1].contains("Range: bytes=2000-"))
        assertEquals(1, folder.list()!!.size)
    }
}
