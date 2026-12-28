/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import org.shopdeck.plural
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.URI
import org.shopdeck.wifi.DropHost

private fun qrCode(text: String, size: Int = 512): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) { if (matrix[it % size, it / size]) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

@Composable
fun WifiDropScreen(model: AppViewModel) {
    val files by DropHost.files.collectAsState()
    val url by DropHost.url.collectAsState()

    ShopDeckScreenFrame("Wi-Fi Drop", model) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ScreenPadding),
        ) {
            ShopDeckSectionCard {
                SharingPanel(model, files.size, url)
            }
            if (files.isNotEmpty()) {
                ShopDeckSectionCard {
                    SectionTitle("Files to Share")
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        files.forEach { Text(it.name, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharingPanel(model: AppViewModel, fileCount: Int, address: String?) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (fileCount == 0) {
            Text("Select files in a folder or in Recent Reports, then tap \"Wi-Fi Drop\".")
            if (Feature.RECEIVE in model.features) {
                BigButton("Scan to Receive", outlined = true) { model.open(Screen.Receive) }
            }
        } else if (address == null) {
            Text("Sharing Is Off", style = MaterialTheme.typography.titleLarge)
            BigButton("Start Sharing ${plural(fileCount, "File")}") { model.startDrop() }
        } else {
            val code = remember(address) { qrCode(address).asImageBitmap() }
            Image(code, "QR code for the download page", Modifier.size(280.dp))
            Text(address, style = MaterialTheme.typography.titleLarge)
            val parsed = remember(address) { URI(address) }
            Text("To type it in: IP ${parsed.host}   Port ${parsed.port}   Code ${parsed.path.trim('/')}")
            BigButton("Stop") { model.stopDrop() }
            Text(
                "Anyone on this network who has the link can download these files, unencrypted. " +
                    "Keeps sharing with the screen off. Stops after 10 idle minutes, 2 minutes after " +
                    "every file has been downloaded, or when you close the app.",
            )
        }
    }
}
