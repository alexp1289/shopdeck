/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import org.shopdeck.data.PRIMARY_VOLUME
import org.shopdeck.storage.MediaScan
import org.shopdeck.storage.MediaItem
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.shopdeck.storage.FolderStats
import org.shopdeck.storage.SortOrder
import org.shopdeck.storage.deleteTree
import org.shopdeck.plural
import org.shopdeck.asSentence
import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import org.shopdeck.wifi.LanKeepAlive
import org.shopdeck.nas.SmbFs
import org.shopdeck.nas.NasStore
import org.shopdeck.nas.NasProfile
import org.shopdeck.nas.NasBackup
import org.shopdeck.nas.BackupItem
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.shopdeck.data.PinRepository
import org.shopdeck.data.PinnedFolder
import org.shopdeck.storage.StorageAccess
import org.shopdeck.storage.TransferManager
import org.shopdeck.storage.TransferMode
import org.shopdeck.storage.Verify
import org.shopdeck.storage.Volume
import org.shopdeck.storage.Volumes
import org.shopdeck.storage.pickSdCard
import org.shopdeck.system.toast
import org.shopdeck.wifi.DropHost
import org.shopdeck.wifi.localWifiAddress

sealed interface Screen {
    data object Home : Screen
    data class Folder(val dir: File) : Screen
    data object Recent : Screen
    data object Media : Screen
    data class MediaFolderFiles(val dir: File) : Screen
    data object HiddenFolders : Screen
    data class Viewer(val file: File) : Screen
    data object Vault : Screen
    data object WifiDrop : Screen
    data object Receive : Screen
    data object Settings : Screen
    data object Nas : Screen
    data class NasEdit(val id: String?) : Screen
    data class NasBrowse(val id: String) : Screen
}

/** The clipboard: files to be copied or moved into whichever folder they are pasted in. */
data class PendingTransfer(val sources: List<File>, val mode: TransferMode)

enum class Feature(val label: String) {
    RECENT("Recent Files"),
    MEDIA("Media Browser"),
    VAULT("APK Vault"),
    WIFI_DROP("Wi-Fi Drop"),
    RECEIVE("Scan to Receive"),
    NETWORK("Network Storage"),
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val pins = PinRepository(File(app.filesDir, "pins.json"))

    val nas = NasStore(app)

    /** The files waiting for a NAS destination, or null to offer categories and favorite folders. */
    var nasSelection by mutableStateOf<List<File>?>(null)
        private set

    private val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    var hasAccess by mutableStateOf(StorageAccess.isGranted(app))
        private set
    var volumes by mutableStateOf(Volumes.list(app))
        private set
    /** Bumped to make screens re-read the file system. */
    var refreshKey by mutableStateOf(0)
        private set

    var pending by mutableStateOf<PendingTransfer?>(null)

    /** Short results shown at the bottom of whichever screen is open. */
    val snackbar = SnackbarHostState()

    var sortOrder by mutableStateOf(
        SortOrder.entries.firstOrNull { it.name == prefs.getString("sortOrder", null) } ?: SortOrder.NAME_ASC,
    )
        private set
    var deleting by mutableStateOf(false)
        private set

    /** Every document, picture and video found, newest first; null until something is known. */
    var media by mutableStateOf<List<MediaItem>?>(null)
        private set
    var scanning by mutableStateOf(false)
        private set
    private var scanJob: Job? = null
    private var scanned: Any? = null
    private var scanComplete = false

    /** Folders the user has hidden from the categories. Their files are untouched. */
    var hiddenFolders by mutableStateOf(prefs.getStringSet("hiddenFolders", emptySet()).orEmpty().toSet())
        private set

    // Kept here so these screens are unchanged after viewing a file.
    var mediaCategory by mutableStateOf(MediaCategory.DOCUMENTS)
        private set
    var mediaList by mutableStateOf(LazyListState())
        private set
    var mediaGrid by mutableStateOf(LazyGridState())
        private set

