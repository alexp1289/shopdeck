/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.wifi

import java.net.URI
import java.net.URISyntaxException

/**
 * A validated plain-HTTP link to a device on the local network. Only literal private or link-local
 * IPv4 addresses are accepted: no host names (they could resolve anywhere) and no public addresses.
 */
data class LanLink(val host: String, val port: Int, val path: String, val query: String? = null) {
    val url: String get() = "http://$host:$port$path" + (query?.let { "?$it" } ?: "")
    val endpoint: String get() = "$host:$port"

    companion object {
        private const val EXAMPLE = "Links look like this: http://192.168.1.20:8080/"

        /** @throws IllegalArgumentException with a message meant for the user. */
        fun parse(text: String): LanLink {
            val trimmed = text.trim()
            require(trimmed.isNotEmpty()) { "The code is empty." }
            require(trimmed.length <= 2048) { "The link is too long." }
            val uri = try {
                URI(trimmed)
            } catch (e: URISyntaxException) {
                throw IllegalArgumentException("Not a transfer link. $EXAMPLE")
            }
            require(uri.scheme.equals("http", ignoreCase = true)) {
                "Not a local transfer link. It must start with http://. $EXAMPLE"
            }
            val host = uri.host
            require(host != null && uri.userInfo == null) { "Not a transfer link. $EXAMPLE" }
            require(isLocalIPv4(host)) { "$host is not a local network IP address." }
            val port = if (uri.port == -1) 80 else uri.port
            require(port in 1..65535) { "Port must be between 1 and 65535." }
            return LanLink(host, port, uri.rawPath.ifEmpty { "/" }, uri.rawQuery)
        }

        /** Builds a link from hand-typed fields. [code] is the part after the port, if any. */
        fun fromParts(ip: String, port: String, code: String): LanLink {
            val number = port.trim().toIntOrNull()
            require(number != null && number in 1..65535) { "Port must be a number from 1 to 65535." }
            val host = ip.trim()
            require(isLocalIPv4(host)) { "Enter a local IP address, such as 192.168.1.20." }
            val path = code.trim().trim('/')
            require(path.all { it.isLetterOrDigit() || it in "-_./" }) { "The code has unexpected characters." }
            return parse("http://$host:$number/" + if (path.isEmpty()) "" else "$path/")
        }

        fun isLocalIPv4(host: String): Boolean {
            val parts = host.split('.')
            if (parts.size != 4) return false
            val o = parts.map { p ->
                // Leading zeros are ambiguous (some resolvers read them as octal).
                if (p.length !in 1..3 || !p.all { it in '0'..'9' } || (p.length > 1 && p[0] == '0')) return false
                p.toInt().takeIf { it <= 255 } ?: return false
            }
            return o[0] == 10 ||
                (o[0] == 172 && o[1] in 16..31) ||
                (o[0] == 192 && o[1] == 168) ||
                (o[0] == 169 && o[1] == 254)
        }
    }
}
