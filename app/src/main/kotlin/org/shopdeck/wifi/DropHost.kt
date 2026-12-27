/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.wifi

import android.content.Context
import java.io.File
import java.net.InetAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-wide owner of the Wi-Fi Drop server, so it outlives screens and a screen timeout. */
object DropHost {
    private val chosen = MutableStateFlow<List<File>>(emptyList())
    private val address = MutableStateFlow<String?>(null)
    val files: StateFlow<List<File>> = chosen.asStateFlow()
    /** Non-null while sharing. */
    val url: StateFlow<String?> = address.asStateFlow()

    private var server: DropServer? = null
    private var hold: LanKeepAlive.Hold? = null

    @Synchronized
    fun choose(selection: List<File>) {
        stop()
        chosen.value = selection
    }

    /** @throws java.io.IOException if the server cannot listen on [bind]. */
    @Synchronized
    fun start(context: Context, bind: InetAddress) {
        stop()
        lateinit var created: DropServer
        created = DropServer(chosen.value, onStopped = { stopped(created) })
        address.value = created.start(bind)
        server = created
        hold = LanKeepAlive.acquire(context)
    }

    @Synchronized
    fun stop() {
        val running = server ?: return
        running.stop()
        // If the server was already stopping by itself, its callback may not have run yet.
        stopped(running)
    }

    /** Called for every way a server ends: Stop button, timeout, or all files sent. */
    @Synchronized
    private fun stopped(which: DropServer) {
        if (server !== which) return
        server = null
        address.value = null
        hold?.release()
        hold = null
    }
}
