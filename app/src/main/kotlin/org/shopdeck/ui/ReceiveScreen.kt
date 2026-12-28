/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.shopdeck.scan.QrCameraView
import org.shopdeck.storage.Restricted
import org.shopdeck.system.openAppInfo

/** Shade behind controls and system bars laid over the camera picture. */
private val Scrim = Color.Black.copy(alpha = 0.45f)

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

    // Leaving the scanner drops any stale error; a finished scan and its files are kept.
    DisposableEffect(Unit) {
        onDispose { if (receiver.link == null && receiver.busy == null) receiver.cancel() }
    }

    val scanning = receiver.link == null
    if (scanning && hasCamera && allowed && !cameraFailed) {
        FullScreenScanner(
            model,
            onAdvanced = { advanced = true },
            onCameraError = { cameraFailed = true },
        )
    } else if (scanning) {
        // No camera picture to show: say why, and keep manual entry within reach.
        CenteredPage {
            when {
                !hasCamera -> Text("This device has no camera.")
                !allowed -> {
                    Text("ShopDeck needs the camera to scan the QR code.")
                    BigButton("Allow Camera") { permission.launch(Manifest.permission.CAMERA) }
                    BigButton("App Info", outlined = true) { context.openAppInfo() }
                }
                else -> {
                    Text("The camera could not be opened. Close other camera apps and try again.")
                    BigButton("Try Again") { cameraFailed = false }
                }
            }
            BigButton("Back", outlined = true) { model.back() }
            BigButton("Advanced ▾", outlined = true) { advanced = true }
        }
    } else {
        ShopDeckScreenFrame("Scan to Receive", model) {
            CenteredPage {
                StatusMessage(receiver)
                receiver.busy?.let {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(it)
                    BigButton("Cancel", outlined = true) { receiver.cancel() }
                }

                if (receiver.files.isNotEmpty()) {
                    Text("Save Into", style = MaterialTheme.typography.titleLarge)
                    if (folders.isEmpty()) {
                        Text("Add a folder shortcut first: open a folder from the home screen and tap \"Add Shortcut\".")
                        BigButton("Go to Home Screen", outlined = true) { model.home() }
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
                if (receiver.busy == null) {
                    BigButton("Scan Again", outlined = true) { receiver.cancel() }
                }
            }
        }
    }

    if (advanced && scanning) {
        ManualEntrySheet(receiver) { advanced = false }
    }
}

/** The camera picture edge to edge behind the system bars, with two small corner controls. */
@Composable
private fun FullScreenScanner(
    model: AppViewModel,
    onAdvanced: () -> Unit,
    onCameraError: () -> Unit,
) {
    val receiver = model.receiver
    DrawBehindSystemBars(model)
    KeepScreenOnWhileResumed(model)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Viewfinder(
            onText = {
                receiver.scanned(it)
                receiver.link != null // set only for a valid transfer link
            },
            onError = onCameraError,
        )
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            FilledIconButton(
                onClick = { model.back() },
                modifier = Modifier.align(Alignment.TopStart).size(56.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Scrim,
                    contentColor = Color.White,
                ),
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }

            // Only appears when something went wrong, such as an unrelated QR code.
            receiver.message?.let {
                Text(
                    it,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp)
                        .background(Scrim, MaterialTheme.shapes.medium).padding(12.dp),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            }

            AssistChip(
                onClick = onAdvanced,
                label = { Text("Advanced ▾") },
                modifier = Modifier.align(Alignment.BottomEnd).heightIn(min = 48.dp),
                colors = AssistChipDefaults.assistChipColors(containerColor = Scrim, labelColor = Color.White),
            )
        }
    }
}

/** Lets the content run under translucent system bars while shown. MainActivity restores them. */
@Composable
private fun DrawBehindSystemBars(model: AppViewModel) {
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // A faint shade and white icons keep the clock and Back button readable over any picture.
        window.statusBarColor = Scrim.toArgb()
        window.navigationBarColor = Scrim.toArgb()
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        model.fullBleed = true

        onDispose {
            model.fullBleed = false
            WindowCompat.setDecorFitsSystemWindows(window, true)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualEntrySheet(receiver: Receiver, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Type the Address", style = MaterialTheme.typography.titleLarge)
            StatusMessage(receiver)
            Field("IP address (or whole link)", receiver.ip, KeyboardType.Uri) { receiver.ip = it }
            Field("Port", receiver.port, KeyboardType.Number) { receiver.port = it }
            Field("Code (shown by Wi-Fi Drop)", receiver.code, KeyboardType.Ascii) { receiver.code = it }
            BigButton("Connect", Modifier.fillMaxWidth()) { receiver.connectTyped() }
        }
    }
}

@Composable
private fun StatusMessage(receiver: Receiver) {
    receiver.message?.let {
        Text(
            it,
            color = if (receiver.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CenteredPage(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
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

/**
 * Live camera picture that covers the whole area in its true proportions, cropping whatever does
 * not fit. Taps still map to the right spot because the view itself is the whole picture.
 */
@Composable
private fun Viewfinder(onText: (String) -> Boolean, onError: () -> Unit) {
    var ratio by remember { mutableStateOf(4f / 3f) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val width = max(maxWidth, maxHeight * ratio)
        AndroidView(
            factory = { QrCameraView(it, onText, { r -> ratio = r }, onError) },
            modifier = Modifier.requiredSize(width, width / ratio),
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
