/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * The device's private IPv4 address on Wi-Fi or Ethernet, or its hotspot address.
 * Never a cellular or VPN address.
 */
fun localWifiAddress(context: Context): Inet4Address? {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    @Suppress("DEPRECATION")
    for (network in connectivity.allNetworks) {
        val caps = connectivity.getNetworkCapabilities(network) ?: continue
        val local = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        if (!local || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
        connectivity.getLinkProperties(network)?.linkAddresses
            ?.map { it.address }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { it.isSiteLocalAddress }
            ?.let { return it }
    }
    // Hotspot interfaces are not reported as networks.
    return NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty()
        .filter { it.isUp && (it.name.startsWith("wlan") || it.name.startsWith("ap")) }
        .flatMap { it.inetAddresses.asSequence() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
}
