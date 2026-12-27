/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.wifi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val ACTION_STOP_SHARING = "org.shopdeck.STOP_SHARING"
private const val LOCK_TIMEOUT_MILLIS = 15 * 60_000L

/** Foreground service that keeps the CPU and Wi-Fi awake for [LanKeepAlive]'s holders. */
class LanService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var watcher: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SHARING) DropHost.stop()
        // Every start must go foreground, even one that is about to stop again.
        startForeground(2, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        acquireLocks()
        watcher?.cancel()
        watcher = scope.launch {
            // The timeout on the wake lock is a safety net; renew it while work continues.
            val renew = launch {
                while (true) {
                    delay(LOCK_TIMEOUT_MILLIS / 3)
                    wake?.acquire(LOCK_TIMEOUT_MILLIS)
                }
            }
            LanKeepAlive.holders.first { it <= 0 }
            renew.cancel()
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val channel = NotificationChannel("lan", "Wi-Fi sharing", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val builder = Notification.Builder(this, channel.id)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("ShopDeck Wi-Fi transfer is active")
            .setOngoing(true)
        if (DropHost.url.value != null) {
            val stop = PendingIntent.getService(
                this,
                0,
                Intent(this, LanService::class.java).setAction(ACTION_STOP_SHARING),
                PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(Notification.Action.Builder(null, "Stop sharing", stop).build())
        }
        return builder.build()
    }

    @Suppress("DEPRECATION") // HIGH_PERF is the mode that works with the screen off on Android 11
    private fun acquireLocks() {
        if (wake == null) {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shopdeck:lan")
                .apply { setReferenceCounted(false) }
        }
        wake?.acquire(LOCK_TIMEOUT_MILLIS)
        if (wifi == null) {
            wifi = applicationContext.getSystemService(WifiManager::class.java)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "shopdeck:lan")
                .apply { setReferenceCounted(false) }
        }
        wifi?.acquire()
    }

    private fun releaseLocks() {
        wake?.takeIf { it.isHeld }?.release()
        wifi?.takeIf { it.isHeld }?.release()
    }

    /** Swiping the app away ends sharing. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        DropHost.stop()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        releaseLocks()
    }
}
