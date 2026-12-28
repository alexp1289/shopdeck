/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small ordered list persisted as one JSON file, replaced atomically on every change. */
class PinRepository(private val file: File) {
    private val state = MutableStateFlow(load())
    val pins: StateFlow<List<PinnedFolder>> = state.asStateFlow()

    private fun load(): List<PinnedFolder> {
        if (!file.exists()) return emptyList()
        return try {
            PinCodec.decode(file.readText())
        } catch (e: IllegalArgumentException) {
            // Keep the unreadable file for manual recovery instead of overwriting it.
            file.copyTo(File(file.path + ".corrupt"), overwrite = true)
            emptyList()
        }
    }

    @Synchronized
    private fun save(pins: List<PinnedFolder>) {
        val tmp = File(file.path + ".tmp")
        FileOutputStream(tmp).use {
            it.write(PinCodec.encode(pins).toByteArray())
            it.fd.sync()
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        state.value = pins
    }

    /** Returns false if the folder is already pinned. */
    @Synchronized
    fun add(pin: PinnedFolder): Boolean {
        if (state.value.any { it.sameTarget(pin) }) return false
        save(state.value + pin)
        return true
    }

    @Synchronized
    fun remove(id: String) = save(state.value.filterNot { it.id == id })

    @Synchronized
    fun rename(id: String, alias: String) = save(
        state.value.map { if (it.id == id) it.copy(alias = alias.trim().ifEmpty { null }) else it },
    )

    /** Moves a pin [delta] places; out-of-range moves are ignored. */
    @Synchronized
    fun move(id: String, delta: Int) {
        val list = state.value.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        save(list)
    }

    fun exportTo(target: File) {
        target.parentFile?.mkdirs()
        target.writeText(PinCodec.encode(state.value))
    }

    /** @return number of pins now present. */
    @Synchronized
    fun import(source: File, replace: Boolean): Int {
        require(source.length() < 1_000_000) { "File is too large to be a folder shortcut backup." }
        val incoming = PinCodec.decode(source.readText())
        val merged = if (replace) mutableListOf() else state.value.toMutableList()
        for (pin in incoming) {
            if (merged.none { it.sameTarget(pin) }) {
                val clash = merged.any { it.id == pin.id }
                merged.add(if (clash) pin.copy(id = UUID.randomUUID().toString()) else pin)
            }
        }
        save(merged)
        return merged.size
    }
}
