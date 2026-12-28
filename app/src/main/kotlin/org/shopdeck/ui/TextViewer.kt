/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.shopdeck.storage.TextPreview

/** Reads plain-text notes and logs in the app. */
@Composable
fun TextViewer(model: AppViewModel, file: File) {
    val loaded by produceState<Result<TextPreview>?>(null, file, model.refreshKey) {
        value = withContext(Dispatchers.IO) { runCatching { TextPreview.read(file) } }
    }
    ShopDeckScreenFrame(file.name, model) {
        ViewerActions(model, file)
        val state = loaded
        val preview = state?.getOrNull()
        when {
            state == null -> Text("Loading…", Modifier.padding(24.dp))
            preview == null -> Text("This file could not be opened.", Modifier.padding(24.dp))
            else -> LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(preview.lines) { Text(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
                if (preview.truncated) {
                    item {
                        Text(
                            "Only the start of this file is shown. Use \"Open With…\" to see all of it.",
                            Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}
