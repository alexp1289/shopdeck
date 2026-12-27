/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.shopdeck.wifi.DropServer
import org.shopdeck.wifi.LanClient
import org.shopdeck.wifi.LanLink

class LanTransferTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun acceptsOnlyLocalHttpLinks() {
        val link = LanLink.parse(" http://192.168.1.20:43210/0a1b2c3d/ ")
        assertEquals("192.168.1.20:43210", link.endpoint)
        assertEquals(80, LanLink.parse("http://10.0.0.5/a.pdf").port)
        for (bad in listOf(
            "", "hello", "WIFI:S:shop;;", "https://192.168.1.2/", "ftp://192.168.1.2/",
            "http://example.com/a.pdf", "http://8.8.8.8/", "http://172.32.0.1/", "http://127.0.0.1/",
            "http://192.168.1.2:70000/", "http://user@192.168.1.2/", "http://192.168.001.2/",
        )) {
            assertThrows(bad, IllegalArgumentException::class.java) { LanLink.parse(bad) }
        }
    }

    @Test fun buildsLinksFromTypedFields() {
        assertEquals("http://192.168.1.20:5000/abc/", LanLink.fromParts("192.168.1.20", "5000", "abc").url)
        assertEquals("http://192.168.1.20:5000/", LanLink.fromParts("192.168.1.20", "5000", "").url)
        assertThrows(IllegalArgumentException::class.java) { LanLink.fromParts("192.168.1.20", "x", "") }
        assertThrows(IllegalArgumentException::class.java) { LanLink.fromParts("1.2.3.4", "80", "") }
    }

    /** The server listens on loopback here, which LanLink.parse rejects, so build the link directly. */
    private fun linkTo(url: String) = URI(url).let { LanLink(it.host, it.port, it.rawPath) }

    @Test fun downloadsFromWifiDropWithoutOverwriting() {
        val report = tmp.newFile("Job #4 & co.pdf").apply { writeText("%PDF-1.7 report") }
        val photo = tmp.newFile("photo.jpg").apply { writeText("jpg") }
        val server = DropServer(listOf(photo, report))
        val url = server.start(InetAddress.getByName("127.0.0.1"))
        try {
            val client = LanClient()
            val offered = client.list(linkTo(url))
            assertEquals(listOf("Job #4 & co.pdf"), offered.map { it.name })
            val folder = tmp.newFolder("pinned")
            File(folder, "Job #4 & co.pdf").writeText("already here")
            val saved = client.download(offered[0], folder)
            assertEquals("Job #4 & co (1).pdf", saved.name)
            assertEquals("%PDF-1.7 report", saved.readText())
            assertEquals("already here", File(folder, "Job #4 & co.pdf").readText())
            assertEquals(2, folder.list()!!.size)
        } finally {
            server.stop()
        }
    }

    @Test fun rejectsFakePdfAndWrongCode() {
        val fake = tmp.newFile("fake.pdf").apply { writeText("<html>") }
        val server = DropServer(listOf(fake))
        val url = server.start(InetAddress.getByName("127.0.0.1"))
        try {
            val client = LanClient()
            val folder = tmp.newFolder("pinned")
            val offered = client.list(linkTo(url))
            assertThrows(IOException::class.java) { client.download(offered[0], folder) }
            assertTrue(folder.list()!!.isEmpty())
            assertThrows(IOException::class.java) { client.list(linkTo(url.replace(server.token, "bad"))) }
        } finally {
            server.stop()
        }
    }

    @Test fun sanitisesNames() {
        assertEquals("passwd.pdf", LanClient.safeName("../../etc/passwd"))
        assertEquals("a_b_.pdf", LanClient.safeName(".a:b?.PDF"))
        assertEquals("download.pdf", LanClient.safeName(".."))
    }
}
