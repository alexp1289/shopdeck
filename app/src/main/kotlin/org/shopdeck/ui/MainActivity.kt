/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHost
import androidx.compose.ui.Alignment
import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import org.shopdeck.storage.TransferManager
import org.shopdeck.wifi.DropHost

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    private val mediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = model.refresh()
    }

    private val volumeCallback by lazy {
        @SuppressLint("NewApi") // only used from Android 11
        object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) = model.refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app alone keeps clear of the system bars and camera cutout. If Android also fits the
        // window, some phones get that space twice at the top.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            ShopDeckTheme(model.themeMode) {
                val background = MaterialTheme.colorScheme.surface
                LaunchedEffect(background, model.fullBleed) {
                    // The scanner colours the bars itself; this puts them back when it closes.
                    if (model.fullBleed) return@LaunchedEffect
                    window.statusBarColor = background.toArgb()
                    window.navigationBarColor = background.toArgb()
                    val light = background.luminance() > 0.5f
                    WindowCompat.getInsetsController(window, window.decorView).run {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
                val transfer by TransferManager.state.collectAsState()
                // Screen on only for the viewfinder and for file transfers between storage.
                val awake = model.scannerActive || transfer?.let { it.report == null } == true
                val sharing by DropHost.url.collectAsState()
                LaunchedEffect(awake) {
                    if (awake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                // Refresh listings once a transfer finishes.
                LaunchedEffect(transfer?.report) { if (transfer?.report != null) model.refresh() }

                // Optional: only affects whether the transfer notification is visible.
                val notifications = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) {}
                LaunchedEffect(transfer != null || sharing != null) {
                    if ((transfer != null || sharing != null) && Build.VERSION.SDK_INT >= 33) {
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                Surface(Modifier.fillMaxSize()) {
                    Box {
                        Column(if (model.fullBleed) Modifier else Modifier.safeDrawingPadding()) {
                            if (!model.hasAccess) {
                                PermissionScreen(model)
                            } else {
                                BackHandler(enabled = model.canGoBack) { model.back() }
                                when (val screen = model.screen) {
                                    Screen.Home -> HomeScreen(model)
                                    is Screen.Folder -> key(screen.dir) { FolderScreen(model, screen.dir) }
                                    Screen.Recent -> RecentScreen(model)
                                    Screen.Media -> MediaScreen(model)
                                    is Screen.MediaFolderFiles ->
                                        key(screen.dir) { MediaFolderScreen(model, screen.dir) }
                                    Screen.HiddenFolders -> HiddenFoldersScreen(model)
                                    is Screen.Viewer -> key(screen.file) { ViewerScreen(model, screen.file) }
                                    Screen.Vault -> VaultScreen(model)
                                    Screen.WifiDrop -> WifiDropScreen(model)
                                    Screen.Receive -> ReceiveScreen(model)
                                    Screen.Settings -> SettingsScreen(model)
                                    Screen.Nas -> NasScreen(model)
                                    is Screen.NasEdit -> key(screen.id) { NasEditScreen(model, screen.id) }
                                    is Screen.NasBrowse -> key(screen.id) { NasBrowseScreen(model, screen.id) }
                                }
                            }
                        }
                        // Kept clear of the home screen's bottom toolbar.
                    val lift = if (model.screen == Screen.Home) 80.dp else 0.dp
                    SnackbarHost(
                        model.snackbar,
                        Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = lift),
                    )
                    }
                }
                transfer?.let { TransferDialog(it) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        // Only the system sends these.
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(mediaReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(mediaReceiver, filter)
        // Reports every state change, including drives for which no broadcast arrives.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getSystemService(StorageManager::class.java).registerStorageVolumeCallback(mainExecutor, volumeCallback)
        }
    }

    /** Runs on launch and on every return, e.g. from Settings or after swapping a card. */
    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(mediaReceiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getSystemService(StorageManager::class.java).unregisterStorageVolumeCallback(volumeCallback)
        }
    }
}
