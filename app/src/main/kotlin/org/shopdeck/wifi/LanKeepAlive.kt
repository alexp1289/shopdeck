/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.wifi

import android.content.Context
import android.content.Intent
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Counts the network jobs in progress. [LanService] runs, holding its wake and Wi-Fi locks, for
 * exactly as long as at least one [Hold] is outstanding.
 */
object LanKeepAlive {
    val holders = MutableStateFlow(0)

    class Hold internal constructor() {
        private val released = AtomicBoolean()
        fun release() {
            if (released.compareAndSet(false, true)) holders.update { it - 1 }
        }
    }

    /** Call while the app is in the foreground, i.e. in response to a tap. */
    fun acquire(context: Context): Hold {
        holders.update { it + 1 }
        val app = context.applicationContext
        app.startForegroundService(Intent(app, LanService::class.java))
        return Hold()
    }
}
