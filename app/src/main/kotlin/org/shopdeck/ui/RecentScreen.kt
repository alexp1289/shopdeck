/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.shopdeck.storage.FileScanner

@Composable
fun RecentScreen(model: AppViewModel) {
    val pins by model.pins.pins.collectAsState()
    val files by produceState<List<File>?>(null, pins, model.refreshKey) {
        value = withContext(Dispatchers.IO) {
            FileScanner.find(pins.mapNotNull { it.resolve(model.volumeRoots) }, FileScanner.REPORT_EXTENSIONS)
        }
    }

    ShopDeckScreenFrame("Recent Reports", model) {
        val found = files
        if (!found.isNullOrEmpty() && Feature.WIFI_DROP in model.features) {
            ShopDeckSectionCard(Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = ScreenPadding)) {
                ButtonBar {
                    BigButton("Wi-Fi Drop Newest 20", outlined = true) { model.chooseShare(found.take(20)) }
                }
            }
        }
        ShopDeckSectionCard(Modifier.padding(ScreenPadding).weight(1f, fill = false)) {
            when {
                found == null -> Text("Scanning folder shortcuts…", Modifier.padding(24.dp))
                found.isEmpty() -> Text("No PDFs or images in your folder shortcuts.", Modifier.padding(24.dp))
                else -> LazyColumn {
                    items(found, key = { it.path }) { file ->
                        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(file.lastModified()))
                        FileRow(file.name, "$date  •  ${file.parent}", isFolder = false) {
                            model.open(Screen.Viewer(file))
                        }
                    }
                }
            }
        }
    }
}
