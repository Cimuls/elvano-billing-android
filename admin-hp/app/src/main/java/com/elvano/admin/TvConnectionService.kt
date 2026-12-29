package com.elvano.admin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Keeps the Admin -> TV direct WebSocket connections alive while the dashboard
 * Activity is backgrounded or removed from Recents. The connection manager is
 * process-wide and callbacks are rebound by MainActivity when it is recreated.
 */
class TvConnectionService : Service() {
    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (manager == null) {
            val prefs = getSharedPreferences("tv_connections", MODE_PRIVATE)
            val token = getSharedPreferences("tv_connections", MODE_PRIVATE)
                .getString("tv_host_auth_token", null).orEmpty()
            if (token.isNotBlank()) {
                val created = TvDirectConnectionManager(
                    applicationContext,
                    token,
                    { _, _ -> },
                    { _, _ -> }
                )
                manager = created
                (1..6).forEach { id ->
                    prefs.getString("unit_${id}_ip", "").orEmpty()
                        .takeIf { it.isNotBlank() }?.let { created.connect(id, it) }
                }
                created.startDiscovery()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val channelId = "elvano_tv_connection"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Koneksi TV Elvano",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjaga koneksi Admin dengan TV Client tetap aktif"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Elvano • Koneksi TV aktif")
            .setContentText("Menjaga koneksi hingga 6 TV Client")
            .setOngoing(true)
            .build()
    }

    companion object {
        @Volatile var manager: TvDirectConnectionManager? = null
            internal set
        private const val NOTIFICATION_ID = 6106
    }
}
