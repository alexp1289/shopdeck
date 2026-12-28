/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import java.io.File

/** The start of a text file, in pieces short enough to lay out one at a time. */
data class TextPreview(val lines: List<String>, val truncated: Boolean) {
    companion object {
        const val MAX_BYTES = 512 * 1024
        private const val MAX_LINE = 2000

        /** Reads at most [maxBytes], as UTF-8. Blocking; throws if the file cannot be read. */
        fun read(file: File, maxBytes: Int = MAX_BYTES): TextPreview {
            val buffer = ByteArray(maxBytes + 1)
            var length = 0
            file.inputStream().use { input ->
                while (length < buffer.size) {
                    val n = input.read(buffer, length, buffer.size - length)
                    if (n < 0) break
                    length += n
                }
            }
            val text = String(buffer, 0, minOf(length, maxBytes), Charsets.UTF_8).removePrefix("\uFEFF")
            val lines = text.lines().flatMap { if (it.isEmpty()) listOf(it) else it.chunked(MAX_LINE) }
            return TextPreview(lines, truncated = length > maxBytes)
        }
    }
}
