/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import org.shopdeck.storage.Restricted
import org.shopdeck.storage.TransferMode
import org.shopdeck.system.Printing
import org.shopdeck.system.openPrintSettings
import org.shopdeck.system.openWithOtherApp
import org.shopdeck.system.shareFile

private val ControlScrim = Color.Black.copy(alpha = 0.65f)

/**
 * The full-screen surface behind photos and videos. The picture runs edge to edge under floating
 * controls; hiding the controls also hides the system bars, which a swipe or a tap brings back.
 * Always dark teal, whatever the app theme, so the controls read over any picture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaStage(
    model: AppViewModel,
    file: File,
    title: String,
    controlsVisible: Boolean,
    /** True while a menu or dialog is open, so that the controls should stay put. */
    onBusy: (Boolean) -> Unit = {},
    canPrint: Boolean = false,
    bottomControls: @Composable ColumnScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    ImmersiveWindow(model, controlsVisible)
    ShopDeckTheme(ThemeMode.DARK, dynamicColor = false) {
        val context = LocalContext.current
        var menuOpen by remember { mutableStateOf(false) }
        var confirmingDelete by remember { mutableStateOf<File?>(null) }
        var deleted by remember { mutableStateOf<File?>(null) }
        var pickingSd by remember { mutableStateOf<File?>(null) }
        val busy = menuOpen || confirmingDelete != null || pickingSd != null
        LaunchedEffect(busy) { onBusy(busy) }
        // Leave once the file is really gone; if deleting failed, stay (a message says why).
        LaunchedEffect(deleted, model.deleting) {
            val target = deleted ?: return@LaunchedEffect
            if (model.deleting) return@LaunchedEffect
            deleted = null
            if (!target.exists()) model.back()
        }

        // Unaffected by the bars being hidden, so the controls do not jump while fading out.
        val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Box(contentAlignment = Alignment.Center) {
                content()
                AnimatedVisibility(
                    controlsVisible,
                    Modifier.align(Alignment.TopCenter),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().background(ControlScrim)
                            .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StageButton(Icons.AutoMirrored.Filled.ArrowBack, "Back") { model.back() }
                        Text(
                            title,
                            Modifier.weight(1f).padding(horizontal = 4.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        StageButton(Icons.Filled.Share, "Share") { context.shareFile(file) }
                        if (model.volumeOf(file)?.writable == true && !Restricted.isRestricted(file)) {
                            StageButton(Icons.Filled.Delete, "Delete") { confirmingDelete = file }
                        }
                        Box {
                            StageButton(Icons.Filled.MoreVert, "More actions") { menuOpen = true }
                            DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                                @Composable
                                fun item(label: String, enabled: Boolean = true, onClick: () -> Unit) {
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        enabled = enabled,
                                        onClick = {
                                            menuOpen = false
                                            onClick()
                                        },
                                        modifier = Modifier.heightIn(min = 56.dp),
                                    )
                                }
                                val card = model.sdCard
                                item(if (card == null) "No SD Card" else "Copy to SD Card", card?.writable == true) {
                                    pickingSd = file
                                }
                                if (Feature.WIFI_DROP in model.features) {
                                    item("Wi-Fi Drop") { model.chooseShare(listOf(file)) }
                                }
                                if (canPrint) {
                                    item("Print") { (context as? Activity)?.let { Printing.print(it, file) } }
                                    item("Printer Setup") { context.openPrintSettings() }
                                }
                                item("Open With…") { context.openWithOtherApp(file) }
                                item("Home") { model.home() }
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    controlsVisible,
                    Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Column(
                        Modifier.fillMaxWidth().background(ControlScrim)
                            .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        content = bottomControls,
                    )
                }
            }
        }

        confirmingDelete?.let { target ->
            DeleteDialog(listOf(target), onDismiss = { confirmingDelete = null }) {
                confirmingDelete = null
                model.delete(listOf(target))
                deleted = target
            }
        }
        pickingSd?.let { source ->
            SdPickerSheet(model, 1, onDismiss = { pickingSd = null }) { destination ->
                if (model.startTransfer(listOf(source), destination, TransferMode.COPY)) pickingSd = null
            }
        }
    }
}

@Composable
private fun StageButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(64.dp)) { Icon(icon, description, Modifier.size(28.dp)) }
}

/** Draws under the system bars while on screen, and puts the window back on leaving. */
@Composable
private fun ImmersiveWindow(model: AppViewModel, barsVisible: Boolean) {
    val window = (LocalContext.current as? Activity)?.window ?: return
    val bars = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    DisposableEffect(window) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        model.fullBleed = true
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            WindowCompat.setDecorFitsSystemWindows(window, true)
            // MainActivity restores the bar colours when this clears.
            model.fullBleed = false
        }
    }
    LaunchedEffect(barsVisible) {
        if (barsVisible) bars.show(WindowInsetsCompat.Type.systemBars())
        else bars.hide(WindowInsetsCompat.Type.systemBars())
    }
}
