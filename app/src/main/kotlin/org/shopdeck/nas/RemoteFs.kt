/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.nas

import java.io.InputStream
import java.io.OutputStream

data class RemoteStat(val size: Long, val isDirectory: Boolean)
data class RemoteEntry(val name: String, val isDirectory: Boolean, val size: Long)

/**
 * The few operations a backup needs from a server, so another protocol can be added beside SMB.
 * Paths are relative to the share or root, with '/' separators. Calls block.
 */
interface RemoteFs : AutoCloseable {
    /** Null if nothing is there. */
    fun stat(path: String): RemoteStat?
    fun list(path: String): List<RemoteEntry>
    fun mkdir(path: String)

    /** Creates a new file; fails if one exists. */
    fun create(path: String): OutputStream
    fun open(path: String): InputStream
    fun rename(from: String, to: String, replace: Boolean)
    fun delete(path: String)

    /** Best effort. */
    fun setModified(path: String, millis: Long) {}
}

fun joinPath(vararg parts: String): String = parts.filter { it.isNotEmpty() }.joinToString("/")
