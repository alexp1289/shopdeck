/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.wifi.DropServer

class DropServerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun open(url: String) = URL(url).openConnection() as HttpURLConnection

    @Test fun servesOnlyListedFilesBehindToken() {
        val file = tmp.newFile("report 1.pdf").apply { writeText("pdf-bytes") }
        val server = DropServer(listOf(file))
        val base = server.start(InetAddress.getByName("127.0.0.1"))
        try {
            assertTrue(open(base).inputStream.bufferedReader().readText().contains("report 1.pdf"))
            assertEquals("pdf-bytes", open(base + "f/0").inputStream.bufferedReader().readText())
            assertEquals(404, open(base + "f/1").responseCode)
            assertEquals(404, open(base + "f/..%2F..").responseCode)
            assertEquals(404, open(base.replace(server.token, "wrong") + "f/0").responseCode)
        } finally {
            server.stop()
        }
    }

    @Test fun stopsWhenIdle() {
        val stopped = CountDownLatch(1)
        DropServer(emptyList(), idleTimeoutMillis = 100) { stopped.countDown() }
            .start(InetAddress.getByName("127.0.0.1"))
        assertTrue(stopped.await(3, TimeUnit.SECONDS))
    }
}
