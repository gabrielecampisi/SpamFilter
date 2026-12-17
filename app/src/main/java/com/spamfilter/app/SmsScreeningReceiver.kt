package com.spamfilter.app

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import com.spamfilter.app.data.ContactUtils
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.ui.MainActivity

class SmsScreeningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val prefs = Prefs(context)
        if (!prefs.smsScreening) return
        if (context.checkSelfPermission(android.Manifest.permission.RECEIVE_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return
        val sender = messages.firstOrNull()?.originatingAddress?.trim().orEmpty()
        if (sender.isBlank()) return

        val db = Db.get(context)
        var reason: String? = null
        val black = Rules.matchesAny(db.getRules("black"), sender, prefs.wildcards)
        if (black != null) {
            reason = "Lista nera"
        } else {
            val spam = Rules.lookupSpam(db, sender)
            if (spam != null) reason = "Database spam: $spam"
        }
        if (reason == null && prefs.onlineLookup) {
            val online = OnlineLookup.lookupBlocking(context, sender, prefs, 2000)
            if (online != null) reason = online
        }
        if (reason == null) return

        try {
            abortBroadcast()
        } catch (_: Throwable) {
        }

        val contactName = ContactUtils.name(context, sender).orEmpty()
        db.insertCall(
            sender,
            contactName,
            "blocked",
            "SMS spam: $reason",
            System.currentTimeMillis()
        )

        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val title = if (contactName.isNotBlank()) "SMS spam bloccato: $contactName" else "SMS spam bloccato: $sender"
        val details = if (contactName.isNotBlank()) "$sender · $reason" else reason
        val pi = PendingIntent.getActivity(
            context,
            sender.hashCode(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, App.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setColor(0xFF0E9F6E.toInt())
            .setContentTitle(title)
            .setContentText(details)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(sender.hashCode(), n)
    }
}