    // Last figures shown on the home screen, kept so they do not blank out on every visit.
    var tallies by mutableStateOf<Map<Category, Tally>?>(null)
    var pinStats by mutableStateOf(emptyMap<String, FolderStats>())

    var features by mutableStateOf(Feature.entries.filter { prefs.getBoolean(it.name, true) }.toSet())
        private set
    var verifyChecksum by mutableStateOf(prefs.getBoolean("verifyChecksum", true))
        private set

    var themeMode by mutableStateOf(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM,
    )
        private set

    /** True while the camera viewfinder is in front of the user. */
    var scannerActive by mutableStateOf(false)

    /** True while a screen draws under the system bars and handles the insets itself. */
    var fullBleed by mutableStateOf(false)

    val receiver = Receiver(app, viewModelScope, onSaved = { refreshKey++ })

    val volumeRoots: Map<String, File> get() = volumes.associate { it.id to it.root }

    /** The mounted microSD card, or null. */
    val sdCard: Volume? get() = pickSdCard(volumes, { it.removable }, { it.label })

    fun openMedia(category: MediaCategory) {
        // Another category starts at the top.
        if (category != mediaCategory) mediaList = LazyListState()
        mediaCategory = category
        open(Screen.Media)
    }

    fun openMediaFolder(dir: File) {
        mediaGrid = LazyGridState()
        open(Screen.MediaFolderFiles(dir))
    }

