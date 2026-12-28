/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.shopdeck.storage.StorageAccess
import org.shopdeck.system.toast

/**
 * First-run onboarding, shown until storage access is granted: a welcome, then the request.
 * Once access exists the app opens on the home screen and this is never shown.
 */
@Composable
fun PermissionScreen(model: AppViewModel) {
    var welcomed by rememberSaveable { mutableStateOf(false) }
    if (!welcomed) {
        WelcomeStep { welcomed = true }
    } else {
        BackHandler { welcomed = false }
        AccessStep(model)
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    OnboardingPage {
        Heading("Welcome to ShopDeck")
        Text("Your diagnostic files, one tap away.", textAlign = TextAlign.Center)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("•  Jump straight to your diagnostic favorite folders.")
            Text("•  Browse screenshots, videos and PDF reports.")
            Text("•  View them right here in the app.")
            Text("•  Move files to an SD card or USB drive, or send them to a phone over Wi-Fi with a QR code.")
        }
        BigButton("Next", Modifier.fillMaxWidth(), onClick = onNext)
    }
}

@Composable
private fun AccessStep(model: AppViewModel) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val legacy = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        model.refresh()
        refused = !model.hasAccess
    }
    val android11 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    OnboardingPage {
        Heading(if (android11) "Allow All Files Access" else "Allow Storage Access")
        Text(
            "Android needs your permission so ShopDeck can open and copy your diagnostic reports, " +
                "screenshots and videos across your folders and SD card.",
            textAlign = TextAlign.Center,
        )
        Text(
            if (android11) "On the next screen, turn on \"Allow access to manage all files\", then press Back."
            else "Tap the button, then choose Allow.",
            textAlign = TextAlign.Center,
        )
        BigButton(if (android11) "Open Settings" else "Allow Access", Modifier.fillMaxWidth()) {
            if (android11) {
                if (!StorageAccess.openSettings(context)) {
                    context.toast("This device has no All files access screen.")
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
        // Android 10 stops asking after "Don't ask again", so say where to turn it on.
        if (refused) {
            Text(
                "Access is still off. In Android Settings, open Apps, ShopDeck, Permissions and allow Storage.",
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Centred, scrollable column that stays a comfortable width on tablets. */
@Composable
private fun OnboardingPage(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FolderGlyph(Modifier.size(96.dp))
            content()
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
