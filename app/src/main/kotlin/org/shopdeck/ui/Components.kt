/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.shopdeck.storage.Decision
import org.shopdeck.storage.Resolution
import org.shopdeck.storage.TransferManager
import org.shopdeck.storage.TransferState

/** Glove-sized button: at least 64dp tall. */
@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    onClick: () -> Unit,
) {
    val sized = modifier.heightIn(min = 64.dp).widthIn(min = 72.dp)
    val shape = MaterialTheme.shapes.medium
    if (outlined) {
        OutlinedButton(onClick, sized, enabled, shape) { Text(text) }
    } else {
        Button(onClick, sized, enabled, shape) { Text(text) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonBar(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** Material 3 top bar with the persistent SD card shortcut. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(
    title: String,
    model: AppViewModel,
    onBack: () -> Unit = { model.back() },
    /** Extra buttons at the far right. */
    actions: @Composable () -> Unit = {},
) {
    TopAppBar(
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (model.canGoBack) {
                IconButton(onBack, Modifier.size(56.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
            }
        },
        actions = {
            SdCardChip(model)
            if (model.canGoBack) {
                IconButton({ model.home() }, Modifier.size(56.dp)) { Icon(Icons.Filled.Home, "Home") }
            }
            actions()
        },
    )
}

/** Disabled and labelled "No SD card" when none is mounted. */
@Composable
fun SdCardChip(model: AppViewModel) {
    val card = model.sdCard
    AssistChip(
        onClick = { model.openSdCard() },
        label = { Text(if (card != null) "SD Card" else "No SD Card") },
        enabled = card != null,
        modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp),
    )
}

@Composable
fun ToggleChip(label: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = selected,
        onClick = { onChange(!selected) },
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, null) }
        } else {
            null
        },
        modifier = Modifier.heightIn(min = 56.dp),
    )
}

@Composable
fun FolderGlyph(
    modifier: Modifier = Modifier.size(40.dp),
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Canvas(modifier) {
        val radius = CornerRadius(size.width * 0.08f)
        drawRoundRect(color, Offset(0f, size.height * 0.12f), Size(size.width * 0.45f, size.height * 0.3f), radius)
        drawRoundRect(color, Offset(0f, size.height * 0.24f), Size(size.width, size.height * 0.64f), radius)
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "${bytes shr 10} KB"
    else -> "$bytes B"
}

@Composable
fun TransferDialog(state: TransferState) {
    val conflict = state.conflict
    val report = state.report
    when {
        report != null -> AlertDialog(
            onDismissRequest = { TransferManager.dismiss() },
            title = { Text(if (report.cancelled) "Transfer cancelled" else "Transfer finished") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Done: ${report.done}   Skipped: ${report.skipped}   Failed: ${report.failures.size}")
                    report.failures.take(50).forEach { Text("\n${it.path}\n${it.reason}") }
                }
            },
            confirmButton = { BigButton("OK") { TransferManager.dismiss() } },
        )

        conflict != null -> {
            var applyToAll by remember(conflict) { mutableStateOf(false) }
            fun choose(r: Resolution) = TransferManager.resolve(Decision(r, applyToAll))
            AlertDialog(
                onDismissRequest = {},
                title = { Text("${conflict.target.name} already exists") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("In: ${conflict.target.parent}")
                        Text("Existing: ${formatSize(conflict.target.length())}")
                        Text("Incoming: ${formatSize(conflict.source.length())}")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(applyToAll, { applyToAll = it })
                            Text("Do this for all conflicts")
                        }
                        ButtonBar {
                            BigButton("Overwrite") { choose(Resolution.OVERWRITE) }
                            BigButton("Keep Both") { choose(Resolution.KEEP_BOTH) }
                            BigButton("Skip", outlined = true) { choose(Resolution.SKIP) }
                            BigButton("Cancel", outlined = true) { choose(Resolution.CANCEL) }
                        }
                    }
                },
                confirmButton = {},
            )
        }

        else -> AlertDialog(
            onDismissRequest = {},
            title = { Text(state.title) },
            text = {
                Column {
                    val progress = state.progress
                    if (progress == null || progress.bytesTotal <= 0) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(
                            progress = { (progress.bytesDone.toFloat() / progress.bytesTotal).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(progress.name, maxLines = 2)
                        Text("${formatSize(progress.bytesDone)} of ${formatSize(progress.bytesTotal)}")
                    }
                }
            },
            confirmButton = { BigButton("Cancel", outlined = true) { TransferManager.cancel() } },
        )
    }
}