    /** Searches again if the shortcuts, drives or files have changed since the last search. */
    fun scanMedia() {
        val wanted = Triple(pins.pins.value, volumes, refreshKey)
        if (wanted == scanned) return
        scanned = wanted
        scanJob?.cancel()
        val internal = volumes.firstOrNull { it.id == PRIMARY_VOLUME }?.root
        val roots = volumeRoots
        val shortcuts = pins.pins.value
        scanning = true
        scanJob = viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                MediaScan.scan(
                    internal,
                    shortcuts.mapNotNull { it.resolve(roots) },
                    isCancelled = { !isActive },
                    // Only the first search shows partial results; later ones keep the last list up.
                    onProgress = { if (!scanComplete && isActive) media = it },
                )
            }
            media = found
            scanComplete = true
            scanning = false
        }
    }

    fun hideFolder(dir: File) = setHidden(hiddenFolders + dir.path)

    fun showFolder(path: String) = setHidden(hiddenFolders - path)

    private fun setHidden(paths: Set<String>) {
        prefs.edit().putStringSet("hiddenFolders", paths).apply()
        hiddenFolders = paths
    }

    fun updateThemeMode(mode: ThemeMode) {
        prefs.edit().putString("theme", mode.name).apply()
        themeMode = mode
    }

    fun open(screen: Screen) {
        stack.add(screen)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun home() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** Re-check permission and SD cards, e.g. after returning from Settings. */
    fun refresh() {
        hasAccess = StorageAccess.isGranted(getApplication())
        volumes = Volumes.list(getApplication())
        refreshKey++
    }

    fun setFeature(feature: Feature, on: Boolean) {
        prefs.edit().putBoolean(feature.name, on).apply()
        features = if (on) features + feature else features - feature
        if (feature == Feature.WIFI_DROP && !on) stopDrop()
    }

    fun updateVerifyChecksum(on: Boolean) {
        prefs.edit().putBoolean("verifyChecksum", on).apply()
        verifyChecksum = on
    }

    fun volumeOf(file: File): Volume? =
        volumes.firstOrNull { file.path == it.root.path || file.path.startsWith(it.root.path + "/") }

    fun pinFolder(dir: File) {
        val pin = PinnedFolder.fromDirectory(dir, volumeRoots)
        val message = when {
            pin == null -> "This folder is not on a known storage volume."
            pins.add(pin) -> "Added ${pin.displayName} to favorite folders."
            else -> "This folder is already a favorite."
        }
        getApplication<Application>().toast(message)
    }

    /** @return false if another transfer is still running. */
    fun startTransfer(sources: List<File>, destination: File, mode: TransferMode): Boolean {
        val verify = if (verifyChecksum) Verify.SHA256 else Verify.SIZE
        val started = TransferManager.start(getApplication(), sources, destination, mode, verify)
        if (!started) getApplication<Application>().toast("A transfer is already running.")
        return started
    }

    fun paste(destination: File) {
        val job = pending ?: return
        if (startTransfer(job.sources, destination, job.mode)) pending = null
    }

    fun updateSortOrder(order: SortOrder) {
        prefs.edit().putString("sortOrder", order.name).apply()
        sortOrder = order
    }

    /** Permanently deletes [targets]. The caller must have confirmed with the user. */
    fun delete(targets: List<File>) {
        if (deleting) return
        if (TransferManager.busy) {
            showMessage("Wait for the transfer to finish, then delete.")
            return
        }
        deleting = true
        viewModelScope.launch {
            val failed = withContext(Dispatchers.IO) { targets.count { !deleteTree(it) } }
            // Whatever is gone can no longer be pasted.
            pending = pending?.let { clip ->
                clip.copy(sources = clip.sources.filter { it.exists() }).takeIf { it.sources.isNotEmpty() }
            }
            deleting = false
            // Drop deleted files now rather than when the next search finishes.
            media = media?.filter { it.file.exists() }
            refreshKey++
            val deleted = plural(targets.size - failed, "item")
            showMessage(if (failed == 0) "Deleted $deleted." else "Deleted $deleted. Could not delete $failed.")
        }
    }

    fun showMessage(message: String) {
        viewModelScope.launch { snackbar.showSnackbar(message) }
    }

    // ---- Pin backup ----

    val backupDir = File(Environment.getExternalStorageDirectory(), "Documents/ShopDeck")

    fun backupPins() {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val target = File(backupDir, "shopdeck-favorites-$stamp.json")
        val message = runCatching { pins.exportTo(target) }
            .fold({ "Backup saved to ${target.path}." }, { "Backup failed: ${it.message.orEmpty().asSentence()}" })
        getApplication<Application>().toast(message)
    }

    fun restorePins(file: File, replace: Boolean) {
        val message = runCatching { pins.import(file, replace) }
            .fold({ "Restore complete. You now have ${plural(it, "favorite folder")}." }, { "Restore failed: ${it.message.orEmpty().asSentence()}" })
        getApplication<Application>().toast(message)
    }

    // ---- Network Storage ----

    fun openNas(selection: List<File>? = null) {
        nasSelection = selection
        open(Screen.Nas)
    }

    /** Sends whatever [items] collects into [folder]. [what] names it in the progress dialog. */
    fun startNasBackup(profile: NasProfile, folder: String, what: String, items: () -> List<BackupItem>) {
        val app = getApplication<Application>()
        val password = nas.password(profile.id)
        val verify = if (verifyChecksum) Verify.SHA256 else Verify.SIZE
        val title = "Backing up $what"
        val started = TransferManager.startJob(app, title, profile.location(folder)) { listener ->
            // Keeps the Wi-Fi radio awake with the screen off.
            val hold = LanKeepAlive.acquire(app)
            try {
                val files = items()
                if (files.isEmpty()) throw IOException("There are no files to back up.")
                SmbFs.connect(profile, password).use {
                    NasBackup(it, profile::location).run(files, folder, verify, listener)
                }
            } finally {
                hold.release()
            }
        }
        if (!started) app.toast("A transfer is already running.")
    }

    // ---- Wi-Fi Drop ----

    fun chooseShare(files: List<File>) {
        DropHost.choose(files.filter { it.isFile })
        open(Screen.WifiDrop)
    }

    fun startDrop() {
        val app = getApplication<Application>()
        val address = localWifiAddress(app) ?: return app.toast("Connect to Wi-Fi first.")
        try {
            DropHost.start(app, address)
        } catch (e: java.io.IOException) {
            app.toast("Could not start sharing: ${e.message.orEmpty().asSentence()}")
        }
    }

    fun stopDrop() = DropHost.stop()

    /** The app was closed (not just sent to the background), so sharing ends with it. */
    override fun onCleared() = DropHost.stop()
}
