/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.shopdeck.scan.QrCameraView
import org.shopdeck.storage.Restricted
import org.shopdeck.system.openAppInfo

@Composable
fun ReceiveScreen(model: AppViewModel) {
    val context = LocalContext.current
    val receiver = model.receiver
    val pins by model.pins.pins.collectAsState()
    var chosenPin by rememberSaveable { mutableStateOf<String?>(null) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    // Re-read on refreshKey: the permission may have been granted in Settings.
    val granted = remember(model.refreshKey) {
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    var allowed by remember(granted) { mutableStateOf(granted) }
    var cameraFailed by remember { mutableStateOf(false) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
    }
    // Ask as soon as the screen is opened, since scanning is what it is for.
    LaunchedEffect(Unit) {
        if (hasCamera && !granted) permission.launch(Manifest.permission.CAMERA)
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
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The viewfinder is shown until a transfer code has been read.
            if (receiver.link == null) {
                when {
                    !hasCamera -> Text("This device has no camera. Use Advanced below.")
                    !allowed -> {
                        Text("ShopDeck needs the camera to scan the QR code.")
                        BigButton("Allow camera") { permission.launch(Manifest.permission.CAMERA) }
                        BigButton("App info", outlined = true) { context.openAppInfo() }
                    }
                    cameraFailed -> {
                        Text("The camera could not be opened. Close other camera apps and try again.")
                        BigButton("Try again") { cameraFailed = false }
                    }
                    else -> {
                        Text(
                            "Scan the QR code to transfer files",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        KeepScreenOnWhileResumed(model)
                        Viewfinder(
                            onText = {
                                receiver.scanned(it)
                                receiver.link != null // set only for a valid transfer link
                            },
                            onError = { cameraFailed = true },
                        )
                        Text("Blurry? Tap the picture to focus.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            receiver.message?.let {
                Text(
                    it,
                    color = if (receiver.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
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
                    Text("Pin a folder first: open it in Browse files and tap \"Pin This Folder\".")
                    BigButton("Browse files", outlined = true) { model.open(Screen.Storage) }
                } else {
                    ButtonBar {
                        folders.forEach { (pin, _) ->
                            ToggleChip(pin.displayName, pin.id == target?.first?.id) { chosenPin = pin.id }
                        }
                    }
                }
                receiver.files.forEach { file ->
                    BigButton(
                        "Save ${file.name}",
                        Modifier.fillMaxWidth(),
                        enabled = receiver.busy == null && target != null,
                    ) { target?.let { receiver.save(file, it.second) } }
                }
            }
            if (receiver.link != null && receiver.busy == null) {
                BigButton("Scan again", outlined = true) { receiver.cancel() }
            }

            TextButton({ advanced = !advanced }, Modifier.heightIn(min = 48.dp).padding(top = 12.dp)) {
                Text(if (advanced) "Advanced ▴" else "Advanced ▾")
            }
            if (advanced) {
                receiver.link?.let { Text("Other device: ${it.endpoint}") }
                Field("IP address (or whole link)", receiver.ip, KeyboardType.Uri) { receiver.ip = it }
                Field("Port", receiver.port, KeyboardType.Number) { receiver.port = it }
                Field("Code (shown by Wi-Fi Drop)", receiver.code, KeyboardType.Ascii) { receiver.code = it }
                BigButton("Connect", enabled = receiver.busy == null) { receiver.connectTyped() }
            }
        }
    }
}

/** Asks for the screen to stay on while this is shown and the app is in front. */
@Composable
private fun KeepScreenOnWhileResumed(model: AppViewModel) {
    val activity = LocalContext.current as? ComponentActivity ?: return
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) model.scannerActive = true
            if (event == Lifecycle.Event.ON_PAUSE) model.scannerActive = false
        }
        activity.lifecycle.addObserver(observer) // replays ON_RESUME if already resumed
        onDispose {
            activity.lifecycle.removeObserver(observer)
            model.scannerActive = false
        }
    }
}

/** Live camera picture, kept in its true proportions. */
@Composable
private fun Viewfinder(onText: (String) -> Boolean, onError: () -> Unit) {
    var ratio by remember { mutableStateOf(4f / 3f) }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = min(maxWidth, 420.dp * ratio)
        AndroidView(
            factory = { QrCameraView(it, onText, { r -> ratio = r }, onError) },
            modifier = Modifier.size(width, width / ratio),
        )
    }
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType, onChange: (String) -> Unit) {
    OutlinedTextField(
        value,
        onChange,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
    )
}
