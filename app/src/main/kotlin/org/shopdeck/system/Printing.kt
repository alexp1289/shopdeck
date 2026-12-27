/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.system

import org.shopdeck.asSentence
import android.app.Activity
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.print.PrintHelper
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Printing goes through Android's print framework, which hands the job to an installed print
 * service (AOSP's Default Print Service speaks IPP over Wi-Fi). [activity] must be an Activity.
 */
object Printing {
    fun print(activity: Activity, file: File) {
        try {
            if (file.extension.equals("pdf", ignoreCase = true)) printPdf(activity, file)
            else PrintHelper(activity).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }
                .printBitmap(file.name, checkNotNull(decodeImage(file, 3000)) { "Unreadable image" })
        } catch (e: Exception) {
            activity.toast("Cannot print: ${e.message.orEmpty().asSentence()}")
        }
    }

    private fun printPdf(activity: Activity, file: File) {
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal,
                callback: LayoutResultCallback,
                extras: Bundle?,
            ) {
                if (cancellationSignal.isCanceled) return callback.onLayoutCancelled()
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback.onLayoutFinished(info, oldAttributes != newAttributes)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal,
                callback: WriteResultCallback,
            ) {
                thread {
                    try {
                        file.inputStream().use { input ->
                            FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) }
                        }
                        if (cancellationSignal.isCanceled) callback.onWriteCancelled()
                        else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: IOException) {
                        callback.onWriteFailed(e.message)
                    }
                }
            }
        }
        activity.getSystemService(PrintManager::class.java).print(file.name, adapter, null)
    }
}
