/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.nas

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withTimeoutOrNull

data class FoundNas(val name: String, val host: String, val port: Int)

/**
 * Finds SMB servers that announce themselves over mDNS, using Android's own service discovery.
 * Many NAS boxes do; a Windows PC usually does not, so typing the address is always offered.
 */
object NasDiscovery {
    private const val TYPE = "_smb._tcp."
    private const val SEARCH_MILLIS = 8_000L
    private const val RESOLVE_MILLIS = 3_000L

    /** Emits each server as it is found, then completes. */
    fun search(context: Context): Flow<FoundNas> = channelFlow {
        val manager = context.getSystemService(NsdManager::class.java)
        val seen = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                seen.close()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                seen.trySend(info)
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
        }
        manager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        val worker = launch {
            // Android resolves only one service at a time.
            for (info in seen) resolve(manager, info)?.let { send(it) }
        }
        launch {
            delay(SEARCH_MILLIS)
            seen.close()
            worker.join()
            channel.close()
        }
        awaitClose { runCatching { manager.stopServiceDiscovery(listener) } }
    }

    @Suppress("DEPRECATION") // resolveService and host are what Android 11 has
    private suspend fun resolve(manager: NsdManager, info: NsdServiceInfo): FoundNas? {
        val result = Channel<FoundNas?>(1)
        runCatching {
            manager.resolveService(
                info,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) {
                        result.trySend(null)
                    }
                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        val address = resolved.host?.hostAddress
                        result.trySend(address?.let { FoundNas(resolved.serviceName, it, resolved.port) })
                    }
                },
            )
        }.onFailure { return null }
        return withTimeoutOrNull(RESOLVE_MILLIS) { result.receive() }
    }
}
