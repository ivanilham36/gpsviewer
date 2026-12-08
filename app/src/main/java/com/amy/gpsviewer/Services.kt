package com.amy.gpsviewer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Titik akses BleClient untuk service yang dibuat sistem (listener notifikasi). */
object AppHolder {
    @Volatile
    var ble: BleClient? = null
}

/** Layar ESP hanya punya font ASCII, jadi emoji/aksen dibuang. */
fun asciiOnly(s: String, max: Int): String =
    s.filter { it.code in 32..126 }.replace(Regex("\\s+"), " ").trim().take(max)

/** Meneruskan notifikasi dari aplikasi yang diizinkan ke ESP lewat BLE. */
class NotifService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        AppStore.init(applicationContext)
        if (!AppStore.forwardNotif.value) return
        if (sbn.packageName == packageName) return
        if (sbn.packageName !in AppStore.whitelist.value) return
        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        val ex = n.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val ble = AppHolder.ble ?: return
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) {
            sbn.packageName
        }
        val msg = asciiOnly(listOf(title, text).filter { it.isNotBlank() }.joinToString(": "), 100)
        if (msg.isBlank()) return
        ble.send(Proto.notif(asciiOnly(app, 16).ifBlank { "HP" }, msg))
    }
}

/** Service latar depan supaya GPS dan BLE tetap hidup saat layar HP mati. */
class NavService : Service() {
    private var wl: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val dest = intent?.getStringExtra("dest").orEmpty().ifBlank { "tujuan" }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("nav", "Navigasi", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(this, "nav")
            .setSmallIcon(android.R.drawable.ic_menu_mapmode)
            .setContentTitle("GPS Viewer")
            .setContentText("Navigasi ke $dest")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(1, n)
        }
        if (wl == null) {
            val pm = getSystemService(PowerManager::class.java)
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gpsviewer:nav").apply {
                acquire(6 * 60 * 60 * 1000L)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        try {
            wl?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
