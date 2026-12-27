/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.shopdeck.storage.StorageAccess
import org.shopdeck.system.openAppInfo
import org.shopdeck.system.toast

@Composable
fun PermissionScreen(model: AppViewModel) {
    val context = LocalContext.current
    val legacy = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { model.refresh() }
    val android11 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Storage access needed", style = MaterialTheme.typography.titleLarge)
        Text(
            "ShopDeck opens, copies and moves files on internal storage and SD cards. " +
                if (android11) "On the next screen, turn on \"Allow access to manage all files\", then press Back."
                else "Allow storage access when asked.",
        )
        BigButton(if (android11) "Open settings" else "Grant access") {
            if (android11) {
                if (!StorageAccess.openSettings(context)) {
                    context.toast("This device has no All files access screen")
                }
            } else {
                legacy.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ),
                )
            }
        }
        BigButton("App info", outlined = true) { context.openAppInfo() }
    }
}
