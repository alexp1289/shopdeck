/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(model: AppViewModel) {
    Column {
        TopBar("Settings", model)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Features", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Feature.entries.forEach { feature ->
                Toggle(feature.label, feature in model.features) { model.setFeature(feature, it) }
            }
            Text("Appearance", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            ButtonBar {
                ThemeMode.entries.forEach { mode ->
                    ToggleChip(mode.label, model.themeMode == mode) { model.updateThemeMode(mode) }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Toggle("Use wallpaper colors (lower contrast)", model.dynamicColor) {
                    model.updateDynamicColor(it)
                }
            }
            Text("Transfers", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Toggle("Verify with SHA-256 checksum (size is always checked)", model.verifyChecksum) {
                model.updateVerifyChecksum(it)
            }
            Text("Pinned Folder Backup", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text("Backups are saved in ${model.backupDir.path}. Tap a backup file in File Browser to restore it.")
            ButtonBar {
                BigButton("Back Up Pins") { model.backupPins() }
                BigButton("Restore…", outlined = true) {
                    model.backupDir.mkdirs()
                    model.open(Screen.Folder(model.backupDir))
                }
            }
            Text(
                "ShopDeck is an independent, open-source utility (Apache-2.0) and is not affiliated with " +
                    "any company, corporation, or manufacturer. Verify your backups before deleting originals.",
                Modifier.padding(top = 24.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).toggleable(checked, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}
