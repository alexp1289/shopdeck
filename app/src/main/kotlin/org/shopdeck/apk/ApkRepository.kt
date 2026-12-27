/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.apk

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class ApkFile(
    val file: File,
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val icon: Drawable?,
)

data class InstalledApp(
    val label: String,
    val packageName: String,
    val versionCode: Long,
    /** Base APK first, then any splits. */
    val apks: List<File>,
)

class ApkRepository(private val context: Context) {
    private val packages: PackageManager = context.packageManager

    /** Null if the file is not a readable APK. Blocking. */
    fun inspect(file: File): ApkFile? {
        val info = packages.getPackageArchiveInfo(file.path, 0) ?: return null
        val app = info.applicationInfo ?: return null
        app.sourceDir = file.path
        app.publicSourceDir = file.path // needed to load the archive's own label and icon
        return ApkFile(
            file = file,
            label = app.loadLabel(packages).toString(),
            packageName = info.packageName,
            versionName = info.versionName ?: "?",
            versionCode = info.longVersionCode,
            icon = runCatching { app.loadIcon(packages) }.getOrNull(),
        )
    }

    fun userApps(): List<InstalledApp> = packages.getInstalledPackages(0)
        .mapNotNull { info ->
            val app = info.applicationInfo ?: return@mapNotNull null
            if (app.flags and ApplicationInfo.FLAG_SYSTEM != 0) return@mapNotNull null
            if (info.packageName == context.packageName) return@mapNotNull null
            InstalledApp(
                label = app.loadLabel(packages).toString(),
                packageName = info.packageName,
                versionCode = info.longVersionCode,
                apks = listOf(File(app.sourceDir)) + app.splitSourceDirs.orEmpty().map { File(it) },
            )
        }
        .sortedBy { it.label.lowercase() }

    /**
     * Copies an installed app's APK(s) into [folder]. A split app becomes a "*.splits" folder;
     * those need a split-capable installer (or adb install-multiple) to restore.
     */
    fun backup(app: InstalledApp, folder: File): File {
        val name = "${app.packageName}_${app.versionCode}"
        return if (app.apks.size == 1) {
            folder.mkdirs()
            File(folder, "$name.apk").also { copy(app.apks[0], it) }
        } else {
            File(folder, "$name.splits").also { dir ->
                if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Could not create $dir")
                app.apks.forEach { copy(it, File(dir, it.name)) }
            }
        }
    }

    private fun copy(source: File, target: File) {
        val temp = File(target.path + ".part")
        try {
            source.inputStream().use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            if (temp.length() != source.length()) throw IOException("Size check failed")
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }
}
