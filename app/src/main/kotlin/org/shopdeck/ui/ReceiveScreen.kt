/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.shopdeck.storage.Restricted
import org.shopdeck.system.openAppInfo

@Composable
fun ReceiveScreen(model: AppViewModel) {
    val context = LocalContext.current
    val receiver = model.receiver
    val pins by model.pins.pins.collectAsState()
    var chosenPin by rememberSaveable { mutableStateOf<String?>(null) }
    var denied by rememberSaveable { mutableStateOf(false) }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents
        if (text != null) {
            receiver.scanned(text)
        } else if (result.originalIntent?.hasExtra("MISSING_CAMERA_PERMISSION") == true) {
            receiver.report("Camera permission is missing. Type the address below instead.")
        }
    }
    fun launchScanner() {
        runCatching {
            scanner.launch(
                ScanOptions()
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("Point at the Wi-Fi Drop QR code")
                    .setBeepEnabled(false)
                    .setOrientationLocked(false),
            )
        }.onFailure { receiver.report("The camera could not be opened. Type the address below instead.") }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) launchScanner()
        else receiver.report("Camera permission was not granted. Type the address below instead.")
    }

    // Pinned folders that can be written to right now.
    val folders = pins.mapNotNull { pin ->
        val dir = pin.resolve(model.volumeRoots)?.takeIf {
            it.isDirectory && !Restricted.isRestricted(it) && model.volumeOf(it)?.writable == true
        }
        dir?.let { pin to it }
    }
    val target = folders.firstOrNull { it.first.id == chosenPin } ?: folders.firstOrNull()

    Column {
        TopBar("Scan to Receive", model)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BigButton("Scan QR code", enabled = receiver.busy == null) {
                when {
                    !context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ->
                        receiver.report("This device has no camera. Type the address below instead.")
                    context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED ->
                        launchScanner()
                    else -> permission.launch(Manifest.permission.CAMERA)
                }
            }
            if (denied) {
                BigButton("App info (to allow the camera)", outlined = true) { context.openAppInfo() }
            }

            receiver.message?.let {
                Text(
                    it,
                    color = if (receiver.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            receiver.busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it)
                BigButton("Cancel", outlined = true) { receiver.cancel() }
            }

            if (receiver.files.isNotEmpty()) {
                Text("Save into", style = MaterialTheme.typography.titleLarge)
                if (folders.isEmpty()) {
                    Text("Pin a writable folder first: open it in Browse files and tap \"Pin This Folder\".")
                    BigButton("Browse files", outlined = true) { model.open(Screen.Storage) }
                } else {
                    ButtonBar {
                        folders.forEach { (pin, _) ->
                            ToggleChip(pin.displayName, pin.id == target?.first?.id) { chosenPin = pin.id }
                        }
                    }
                }
                Text("Files at ${receiver.link?.endpoint}", style = MaterialTheme.typography.titleLarge)
                receiver.files.forEach { file ->
                    BigButton(
                        "Save ${file.name}",
                        Modifier.fillMaxWidth(),
                        enabled = receiver.busy == null && target != null,
                    ) { target?.let { receiver.save(file, it.second) } }
                }
            }

            Text("Or type the address", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                receiver.ip,
                { receiver.ip = it },
                Modifier.fillMaxWidth(),
                label = { Text("IP address (or whole link)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            OutlinedTextField(
                receiver.port,
                { receiver.port = it },
                Modifier.fillMaxWidth(),
                label = { Text("Port") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                receiver.code,
                { receiver.code = it },
                Modifier.fillMaxWidth(),
                label = { Text("Code (shown by Wi-Fi Drop)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            )
            BigButton("Connect", enabled = receiver.busy == null) { receiver.connectTyped() }
        }
    }
}
