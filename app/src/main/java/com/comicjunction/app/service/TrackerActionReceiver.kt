package com.comicjunction.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.comicjunction.app.ComicJunctionApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TrackerActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val manhwaId = intent.getLongExtra(
            TrackerForegroundService.EXTRA_MANHWA_ID,
            TrackerForegroundService.INVALID_ID
        )
        val isPrivate = intent.getBooleanExtra(TrackerForegroundService.EXTRA_IS_PRIVATE, false)

        if (action == ACTION_STOP) {
            TrackerForegroundService.stop(context)
            return
        }

        if (manhwaId == TrackerForegroundService.INVALID_ID) return

        val pendingResult = goAsync()
        val app = context.applicationContext as ComicJunctionApp

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (isPrivate) {
                    val delta = when (action) {
                        ACTION_INCREMENT -> 1
                        ACTION_DECREMENT -> -1
                        else -> 0
                    }
                    val (snapshot, updated) = app.vaultRepository.adjustChapter(manhwaId, delta)
                    if (updated != null && !snapshot.config.disableNotifications) {
                        TrackerForegroundService.notifyPrivateInPlace(
                            context = context.applicationContext,
                            item = updated,
                            disguise = snapshot.config.disguiseNotifications
                        )
                    } else {
                        TrackerForegroundService.stop(context.applicationContext)
                    }
                } else {
                    when (action) {
                        ACTION_INCREMENT -> app.repository.incrementChapter(manhwaId)
                        ACTION_DECREMENT -> app.repository.decrementChapter(manhwaId)
                    }
                    val updated = app.repository.getById(manhwaId)
                    if (updated != null) {
                        TrackerForegroundService.notifyInPlace(context.applicationContext, updated)
                    } else {
                        TrackerForegroundService.stop(context.applicationContext)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_INCREMENT = "com.comicjunction.app.action.TRACKER_INCREMENT"
        const val ACTION_DECREMENT = "com.comicjunction.app.action.TRACKER_DECREMENT"
        const val ACTION_STOP = "com.comicjunction.app.action.TRACKER_STOP"
    }
}
