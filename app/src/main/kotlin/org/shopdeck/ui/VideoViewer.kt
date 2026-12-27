/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.app.Activity
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

private fun clock(millis: Int): String {
    val s = millis / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

/** Plays with the platform decoder, so formats depend on what the device supports. */
@Composable
fun VideoViewer(model: AppViewModel, file: File) {
    val activity = LocalContext.current as? Activity
    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember(file) { mutableStateOf(true) } // what the user wants
    var position by remember(file) { mutableStateOf(0) }
    var duration by remember(file) { mutableStateOf(0) }
    var scrub by remember(file) { mutableStateOf<Float?>(null) }
    var failed by remember(file) { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }

    BackHandler(enabled = fullscreen) { fullscreen = false }
    DisposableEffect(fullscreen) {
        val window = activity?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (fullscreen) bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LaunchedEffect(view, playing) {
        view?.keepScreenOn = playing
        while (true) {
            // Zero while the surface is being recreated; keep the last position then.
            view?.takeIf { it.isPlaying }?.let { position = it.currentPosition }
            delay(250)
        }
    }

    val controls: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Slider(
                value = scrub ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = { scrub = it },
                onValueChangeFinished = {
                    scrub?.let {
                        position = (it * duration).toInt()
                        view?.seekTo(position)
                    }
                    scrub = null
                },
                enabled = duration > 0 && !failed,
            )
            Row(
                Modifier.padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BigButton(if (playing) "Pause" else "Play", enabled = !failed) {
                    playing = !playing
                    view?.let {
                        if (playing) {
                            if (duration > 0 && position >= duration) {
                                position = 0
                                it.seekTo(0)
                            }
                            it.start()
                        } else {
                            it.pause()
                        }
                    }
                }
                Text(
                    "${clock(scrub?.let { (it * duration).toInt() } ?: position)} / ${clock(duration)}",
                    Modifier.weight(1f),
                )
                BigButton(if (fullscreen) "Exit Full Screen" else "Full Screen", outlined = true) {
                    fullscreen = !fullscreen
                }
            }
        }
    }

    ShopDeckScreenFrame(file.name, model, showTopBar = !fullscreen, bottomBar = controls) {
        if (!fullscreen) ViewerActions(model, file)
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
            if (failed) {
                Text(
                    "This device cannot play this video. Try \"Open With…\".",
                    Modifier.padding(24.dp),
                    color = Color.White,
                )
            } else {
                AndroidView(
                    factory = { context ->
                        VideoView(context).apply {
                            // Also runs again after returning from the background.
                            setOnPreparedListener {
                                duration = getDuration().coerceAtLeast(0)
                                seekTo(position)
                                if (playing) start()
                            }
                            setOnCompletionListener {
                                playing = false
                                position = duration
                            }
                            setOnErrorListener { _, _, _ ->
                                failed = true
                                true
                            }
                            setVideoURI(Uri.fromFile(file))
                            view = this
                        }
                    },
                    onRelease = {
                        it.stopPlayback()
                        view = null
                    },
                )
            }
        }
    }
}
