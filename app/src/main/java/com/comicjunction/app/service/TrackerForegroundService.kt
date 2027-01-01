package com.comicjunction.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.MainActivity
import com.comicjunction.app.R
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.vault.PrivateManhwaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TrackerForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observeJob: Job? = null
    private var currentManhwaId: Long = INVALID_ID
    private var currentIsPrivate: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTracking()
                return START_NOT_STICKY
            }

            ACTION_START_OR_UPDATE, null -> {
                val manhwaId = intent?.getLongExtra(EXTRA_MANHWA_ID, INVALID_ID) ?: INVALID_ID
                val isPrivate = intent?.getBooleanExtra(EXTRA_IS_PRIVATE, false) ?: false
                if (manhwaId == INVALID_ID) {
                    stopTracking()
                    return START_NOT_STICKY
                }

                val initialTitle = intent?.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
                val initialChapter = intent?.getIntExtra(EXTRA_CHAPTER, 0) ?: 0
                val initialNotification = buildNotification(
                    context = this,
                    manhwaId = manhwaId,
                    title = initialTitle,
                    chapter = initialChapter,
                    isPrivate = isPrivate
                )
                runCatching { promoteToForeground(initialNotification) }
                // Also notify explicitly to ensure immediate visibility on all OEM skins
                postNotificationSafely(this, initialNotification)

                currentManhwaId = manhwaId
                currentIsPrivate = isPrivate
                TrackerState.setActive(manhwaId, isPrivate)

                if (isPrivate) {
                    observeJob?.cancel()
                    observeJob = null
                } else if (observeJob?.isActive != true) {
                    observeManhwa(manhwaId)
                }
            }
        }
        return START_REDELIVER_INTENT
    }

    private fun observeManhwa(manhwaId: Long) {
        observeJob?.cancel()
        val repository = (application as ComicJunctionApp).repository
        observeJob = serviceScope.launch {
            repository.observeById(manhwaId).collectLatest { entity ->
                if (entity == null) {
                    stopTracking()
                    return@collectLatest
                }
                notifyInPlace(this@TrackerForegroundService, entity)
            }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopTracking() {
        observeJob?.cancel()
        observeJob = null
        currentManhwaId = INVALID_ID
        currentIsPrivate = false
        TrackerState.setActive(null, false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        observeJob?.cancel()
        TrackerState.setActive(null, false)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        // Fresh channel ID so any previously muted/suppressed channel config resets cleanly
        const val CHANNEL_ID = "comic_junction_tracker_v2"
        const val NOTIFICATION_ID = 4201
        const val INVALID_ID = -1L

        const val ACTION_START_OR_UPDATE = "com.comicjunction.app.action.START_TRACKER"
        const val ACTION_STOP = "com.comicjunction.app.action.STOP_TRACKER"
        const val EXTRA_MANHWA_ID = "extra_manhwa_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CHAPTER = "extra_chapter"
        const val EXTRA_IS_PRIVATE = "extra_is_private"

        private const val REQUEST_CONTENT = 100
        private const val REQUEST_INCREMENT = 101
        private const val REQUEST_DECREMENT = 102
        private const val REQUEST_STOP = 103

        fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        fun start(context: Context, manhwa: ManhwaEntity): Boolean {
            ensureNotificationChannel(context)
            if (!canPostNotifications(context)) return false

            val notification = buildNotification(
                context = context,
                manhwaId = manhwa.id,
                title = manhwa.title,
                chapter = manhwa.currentChapter,
                isPrivate = false
            )
            // Post immediately so the user sees the notification even if FGS start is delayed
            postNotificationSafely(context, notification)
            TrackerState.setActive(manhwa.id, false)

            val intent = Intent(context, TrackerForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_MANHWA_ID, manhwa.id)
                putExtra(EXTRA_TITLE, manhwa.title)
                putExtra(EXTRA_CHAPTER, manhwa.currentChapter)
                putExtra(EXTRA_IS_PRIVATE, false)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
            return true
        }

        fun startPrivate(context: Context, item: PrivateManhwaItem, disguise: Boolean): Boolean {
            ensureNotificationChannel(context)
            if (!canPostNotifications(context)) return false

            val displayTitle = if (disguise) "Reading" else item.title
            val notification = buildNotification(
                context = context,
                manhwaId = item.id,
                title = displayTitle,
                chapter = item.currentChapter,
                isPrivate = true
            )
            postNotificationSafely(context, notification)
            TrackerState.setActive(item.id, true)

            val intent = Intent(context, TrackerForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_MANHWA_ID, item.id)
                putExtra(EXTRA_TITLE, displayTitle)
                putExtra(EXTRA_CHAPTER, item.currentChapter)
                putExtra(EXTRA_IS_PRIVATE, true)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
            return true
        }

        fun stop(context: Context) {
            TrackerState.setActive(null, false)
            val intent = Intent(context, TrackerForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIFICATION_ID)
        }

        fun notifyInPlace(context: Context, manhwa: ManhwaEntity) {
            ensureNotificationChannel(context)
            val notification = buildNotification(
                context = context,
                manhwaId = manhwa.id,
                title = manhwa.title,
                chapter = manhwa.currentChapter,
                isPrivate = false
            )
            postNotificationSafely(context, notification)
        }

        fun notifyPrivateInPlace(context: Context, item: PrivateManhwaItem, disguise: Boolean) {
            ensureNotificationChannel(context)
            val notification = buildNotification(
                context = context,
                manhwaId = item.id,
                title = if (disguise) "Reading" else item.title,
                chapter = item.currentChapter,
                isPrivate = true
            )
            postNotificationSafely(context, notification)
        }

        private fun postNotificationSafely(context: Context, notification: Notification) {
            if (!canPostNotifications(context)) return
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, notification)
            }
        }

        fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            // Remove older channel ID once if present
            runCatching { nm.deleteNotificationChannel("comic_junction_tracker_channel") }
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return

            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.tracker_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.tracker_channel_description)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }

        fun buildNotification(
            context: Context,
            manhwaId: Long,
            title: String,
            chapter: Int,
            isPrivate: Boolean
        ): Notification {
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (!isPrivate) {
                    putExtra(MainActivity.EXTRA_OPEN_MANHWA_ID, manhwaId)
                }
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                REQUEST_CONTENT,
                openIntent,
                pendingFlags
            )

            val incIntent = Intent(context, TrackerActionReceiver::class.java).apply {
                setPackage(context.packageName)
                action = TrackerActionReceiver.ACTION_INCREMENT
                putExtra(EXTRA_MANHWA_ID, manhwaId)
                putExtra(EXTRA_IS_PRIVATE, isPrivate)
            }
            val incPendingIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_INCREMENT,
                incIntent,
                pendingFlags
            )

            val decIntent = Intent(context, TrackerActionReceiver::class.java).apply {
                setPackage(context.packageName)
                action = TrackerActionReceiver.ACTION_DECREMENT
                putExtra(EXTRA_MANHWA_ID, manhwaId)
                putExtra(EXTRA_IS_PRIVATE, isPrivate)
            }
            val decPendingIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_DECREMENT,
                decIntent,
                pendingFlags
            )

            val stopIntent = Intent(context, TrackerActionReceiver::class.java).apply {
                setPackage(context.packageName)
                action = TrackerActionReceiver.ACTION_STOP
                putExtra(EXTRA_MANHWA_ID, manhwaId)
                putExtra(EXTRA_IS_PRIVATE, isPrivate)
            }
            val stopPendingIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_STOP,
                stopIntent,
                pendingFlags
            )

            val bodyText = if (isPrivate) {
                "Chapter $chapter"
            } else {
                "Chapter $chapter \u2022 Tap to open reader"
            }

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_comic)
                .setContentTitle(title)
                .setContentText(bodyText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(
                    if (isPrivate) NotificationCompat.VISIBILITY_PRIVATE
                    else NotificationCompat.VISIBILITY_PUBLIC
                )
                .setContentIntent(openPendingIntent)
                .addAction(0, "+1", incPendingIntent)
                .addAction(0, "-1", decPendingIntent)
                .addAction(0, "Stop", stopPendingIntent)
                .build()
        }
    }
}
