/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** A flat, square button, tall enough for gloves. [outlined] marks a secondary action (tinted fill). */
@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    onClick: () -> Unit,
) {
    val sized = modifier.heightIn(min = 56.dp).widthIn(min = 72.dp)
    val colors = if (outlined) {
        ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.primary,
        )
    } else {
        ButtonDefaults.buttonColors()
    }
    Button(onClick, sized, enabled, RectangleShape, colors) { Text(text) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonBar(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** A slim bar: Back, the title and a small Home icon. */
@Composable
fun TopBar(
    title: String,
    model: AppViewModel,
    onBack: () -> Unit = { model.back() },
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (model.canGoBack) FlatIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
        Text(
            title,
            Modifier.weight(1f).padding(start = if (model.canGoBack) 4.dp else 16.dp, end = 8.dp),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (model.canGoBack) FlatIconButton(Icons.Filled.Home, "Home", iconSize = 20.dp) { model.home() }
    }
}

/** A square on/off button: filled and ticked when on. */
@Composable
fun ToggleChip(label: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onPrimary else colors.onSurface
    Row(
        Modifier.background(if (selected) colors.primary else colors.surfaceContainerHighest)
            .toggleable(selected, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (selected) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = content)
        Text(label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

@Composable
fun FolderGlyph(
    modifier: Modifier = Modifier.size(40.dp),
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Canvas(modifier) {
        drawRect(color, Offset(0f, size.height * 0.12f), Size(size.width * 0.45f, size.height * 0.3f))
        drawRect(color, Offset(0f, size.height * 0.24f), Size(size.width, size.height * 0.64f))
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
                            SquareCheckbox(applyToAll, { applyToAll = it })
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
                        FlatProgress()
                    } else {
                        FlatProgress((progress.bytesDone.toFloat() / progress.bytesTotal).coerceIn(0f, 1f))
                        Text(progress.name, maxLines = 2)
                        Text("${formatSize(progress.bytesDone)} of ${formatSize(progress.bytesTotal)}")
                    }
                }
            },
            confirmButton = { BigButton("Cancel", outlined = true) { TransferManager.cancel() } },
        )
    }
}

/** A square-ended progress bar; null [fraction] means the amount is not known. */
@Composable
fun FlatProgress(fraction: Float? = null) {
    if (fraction == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), strokeCap = StrokeCap.Butt, gapSize = 0.dp)
    } else {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
            strokeCap = StrokeCap.Butt,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}
