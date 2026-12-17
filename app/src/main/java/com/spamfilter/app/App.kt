package com.spamfilter.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        createChannel()
        val prefs = Prefs(this)
        SyncScheduler.schedule(this, prefs.syncHours)
        if (prefs.autoCleanupDays > 0) {
            Db.get(this).deleteCallsOlderThan(prefs.autoCleanupDays)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Chiamate bloccate",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Notifiche per le chiamate bloccate da SpamFilter"
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "blocked_calls"
    }
}
