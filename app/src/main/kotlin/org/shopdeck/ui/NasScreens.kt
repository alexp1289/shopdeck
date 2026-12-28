/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.shopdeck.nas.BackupItem
import org.shopdeck.nas.BackupPlan
import org.shopdeck.nas.FoundNas
import org.shopdeck.nas.NasDiscovery
import org.shopdeck.nas.NasException
import org.shopdeck.nas.NasProfile
import org.shopdeck.nas.RemoteEntry
import org.shopdeck.nas.SmbFs
import org.shopdeck.nas.joinPath
import org.shopdeck.nas.testNas
import org.shopdeck.plural
import org.shopdeck.storage.FileScanner
import org.shopdeck.storage.MediaKind
import org.shopdeck.system.toast

/** Connects and runs [block] off the main thread. */
private suspend fun <T> onNas(profile: NasProfile, password: String, block: (SmbFs) -> T): Result<T> =
    withContext(Dispatchers.IO) {
        runCatching { SmbFs.connect(profile, password).use(block) }
    }

private fun reason(e: Throwable): String = NasException.from(e).message.orEmpty()

/** The saved NAS profiles, each marked Ready only if it answers right now. */
@Composable
fun NasScreen(model: AppViewModel) {
    val profiles by model.nas.profiles.collectAsState()
    var check by remember { mutableStateOf(0) }
    // Null while being checked; otherwise the problem, or empty when ready.
    val status = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(profiles, check, model.refreshKey) {
        status.clear()
        profiles.forEach { profile ->
            launch {
                val password = model.nas.password(profile.id)
                status[profile.id] = onNas(profile, password) { fs -> fs.list(profile.folder) }
                    .fold({ "" }, ::reason)
            }
        }
    }
    val chosen = model.nasSelection

    ShopDeckScreenFrame("Network Storage", model) {
        ShopDeckSectionCard(Modifier.padding(ScreenPadding)) {
            if (chosen != null) {
                Text(
                    "Choose where to back up ${plural(chosen.size, "item")}.",
                    Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                )
            }
            ButtonBar {
                BigButton("Add NAS") { model.open(Screen.NasEdit(null)) }
                if (profiles.isNotEmpty()) BigButton("Check Again", outlined = true) { check++ }
            }
        }
        ShopDeckSectionCard(
            Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding)
                .weight(1f, fill = false),
        ) {
            if (profiles.isEmpty()) {
                Text("No network storage yet. Tap \"Add NAS\" to set up a shared folder (SMB).", Modifier.padding(24.dp))
            } else {
                LazyColumn {
                    items(profiles, key = { it.id }) { profile ->
                        val state = status[profile.id]
                        FileRow(
                            name = profile.displayName,
                            detail = profile.location(profile.folder) + "\n" + when (state) {
                                null -> "Checking…"
                                "" -> "Ready"
                                else -> state
                            },
                            isFolder = true,
                        ) {
                            if (state == "") model.open(Screen.NasBrowse(profile.id))
                            else if (state != null) model.showMessage(state)
                        }
                        ButtonBar {
                            BigButton("Edit", outlined = true) { model.open(Screen.NasEdit(profile.id)) }
                        }
                    }
                }
            }
        }
    }
}

