/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:Suppress("DEPRECATION") // android.hardware.Camera: the dependable choice on old tablet hardware

package org.shopdeck.scan

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.hardware.Camera
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Time between sweeps on cameras without continuous focus: long enough to settle and decode. */
private const val FALLBACK_INTERVAL_MILLIS = 2750L
/** How long the spot the user tapped stays locked. */
private const val TAP_HOLD_MILLIS = 3000L

/** One thread for every camera call, so a closing view always releases before the next one opens. */
private val cameraHandler: Handler by lazy {
    Handler(HandlerThread("qr-camera").apply { start() }.looper)
}

/**
 * Camera preview that decodes QR codes. Uses the camera's continuous focus so a lock is not
 * interrupted; only cameras without it are refocused periodically. A tap focuses on that spot.
 * All callbacks arrive on the main thread.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class QrCameraView(
    context: Context,
    /** Returns true if the code was the one wanted, which ends focusing and decoding. */
    private val onText: (String) -> Boolean,
    /** Width divided by height of the upright preview. */
    private val onAspectRatio: (Float) -> Unit,
    private val onError: () -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {

    // Everything below is touched only on cameraHandler.
    private var camera: Camera? = null
    private val info = Camera.CameraInfo()
    private var rotation = 0
    private var size: Camera.Size? = null
    private val reader = QRCodeReader()
    private var lastText: String? = null
    private var lastTextAt = 0L
    private var finished = false

    private val resumeFocus = Runnable { startFocus() }

    init {
        holder.addCallback(this)
        setOnTouchListener { view, event ->
            if (event.action == MotionEvent.ACTION_UP && view.width > 0 && view.height > 0) {
                val x = event.x / view.width
                val y = event.y / view.height
                cameraHandler.post { focusAt(x, y) }
            }
            true
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        cameraHandler.post { open(holder) }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        cameraHandler.post { orient() } // the device may have been rotated
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // The camera must stop drawing before this returns.
        val closed = CountDownLatch(1)
        cameraHandler.post {
            close()
            closed.countDown()
        }
        closed.await(1, TimeUnit.SECONDS)
    }

    private fun open(surface: SurfaceHolder) {
        close()
        finished = false
        try {
            // Prefer the back camera; fall back to whatever exists.
            val count = Camera.getNumberOfCameras()
            val id = (0 until count).firstOrNull {
                Camera.getCameraInfo(it, info)
                info.facing == Camera.CameraInfo.CAMERA_FACING_BACK
            } ?: 0
            check(count > 0)
            Camera.getCameraInfo(id, info)
            val opened = Camera.open(id)
            camera = opened

            val parameters = opened.parameters
            // Around 1280x720 decodes quickly and still resolves a QR code held at arm's length.
            val chosen = parameters.supportedPreviewSizes.minBy { abs(it.width * it.height - 1280 * 720) }
            parameters.setPreviewSize(chosen.width, chosen.height)
            opened.parameters = parameters
            size = opened.parameters.previewSize

            opened.setPreviewDisplay(surface)
            orient()
            val bytes = size!!.width * size!!.height * 3 / 2 // NV21, the default preview format
            opened.addCallbackBuffer(ByteArray(bytes))
            opened.setPreviewCallbackWithBuffer { data, source -> decode(data, source) }
            opened.startPreview()
            startFocus()
        } catch (e: Exception) {
            close()
            post { onError() }
        }
    }

    private fun close() {
        cameraHandler.removeCallbacks(resumeFocus)
        camera?.run {
            runCatching {
                setPreviewCallbackWithBuffer(null)
                cancelAutoFocus()
                stopPreview()
            }
            release()
        }
        camera = null
    }

    private fun orient() {
        val opened = camera ?: return
        val preview = size ?: return
        val display = context.getSystemService(WindowManager::class.java).defaultDisplay
        val degrees = display.rotation * 90 // Surface.ROTATION_0..270 are 0..3
        rotation = if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
            (360 - (info.orientation + degrees) % 360) % 360
        } else {
            (info.orientation - degrees + 360) % 360
        }
        runCatching { opened.setDisplayOrientation(rotation) }
        val sideways = rotation % 180 != 0
        val ratio = if (sideways) preview.height.toFloat() / preview.width
        else preview.width.toFloat() / preview.height
        post { onAspectRatio(ratio) }
    }

    /**
     * Continuous focus where the camera has it. Otherwise a sweep at the centre, repeated with
     * enough time between for the lens to settle. Fixed-focus cameras need nothing.
     */
    private fun startFocus() {
        val opened = camera ?: return
        if (finished) return
        val modes = runCatching { opened.parameters.supportedFocusModes }.getOrNull().orEmpty()
        val continuous = listOf(
            Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE,
            Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO,
        ).firstOrNull { it in modes }
        if (continuous == null) {
            sweep(0.5f, 0.5f)
            cameraHandler.postDelayed(resumeFocus, FALLBACK_INTERVAL_MILLIS)
            return
        }
        runCatching {
            opened.cancelAutoFocus() // releases the lock left by a tap
            val parameters = opened.parameters
            parameters.focusMode = continuous
            if (parameters.maxNumFocusAreas > 0) parameters.focusAreas = null
            if (parameters.maxNumMeteringAreas > 0) parameters.meteringAreas = null
            opened.parameters = parameters
        }
    }

    /** An immediate focus lock where the user tapped, held before normal focusing resumes. */
    private fun focusAt(x: Float, y: Float) {
        if (finished) return
        cameraHandler.removeCallbacks(resumeFocus)
        sweep(x, y)
        // Scheduled whether or not the sweep worked, so focusing never stays stopped.
        cameraHandler.postDelayed(resumeFocus, TAP_HOLD_MILLIS)
    }

    /** One focus run at a point of the preview. */
    private fun sweep(x: Float, y: Float) {
        val opened = camera ?: return
        runCatching {
            opened.cancelAutoFocus() // abandons a run in progress
            val parameters = opened.parameters
            if (Camera.Parameters.FOCUS_MODE_AUTO !in parameters.supportedFocusModes.orEmpty()) return
            parameters.focusMode = Camera.Parameters.FOCUS_MODE_AUTO
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                val r = focusRect(x, y, rotation)
                val area = listOf(Camera.Area(Rect(r[0], r[1], r[2], r[3]), 1000))
                if (parameters.maxNumFocusAreas > 0) parameters.focusAreas = area
                if (parameters.maxNumMeteringAreas > 0) parameters.meteringAreas = area
            }
            opened.parameters = parameters
            opened.autoFocus(null)
        }
    }

    /** The wanted code has been read: stop moving the lens and stop decoding. */
    private fun finish() {
        finished = true
        cameraHandler.removeCallbacks(resumeFocus)
        runCatching { camera?.cancelAutoFocus() }
    }

    private fun decode(data: ByteArray, source: Camera) {
        val preview = size
        if (preview != null && !finished) {
            // The first width*height bytes of NV21 are the grey image; QR codes read at any angle.
            val luminance = PlanarYUVLuminanceSource(
                data, preview.width, preview.height, 0, 0, preview.width, preview.height, false,
            )
            try {
                report(reader.decode(BinaryBitmap(HybridBinarizer(luminance))).text)
            } catch (e: ReaderException) {
                // No readable code in this frame.
            } finally {
                reader.reset()
            }
        }
        if (source === camera) source.addCallbackBuffer(data)
    }

    /** A code held in view is reported once, not on every frame. */
    private fun report(text: String) {
        val now = SystemClock.elapsedRealtime()
        val repeat = text == lastText && now - lastTextAt < 3000
        lastText = text
        lastTextAt = now
        if (!repeat) post { if (onText(text)) cameraHandler.post { finish() } }
    }
}
