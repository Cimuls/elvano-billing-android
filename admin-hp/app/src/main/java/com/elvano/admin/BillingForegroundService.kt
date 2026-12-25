package com.elvano.admin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class BillingForegroundService : Service() {
    private lateinit var sessionRecovery: BillingSessionRecovery
    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, notification("Menyiapkan server TV…"))
        sessionRecovery = BillingSessionRecovery(this)
        sessionRecovery.start()
        val started = BillingRuntime.start(applicationContext)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification(
            if (started) "Server LAN aktif • port 8080" else "Server gagal aktif • buka aplikasi untuk mencoba lagi"
        ))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (BillingRuntime.start(applicationContext)) {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, notification("Server LAN aktif • port 8080"))
        }
        return START_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Elvano Billing Server", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Menjaga koneksi enam TV Client Elvano Station" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Elvano Station • Billing")
            .setContentText(message)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (::sessionRecovery.isInitialized) sessionRecovery.stop()
        // The system may recreate this START_STICKY service. Do not explicitly stop
        // the runtime on Activity destruction; this is the process-level server owner.
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "elvano_billing_server"
        private const val NOTIFICATION_ID = 4201
    }
}
