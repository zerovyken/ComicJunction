package com.comicjunction.app.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.MainActivity
import com.comicjunction.app.R

class LocalServerService : Service() {

    private var server: LocalHttpServer? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }

        val app = application as ComicJunctionApp
        val port = app.settings.state.value.localServerPort.coerceIn(1024, 65535)

        // Stop any previous listener cleanly before rebinding
        server?.stop()
        server = null

        val instance = LocalHttpServer(app, port)
        val result = instance.start()
        val url = result.getOrNull()
        if (url == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        server = instance
        acquireWifiLock()
        val notif = buildNotification(this, url)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        shutdown(callStopSelf = false)
        super.onDestroy()
    }

    private fun shutdown(callStopSelf: Boolean = true) {
        server?.stop()
        server = null
        releaseWifiLock()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        if (callStopSelf) stopSelf()
    }

    private fun acquireWifiLock() {
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            @Suppress("DEPRECATION")
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            if (wifiLock == null) {
                wifiLock = wm.createWifiLock(mode, "ComicJunction:LocalServer").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) wifiLock?.acquire()
        }
    }

    private fun releaseWifiLock() {
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    companion object {
        private const val CHANNEL_ID = "cj_local_server"
        private const val NOTIFICATION_ID = 4207
        const val ACTION_START = "com.comicjunction.app.server.START"
        const val ACTION_STOP = "com.comicjunction.app.server.STOP"

        fun start(context: Context) {
            val intent = Intent(context, LocalServerService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocalServerService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mgr = context.getSystemService(NotificationManager::class.java) ?: return
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Local Web Server",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows the local Wi-Fi URL while the ComicJunction web companion is running."
                }
                mgr.createNotificationChannel(ch)
            }
        }

        private fun buildNotification(context: Context, url: String): Notification {
            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val stopIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, LocalServerService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("CJ Local Server running")
                .setContentText("Open $url on your Wi-Fi")
                .setOngoing(true)
                .setContentIntent(openAppIntent)
                .addAction(0, "Stop Server", stopIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }
    }
}
