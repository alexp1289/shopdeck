/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.storage

import org.shopdeck.plural
import android.content.Context
import android.content.Intent
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class TransferState(
    val title: String,
    val progress: Progress? = null,
    val conflict: Conflict? = null,
    val report: TransferReport? = null,
)

/** Process-wide owner of the running transfer, so it outlives screens and the Activity. */
object TransferManager {
    val state = MutableStateFlow<TransferState?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var cancelled = false
    @Volatile private var answer: CompletableDeferred<Decision>? = null

    val busy: Boolean get() = state.value?.let { it.report == null } == true

    /** @return false if another transfer is still running. */
    @Synchronized
    fun start(
        context: Context,
        sources: List<File>,
        destination: File,
        mode: TransferMode,
        verify: Verify,
    ): Boolean {
        val verb = if (mode == TransferMode.COPY) "Copying" else "Moving"
        return startJob(context, "$verb ${plural(sources.size, "item")}", destination.path) {
            TransferEngine().transfer(sources, destination, mode, verify, it)
        }
    }

    /**
     * Runs any transfer behind the shared progress and conflict dialog, with the app held in the
     * foreground. [destination] names the target if the whole job fails.
     * @return false if another transfer is still running.
     */
    @Synchronized
    fun startJob(
        context: Context,
        title: String,
        destination: String,
        job: suspend (TransferListener) -> TransferReport,
    ): Boolean {
        if (busy) return false
        cancelled = false
        state.value = TransferState(title)
        val app = context.applicationContext
        app.startForegroundService(Intent(app, TransferService::class.java))
        scope.launch {
            var lastUpdate = 0L
            val listener = object : TransferListener {
                override suspend fun onConflict(conflict: Conflict): Decision {
                    val deferred = CompletableDeferred<Decision>()
                    answer = deferred
                    if (cancelled) return Decision(Resolution.CANCEL)
                    state.value = state.value?.copy(conflict = conflict)
                    return deferred.await().also { state.value = state.value?.copy(conflict = null) }
                }

                override fun onProgress(progress: Progress) {
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate < 100) return
                    lastUpdate = now
                    state.value = state.value?.copy(progress = progress)
                }

                override fun isCancelled() = cancelled
            }
            val report = try {
                job(listener)
            } catch (e: Exception) {
                // Last resort, e.g. the SD card vanished mid-walk. Originals are left in place.
                TransferReport(0, 0, listOf(Failure(destination, e.message ?: e.toString())), false)
            }
            state.value = state.value?.copy(conflict = null, report = report)
        }
        return true
    }

    fun resolve(decision: Decision) {
        answer?.complete(decision)
    }

    fun cancel() {
        cancelled = true
        answer?.complete(Decision(Resolution.CANCEL))
    }

    fun dismiss() {
        if (!busy) state.value = null
    }
}
