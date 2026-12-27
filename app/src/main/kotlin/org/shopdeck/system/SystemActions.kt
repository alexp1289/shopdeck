/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.system

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

/** Starts [intent], showing a message instead of crashing when the OEM removed the target. */
fun Context.launchSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        toast("Not available on this device.")
    } catch (e: SecurityException) {
        toast("Blocked by this device.")
    }
}

fun Context.openPrintSettings() = launchSafely(Intent(Settings.ACTION_PRINT_SETTINGS))
fun Context.openAppInfo(packageName: String = this.packageName) = launchSafely(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
)

private fun Context.contentUri(file: File): Uri? = try {
    FileProvider.getUriForFile(this, "$packageName.files", file)
} catch (e: IllegalArgumentException) {
    toast("This location cannot be shared with other apps.")
    null
}

/** Hands the APK to the system installer, asking for the unknown-sources permission first. */
fun Context.installApk(file: File) {
    if (!packageManager.canRequestPackageInstalls()) {
        toast("Allow ShopDeck to install apps, then tap Install again.")
        launchSafely(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
        )
        return
    }
    val uri = contentUri(file) ?: return
    launchSafely(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )
}

fun Context.shareFile(file: File) {
    val uri = contentUri(file) ?: return
    val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(file.name, uri)
    launchSafely(Intent.createChooser(send, file.name))
}

fun Context.openWithOtherApp(file: File) {
    val uri = contentUri(file) ?: return
    val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    view.clipData = ClipData.newRawUri(file.name, uri)
    launchSafely(Intent.createChooser(view, file.name))
}