/** Add or change a profile. */
@Composable
fun NasEditScreen(model: AppViewModel, id: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember(id) { id?.let { model.nas.profile(it) } }
    var name by rememberSaveable { mutableStateOf(saved?.name.orEmpty()) }
    var host by rememberSaveable { mutableStateOf(saved?.host.orEmpty()) }
    var port by rememberSaveable { mutableStateOf((saved?.port ?: NasProfile.DEFAULT_PORT).toString()) }
    var share by rememberSaveable { mutableStateOf(saved?.share.orEmpty()) }
    var folder by rememberSaveable { mutableStateOf(saved?.folder.orEmpty()) }
    var domain by rememberSaveable { mutableStateOf(saved?.domain.orEmpty()) }
    var user by rememberSaveable { mutableStateOf(saved?.user.orEmpty()) }
    // Not saveable: a password has no place in the saved instance state.
    var password by remember { mutableStateOf(id?.let { model.nas.password(it) }.orEmpty()) }
    var result by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf<Job?>(null) }
    var search by remember { mutableStateOf<Job?>(null) }
    var found by remember { mutableStateOf<List<FoundNas>?>(null) }
    var deleting by remember { mutableStateOf(false) }

    fun parsed() = NasProfile.parse(id, name, host, port, share, folder, domain, user)

    ShopDeckScreenFrame(if (id == null) "Add NAS" else "Edit NAS", model) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(ScreenPadding),
        ) {
            ShopDeckSectionCard {
                SectionTitle("Server")
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NasField("Name (optional)", name) { name = it }
                    NasField("IP address or hostname", host, KeyboardType.Uri) { host = it }
                    NasField("Port", port, KeyboardType.Number) { port = it }
                    NasField("Share name", share) { share = it }
                    NasField("Folder in share (optional)", folder) { folder = it }
                }
                ButtonBar {
                    BigButton("Find on Network", enabled = search?.isActive != true, outlined = true) {
                        found = emptyList()
                        search = scope.launch {
                            runCatching {
                                NasDiscovery.search(context).collect { server ->
                                    found = (found.orEmpty() + server).distinct()
                                }
                            }
                            search = null
                        }
                    }
                }
                found?.let { servers ->
                    if (servers.isEmpty()) {
                        Text(
                            if (search != null) "Searching…"
                            else "No servers announced themselves. Type the address instead.",
                            Modifier.padding(16.dp),
                        )
                    }
                    servers.forEach { server ->
                        FileRow(server.name, "${server.host}:${server.port}", isFolder = false) {
                            host = server.host
                            port = server.port.toString()
                            if (name.isBlank()) name = server.name
                        }
                    }
                }
            }
            ShopDeckSectionCard {
                SectionTitle("Sign-In")
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NasField("User name (empty for guest)", user) { user = it }
                    NasField("Password", password, KeyboardType.Password, hidden = true) { password = it }
                    NasField("Domain (optional)", domain) { domain = it }
                }
            }
            result?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.primary) }
            ButtonBar {
                BigButton("Test Connection", enabled = testing == null, outlined = true) {
                    parsed().fold(
                        { profile ->
                            result = "Connecting…"
                            val secret = password
                            testing = scope.launch {
                                val problem = withContext(Dispatchers.IO) {
                                    testNas({ SmbFs.connect(profile, secret) }, profile.folder)
                                }
                                result = problem?.message ?: "Connected. ShopDeck can write to this folder."
                                testing = null
                            }
                        },
                        { result = it.message },
                    )
                }
                BigButton("Save") {
                    parsed().fold(
                        { profile ->
                            runCatching { model.nas.save(profile, password) }.fold(
                                { model.back() },
                                { result = "This device could not protect the password, so nothing was saved." },
                            )
                        },
                        { result = it.message },
                    )
                }
                if (id != null) BigButton("Delete", outlined = true) { deleting = true }
            }
        }
    }

    if (deleting && id != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Are you sure?") },
            text = { Text("Remove this NAS from ShopDeck? Files already on it are not touched.") },
            confirmButton = {
                BigButton("Delete") {
                    deleting = false
                    model.nas.remove(id)
                    model.back()
                }
            },
            dismissButton = { BigButton("Cancel", outlined = true) { deleting = false } },
        )
    }
}

@Composable
private fun NasField(
    label: String,
    value: String,
    type: KeyboardType = KeyboardType.Text,
    hidden: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        onChange,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
    )
}

