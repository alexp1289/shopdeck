/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import org.shopdeck.storage.TransferManager

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ShopDeckTheme {
                val transfer by TransferManager.state.collectAsState()
                val awake = model.keepAwake || transfer?.let { it.report == null } == true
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
                LaunchedEffect(model.pending != null) {
                    if (model.pending != null && Build.VERSION.SDK_INT >= 33) {
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding()) {
                        if (!model.hasAccess) {
                            PermissionScreen(model)
                        } else {
                            BackHandler(enabled = model.canGoBack) { model.back() }
                            when (val screen = model.screen) {
                                Screen.Home -> HomeScreen(model)
                                Screen.Storage -> StorageScreen(model)
                                is Screen.Folder -> FolderScreen(model, screen.dir)
                                Screen.Recent -> RecentScreen(model)
                                is Screen.Viewer -> ViewerScreen(model, screen.file)
                                Screen.Vault -> VaultScreen(model)
                                Screen.WifiDrop -> WifiDropScreen(model)
                                Screen.Settings -> SettingsScreen(model)
                            }
                        }
                    }
                }
                transfer?.let { TransferDialog(it) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.refresh()
    }

    override fun onStop() {
        super.onStop()
        // "Auto-stop on exit": nothing is served once the app leaves the screen.
        if (!isChangingConfigurations) model.stopDrop()
    }
}
