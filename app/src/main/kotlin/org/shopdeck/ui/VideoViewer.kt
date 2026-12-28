/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.media.MediaPlayer
import android.net.Uri
import android.view.SurfaceHolder
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

private const val SKIP_MILLIS = 10_000
internal const val HIDE_CONTROLS_AFTER = 4_000L

private fun clock(millis: Int): String {
    val s = millis / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

/** Plays with the platform decoder, so formats depend on what the device supports. */
@Composable
fun VideoViewer(model: AppViewModel, file: File) {
    val activity = LocalContext.current as? ComponentActivity
    var view by remember { mutableStateOf<VideoView?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(file) { mutableStateOf(true) } // what the user wants
    var position by remember(file) { mutableStateOf(0) }
    var duration by remember(file) { mutableStateOf(0) }
    var scrub by remember(file) { mutableStateOf<Float?>(null) }
    var failed by remember(file) { mutableStateOf(false) }
    var controls by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var touches by remember { mutableStateOf(0) } // restarts the auto-hide countdown

    fun seek(to: Int) {
        position = to.coerceIn(0, duration)
        // Lands on the exact time; the default jumps back to a key frame, which can undo a skip.
        player?.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
        touches++
    }

    fun togglePlay() {
        playing = !playing
        view?.let {
            if (playing) {
                if (duration > 0 && position >= duration) seek(0)
                it.start()
            } else {
                it.pause()
            }
        }
        touches++
    }

    // Stop when the app is left; coming back shows the same moment, paused.
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                view?.let {
                    if (it.isPlaying) position = it.currentPosition
                    it.pause()
                }
                playing = false
                controls = true
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(view, playing) {
        view?.keepScreenOn = playing
        while (true) {
            // Zero while the surface is being recreated; keep the last position then.
            view?.takeIf { it.isPlaying }?.let { position = it.currentPosition }
            delay(250)
        }
    }
    LaunchedEffect(controls, playing, scrub != null, busy, failed, touches) {
        if (controls && playing && scrub == null && !busy && !failed) {
            delay(HIDE_CONTROLS_AFTER)
            controls = false
        }
    }

    val ready = duration > 0 && !failed
    MediaStage(
        model,
        file,
        file.name,
        // A failed video keeps its controls, so there is always a way out.
        controlsVisible = controls || failed,
        onBusy = { busy = it },
        bottomControls = {
            Slider(
                value = scrub ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = { scrub = it },
                onValueChangeFinished = {
                    scrub?.let { seek((it * duration).toInt()) }
                    scrub = null
                },
                modifier = Modifier.padding(horizontal = 16.dp),
                enabled = ready,
            )
            Text("${clock(scrub?.let { (it * duration).toInt() } ?: position)} / ${clock(duration)}")
            Row(
                Modifier.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SkipButton(Glyphs.Rewind, "Rewind 10 seconds", "−10s", ready) { seek(position - SKIP_MILLIS) }
                Button(
                    { togglePlay() },
                    Modifier.heightIn(min = 72.dp).widthIn(min = 96.dp),
                    enabled = !failed,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(
                        if (playing) Glyphs.Pause else Icons.Filled.PlayArrow,
                        if (playing) "Pause" else "Play",
                        Modifier.size(40.dp),
                    )
                }
                SkipButton(Glyphs.FastForward, "Fast forward 10 seconds", "+10s", ready) {
                    seek(position + SKIP_MILLIS)
                }
            }
        },
    ) {
        if (failed) {
            Text("This device cannot play this video. Try \"Open With…\".", Modifier.padding(24.dp))
        } else {
            AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        // Also runs again after returning from the background.
                        setOnPreparedListener {
                            player = it
                            duration = getDuration().coerceAtLeast(0)
                            it.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
                            if (playing) start()
                        }
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) = Unit
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) = Unit
                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                player = null // VideoView has just released it
                            }
                        })
                        setOnCompletionListener {
                            playing = false
                            position = duration
                            controls = true
                        }
                        setOnErrorListener { _, _, _ ->
                            player = null
                            failed = true
                            true
                        }
                        setVideoURI(Uri.fromFile(file))
                        view = this
                    }
                },
                onRelease = {
                    player = null
                    it.stopPlayback()
                    view = null
                },
            )
            // Over the video: a tap shows or hides the controls.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { controls = !controls } })
        }
    }
}

@Composable
private fun SkipButton(icon: ImageVector, description: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick,
        Modifier.heightIn(min = 72.dp).widthIn(min = 88.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
    ) {
        Icon(icon, description, Modifier.size(28.dp))
        Text(label, Modifier.padding(start = 4.dp))
    }
}
