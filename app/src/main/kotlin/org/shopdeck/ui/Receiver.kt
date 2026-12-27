/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import org.shopdeck.asSentence
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.shopdeck.wifi.LanClient
import org.shopdeck.wifi.LanKeepAlive
import org.shopdeck.wifi.LanLink
import org.shopdeck.wifi.RemoteFile

/** State of the receive screen. Lives in the ViewModel so it survives the scanner and rotation. */
class Receiver(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onSaved: () -> Unit,
) {
    var ip by mutableStateOf("")
    var port by mutableStateOf("")
    var code by mutableStateOf("")

    var link by mutableStateOf<LanLink?>(null)
        private set
    var files by mutableStateOf<List<RemoteFile>>(emptyList())
        private set
    /** Non-null while connecting or downloading. */
    var busy by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun report(text: String, isError: Boolean = true) {
        message = text
        failed = isError
    }

    /** Handles the text of a scanned QR code. */
    fun scanned(text: String) = connect {
        try {
            LanLink.parse(text)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("That QR code is not a file transfer code.")
        }
    }

    /** Handles the typed fields. The first one also accepts a whole link. */
    fun connectTyped() = connect {
        if (ip.trim().startsWith("http", ignoreCase = true)) LanLink.parse(ip)
        else LanLink.fromParts(ip, port, code)
    }

    private fun connect(parse: () -> LanLink) {
        cancel()
        val target = try {
            parse()
        } catch (e: IllegalArgumentException) {
            return report(e.message ?: "Not a valid local transfer link.")
        }
        link = target
        busy = "Connecting…"
        job = scope.launch {
            try {
                files = withContext(Dispatchers.IO) { client().list(target) }
                report("Connected. Choose a file to save.", isError = false)
            } catch (e: IOException) {
                report("Could not get files from the other device. ${explain(e)}")
            } catch (e: SecurityException) {
                report("Android blocked the connection to the other device.")
            }
            busy = null
        }
    }

    fun save(file: RemoteFile, folder: File) {
        if (busy != null) return
        busy = "Downloading ${file.name}…"
        message = null
        // Keeps the CPU and Wi-Fi up if the screen goes off part-way.
        val hold = LanKeepAlive.acquire(context)
        job = scope.launch {
            try {
                var shown = 0L
                val saved = withContext(Dispatchers.IO) {
                    client().download(
                        file,
                        folder,
                        onProgress = { done, total ->
                            if (done - shown >= 256 * 1024) {
                                shown = done
                                val of = if (total > 0) " of ${formatSize(total)}" else ""
                                busy = "Downloading ${file.name}: ${formatSize(done)}$of"
                            }
                        },
                        isCancelled = { !isActive },
                        onRetry = { attempt, of ->
                            shown = 0
                            busy = "Connection lost. Reconnecting ($attempt of $of)…"
                        },
                    )
                }
                report("Saved ${saved.name} to ${folder.path}.", isError = false)
                onSaved()
            } catch (e: IOException) {
                report(
                    if (e.message == "Connection lost.") {
                        "Connection lost. Keep both devices on the same Wi-Fi with sharing on, then tap Save again."
                    } else {
                        "Download failed. ${explain(e)}"
                    },
                )
            } catch (e: SecurityException) {
                report("Download failed. Android denied access.")
            }
            busy = null
        }.also { it.invokeOnCompletion { hold.release() } } // also runs on cancel
    }

    fun cancel() {
        job?.cancel()
        job = null
        busy = null
        message = null
        link = null
        files = emptyList()
    }

    private fun explain(e: IOException) = when (e) {
        is java.net.SocketTimeoutException -> "No answer. Check that both devices are on the same Wi-Fi."
        is java.net.ConnectException -> "Nothing is listening there. Check that sharing is still on."
        else -> e.message?.asSentence() ?: "Network error."
    }

    /** Sends requests over Wi-Fi or Ethernet, even if mobile data is Android's default route. */
    private fun client(): LanClient {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val network = connectivity.allNetworks.firstOrNull {
            val caps = connectivity.getNetworkCapabilities(it)
            caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        }
        return LanClient { url: URL ->
            (network?.openConnection(url, Proxy.NO_PROXY) ?: url.openConnection(Proxy.NO_PROXY)) as HttpURLConnection
        }
    }
}
