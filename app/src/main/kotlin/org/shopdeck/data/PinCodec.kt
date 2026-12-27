/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** JSON format used both for on-device persistence and for user backups. */
object PinCodec {
    private const val VERSION = 1
    private const val APP = "ShopDeck"

    fun encode(pins: List<PinnedFolder>): String {
        val array = JSONArray()
        for (pin in pins) {
            array.put(
                JSONObject()
                    .put("id", pin.id)
                    .put("volumeId", pin.volumeId)
                    .put("relativePath", pin.relativePath)
                    .putOpt("alias", pin.alias),
            )
        }
        return JSONObject().put("app", APP).put("version", VERSION).put("pins", array).toString(2)
    }

    /** @throws IllegalArgumentException if the text is not a usable ShopDeck backup. */
    fun decode(text: String): List<PinnedFolder> {
        try {
            val root = JSONObject(text)
            require(root.optString("app") == APP) { "Not a ShopDeck backup." }
            require(root.getInt("version") == VERSION) { "Unsupported backup version." }
            val array = root.getJSONArray("pins")
            return (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val path = o.getString("relativePath").trim('/')
                require(path.split('/').none { it == ".." || it == "." }) { "Unsafe path in backup." }
                PinnedFolder(
                    id = o.getString("id"),
                    volumeId = o.getString("volumeId"),
                    relativePath = path,
                    alias = if (o.has("alias")) o.getString("alias") else null,
                )
            }.distinctBy { it.id }
        } catch (e: JSONException) {
            throw IllegalArgumentException("Backup file is damaged: ${e.message}", e)
        }
    }
}
