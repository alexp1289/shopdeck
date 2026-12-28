/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import org.shopdeck.plural
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.shopdeck.apk.ApkFile
import org.shopdeck.apk.ApkRepository
import org.shopdeck.apk.InstalledApp
import org.shopdeck.storage.FileScanner
import org.shopdeck.system.installApk
import org.shopdeck.system.openAppInfo
import org.shopdeck.system.toast

@Composable
fun VaultScreen(model: AppViewModel) {
    val context = LocalContext.current
    val repository = remember { ApkRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val pins by model.pins.pins.collectAsState()
    var showInstalled by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }

    val files by produceState<List<ApkFile>?>(null, pins, model.refreshKey) {
        value = withContext(Dispatchers.IO) {
            val roots = vaultRoots(model.volumes, pins.mapNotNull { it.resolve(model.volumeRoots) })
            FileScanner.find(roots, setOf("apk")).mapNotNull { repository.inspect(it) }
        }
    }
    val apps by produceState<List<InstalledApp>?>(null, showInstalled) {
        if (showInstalled) value = withContext(Dispatchers.IO) { repository.userApps() }
    }

    // Backups go to the first writable SD card, otherwise internal storage.
    val target = model.volumes.firstOrNull { it.removable && it.writable }
        ?: model.volumes.firstOrNull { !it.removable }

    fun backup(list: List<InstalledApp>) {
        val volume = target ?: return context.toast("No writable storage is available.")
        val folder = File(volume.root, "ShopDeck/APK Backups")
        scope.launch {
            var failed = 0
            list.forEachIndexed { i, app ->
                busy = "Backing up ${i + 1} of ${list.size}: ${app.label}"
                val result = withContext(Dispatchers.IO) { runCatching { repository.backup(app, folder) } }
                if (result.isFailure) failed++
            }
            busy = null
            context.toast("Saved ${plural(list.size - failed, "app")} to ${volume.label}. Failed: $failed.")
            model.refresh()
        }
    }

    ShopDeckScreenFrame("APK Vault", model) {
        ShopDeckSectionCard(Modifier.padding(ScreenPadding)) {
            ButtonBar {
                BigButton("APK Files", outlined = showInstalled) { showInstalled = false }
                BigButton("Installed Apps", outlined = !showInstalled) { showInstalled = true }
                if (showInstalled) {
                    BigButton("Back Up All", enabled = busy == null && !apps.isNullOrEmpty()) { backup(apps.orEmpty()) }
                }
            }
            busy?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.primary) }
        }
        ShopDeckSectionCard(
            Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding)
                .weight(1f, fill = false),
        ) {
            if (showInstalled) {
                val list = apps
                if (list == null) Text("Loading…", Modifier.padding(24.dp))
                else LazyColumn {
                    items(list, key = { it.packageName }) { app ->
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(app.label)
                            val split = if (app.apks.size > 1) "  •  split APK" else ""
                            Text("${app.packageName}  •  code ${app.versionCode}$split", style = MaterialTheme.typography.bodyMedium)
                            ButtonBar {
                                BigButton("Back Up", enabled = busy == null) { backup(listOf(app)) }
                                BigButton("App Info", outlined = true) { context.openAppInfo(app.packageName) }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            } else {
                val list = files
                when {
                    list == null -> Text("Scanning…", Modifier.padding(24.dp))
                    list.isEmpty() -> Text("No APK files found in your folder shortcuts, Download, or ShopDeck.", Modifier.padding(24.dp))
                    else -> LazyColumn {
                        items(list, key = { it.file.path }) { apk ->
                            Row(
                                Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val icon = remember(apk.file) { apk.icon?.toBitmap(96, 96)?.asImageBitmap() }
                                if (icon != null) Image(icon, null, Modifier.size(56.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(apk.label)
                                    Text(
                                        "${apk.packageName}\nVersion ${apk.versionName} (${apk.versionCode})  •  ${formatSize(apk.file.length())}",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                BigButton("Install") { context.installApk(apk.file) }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