/** Choose a folder on the NAS, then back up into it. */
@Composable
fun NasBrowseScreen(model: AppViewModel, id: String) {
    val context = LocalContext.current
    val profile = model.nas.profile(id) ?: return
    val password = remember(id) { model.nas.password(id) }
    var path by rememberSaveable { mutableStateOf(profile.folder) }
    var creating by remember { mutableStateOf(false) }
    var version by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val pins by model.pins.pins.collectAsState()
    // Paired with its path, so a stale listing is never shown under another folder's name.
    val loaded by produceState<Pair<String, Result<List<RemoteEntry>>>?>(null, path, version, model.refreshKey) {
        value = path to onNas(profile, password) { fs ->
            fs.list(path).filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
        }
    }
    val listing = loaded?.takeIf { it.first == path }?.second
    val ready = listing?.isSuccess == true
    val chosen = model.nasSelection
    val root = profile.folder

    fun up() {
        path = path.substringBeforeLast('/', "")
    }
    BackHandler(enabled = path != root) { up() }

    fun backUp(what: String, items: () -> List<BackupItem>) = model.startNasBackup(profile, path, what, items)

    fun category(title: String, kinds: Set<MediaKind>) = backUp(title) {
        val folders = pins.mapNotNull { it.resolve(model.volumeRoots) }
        val files = FileScanner.find(
            mediaRoots(model.volumes, folders),
            kinds.flatMap { it.extensions }.toSet(),
            limit = Int.MAX_VALUE,
            maxDepth = 32,
            maxEntries = Int.MAX_VALUE,
        )
        BackupPlan.category(title, files, model.volumes.map { it.label to it.root })
    }

    val actions: @Composable () -> Unit = {
        Column {
            ButtonBar {
                if (chosen != null) {
                    BigButton("Back Up ${plural(chosen.size, "Item")} Here", enabled = ready) {
                        backUp(plural(chosen.size, "item")) { BackupPlan.selection(chosen) }
                    }
                } else {
                    MediaCategory.entries.forEach {
                        BigButton("Back Up ${it.title}", enabled = ready) { category(it.title, it.kinds) }
                    }
                    BigButton("Back Up Folder Shortcuts", enabled = ready && pins.isNotEmpty()) {
                        val shortcuts = pins.map { it.displayName to it.resolve(model.volumeRoots) }
                        val missing = shortcuts.count { it.second?.isDirectory != true }
                        if (missing > 0) {
                            context.toast("Some folder shortcuts are not connected and are left out: $missing.")
                        }
                        backUp("Folder Shortcuts") {
                            BackupPlan.shortcuts(shortcuts.mapNotNull { (name, dir) ->
                                dir?.takeIf { it.isDirectory }?.let { name to it }
                            })
                        }
                    }
                }
            }
        }
    }

    ShopDeckScreenFrame(profile.displayName, model, bottomBar = actions) {
        ShopDeckSectionCard(Modifier.padding(ScreenPadding)) {
            Text(profile.location(path), Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp))
            if (chosen == null) {
                Text(
                    "Categories are collected from DCIM, Pictures, Movies, Screenshots, Download, Documents " +
                        "and your folder shortcuts.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            ButtonBar {
                BigButton("Up", enabled = path != root, outlined = true) { up() }
                BigButton("New Folder", enabled = ready, outlined = true) { creating = true }
            }
        }
        ShopDeckSectionCard(
            Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding)
                .weight(1f, fill = false),
        ) {
            val folders = listing?.getOrNull()
            when {
                listing == null -> Text("Loading…", Modifier.padding(24.dp))
                folders == null -> {
                    Text(reason(listing.exceptionOrNull()!!), Modifier.padding(24.dp))
                    ButtonBar { BigButton("Try Again", outlined = true) { version++ } }
                }
                folders.isEmpty() -> Text("No subfolders here.", Modifier.padding(24.dp))
                else -> LazyColumn {
                    items(folders, key = { it.name }) { entry ->
                        FileRow(entry.name, "Folder", isFolder = true) { path = joinPath(path, entry.name) }
                    }
                }
            }
        }
    }

    if (creating) {
        TextDialog("New folder", "", "Folder name", onDismiss = { creating = false }) { name ->
            creating = false
            val clean = name.trim()
            if (clean.isEmpty() || clean != BackupPlan.safeName(clean)) {
                context.toast("That name cannot be used on a NAS.")
            } else {
                scope.launch {
                    onNas(profile, password) { it.mkdir(joinPath(path, clean)) }.fold(
                        { path = joinPath(path, clean) },
                        { context.toast(reason(it)) },
                    )
                }
            }
        }
    }
}
