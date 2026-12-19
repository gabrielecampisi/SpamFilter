package com.spamfilter.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.worker.CallFilterOfflineScheduler
import com.spamfilter.app.worker.SyncScheduler

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        createChannels()
        val prefs = Prefs(this)
        SyncScheduler.schedule(this, prefs.syncHours)
        CallFilterOfflineScheduler.schedule(this)
        CallFilterOfflineScheduler.updateIfNeeded(this)
        if (prefs.autoCleanupDays > 0) {
            Db.get(this).deleteCallsOlderThan(prefs.autoCleanupDays)
        }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val calls = NotificationChannel(
            CHANNEL_ID,
            "Chiamate bloccate",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Notifiche per le chiamate bloccate da SpamFilter"
            enableVibration(false)
        }
        nm.createNotificationChannel(calls)

        val sms = NotificationChannel(
            CHANNEL_SMS_ID,
            "SMS sospetti",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Notifiche per gli SMS sospetti rilevati da SpamFilter"
            enableVibration(false)
        }
        nm.createNotificationChannel(sms)

        val db = NotificationChannel(
            CHANNEL_DB_ID,
            "Database offline CallFilter",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Avvisi quando il download del database offline CallFilter non riesce"
        }
        nm.createNotificationChannel(db)
    }

    companion object {
        const val CHANNEL_ID = "blocked_calls"
        const val CHANNEL_SMS_ID = "suspicious_sms"
        const val CHANNEL_DB_ID = "offline_db"
    }
}
