/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.nas

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** A saved network share. The password is kept apart, encrypted. */
data class NasProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val host: String,
    val port: Int = DEFAULT_PORT,
    val share: String,
    /** Where browsing starts, relative to the share, with '/' separators. */
    val folder: String = "",
    val domain: String = "",
    /** Empty for guest access. */
    val user: String = "",
) {
    val displayName: String get() = name.ifBlank { "$share on $host" }

    /** For messages, e.g. //nas.local/backups/Shop. */
    fun location(path: String): String = "//$host/$share" + if (path.isEmpty()) "" else "/$path"

    companion object {
        const val DEFAULT_PORT = 445

        /** Builds a profile from what was typed, or says what is wrong with it. */
        fun parse(
            id: String?,
            name: String,
            host: String,
            port: String,
            share: String,
            folder: String,
            domain: String,
            user: String,
        ): Result<NasProfile> = runCatching {
            val address = host.trim().removePrefix("smb://").replace('\\', '/').trim('/')
            require(address.isNotEmpty()) { "Enter the NAS IP address or hostname." }
            require('/' !in address && ' ' !in address) { "The address is only the IP or hostname, such as 192.168.1.20." }
            val number = if (port.isBlank()) DEFAULT_PORT else port.trim().toIntOrNull()
            require(number != null && number in 1..65535) { "The port is a number from 1 to 65535." }
            val shareName = share.trim().trim('/', '\\')
            require(shareName.isNotEmpty()) { "Enter the share name." }
            require('/' !in shareName && '\\' !in shareName) { "Put subfolders in the Folder box, not the share name." }
            val parts = folder.trim().replace('\\', '/').split('/').filter { it.isNotEmpty() }
            require(parts.none { it == "." || it == ".." }) { "The folder cannot contain \".\" or \"..\"." }
            NasProfile(
                id = id ?: UUID.randomUUID().toString(),
                name = name.trim(),
                host = address,
                port = number,
                share = shareName,
                folder = parts.joinToString("/"),
                domain = domain.trim(),
                user = user.trim(),
            )
        }
    }
}

/** A profile as stored: [secret] is the encrypted password, or empty. */
data class StoredNas(val profile: NasProfile, val secret: String)

object NasCodec {
    fun encode(entries: List<StoredNas>): String = JSONArray(
        entries.map { (p, secret) ->
            JSONObject()
                .put("id", p.id).put("name", p.name).put("host", p.host).put("port", p.port)
                .put("share", p.share).put("folder", p.folder).put("domain", p.domain).put("user", p.user)
                .put("secret", secret)
        },
    ).toString()

    /** Damaged entries are dropped. */
    fun decode(text: String): List<StoredNas> {
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                StoredNas(
                    NasProfile(
                        o.getString("id"), o.getString("name"), o.getString("host"), o.getInt("port"),
                        o.getString("share"), o.getString("folder"), o.getString("domain"), o.getString("user"),
                    ),
                    o.getString("secret"),
                )
            }.getOrNull()
        }
    }
}
