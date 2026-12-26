package io.github.kimzam30.nhakobeam.platform

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import io.github.kimzam30.nhakobeam.NhakoApplication

/**
 * Keeps the app alive while files are moving, so a transfer carries on with the screen off or the
 * app in the background, and for the few minutes it's kept ready to receive (the Quick Settings
 * tile, or a wake-up from another device). Holds WakeLock + WifiLock only during active transfers.
 */
class TransferService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireTransferLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "beam:transfer")?.apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) wakeLock?.acquire(30 * 60 * 1000L)
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
                wifiLock = wm?.createWifiLock(mode, "beam:transfer")?.apply { setReferenceCounted(false) }
            }
            if (wifiLock?.isHeld == false) wifiLock?.acquire()
        }
    }

    private fun releaseTransferLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        val nhako = application as NhakoApplication
        val background = nhako.background
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        val notification = background.serviceNotification()
        // Android stops the whole app if a service started this way never goes to the foreground, or
        // is stopped before it does. So it always does, even when a send already ended (refused in
        // a few milliseconds), and only then steps aside.
        try {
            ServiceCompat.startForeground(this, Notifier.PROGRESS_ID, notification ?: nhako.notifier.ready(woken = false, minutesLeft = 1), type)
        } catch (e: RuntimeException) {
            // Android refused (its daily time for this kind of service ran out). The transfer still
            // runs while Android keeps us around; the next one tries again.
            android.util.Log.w("nhako", "Couldn't show the transfer notification: ${e.message}")
            releaseTransferLocks()
            background.serviceStopped()
            stopSelf()
            return START_NOT_STICKY
        }
        background.serviceStarted()
        if (notification == null) {
            releaseTransferLocks()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            background.serviceStopped()
            stopSelf()
        } else {
            syncTransferLocks(nhako.app.activeTransfers.isNotEmpty())
        }
        return START_NOT_STICKY
    }

    fun syncTransferLocks(active: Boolean) {
        if (active) acquireTransferLocks() else releaseTransferLocks()
    }

    /** Android 15 limits data sync services to 6 hours a day; when that runs out, step aside. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        releaseTransferLocks()
        (application as NhakoApplication).background.serviceStopped()
        stopSelf()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        releaseTransferLocks()
        (application as? NhakoApplication)?.background?.serviceStopped()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: TransferService? = null
            private set
    }
}
