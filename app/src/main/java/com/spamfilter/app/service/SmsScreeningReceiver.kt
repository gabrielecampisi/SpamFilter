package com.spamfilter.app.service
import com.spamfilter.app.R
import com.spamfilter.app.App

import kotlinx.coroutines.launch
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import com.spamfilter.app.data.ContactState
import com.spamfilter.app.data.ContactUtils
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.ui.MainActivity

/**
 * Rileva SMS sospetti senza intervenire sulla consegna.
 * SpamFilter non è l'app SMS predefinita: non può bloccare né eliminare SMS.
 */
class SmsScreeningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try { process(context.applicationContext, intent) }
            finally { pending.finish() }
        }
    }

    private fun process(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        if (!prefs.smsScreening) return
        if (context.checkSelfPermission(android.Manifest.permission.RECEIVE_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        if (!prefs.protectionEnabled || prefs.pauseUntil > System.currentTimeMillis()) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return
        val sender = messages.firstOrNull()?.originatingAddress?.trim().orEmpty()
        if (sender.isBlank()) return

        val db = Db.get(context)
        val contact = ContactUtils.lookup(context, sender)
        if (contact.state == ContactState.KNOWN && prefs.ignoreContacts) return
        if (Rules.matchesAny(db.getRules("white"), sender, prefs.wildcards) != null) return

        var reason: String? = null
        val black = Rules.matchesAny(db.getRules("black"), sender, prefs.wildcards)
        if (black != null) {
            reason = "Lista nera"
        } else {
            val spam = Rules.lookupSpam(db, sender)
            if (spam != null) reason = "Database spam: $spam"
        }
        if (reason == null && prefs.onlineLookup && prefs.onlineConsent) {
            val online = OnlineLookup.lookupBlocking(context, sender, prefs, 1500)
            if (online != null &&
                online.risk.order >= com.spamfilter.app.data.reputation.ReputationRisk.SUSPECTED.order
            ) {
                reason = online.primaryReason ?: online.category.title
            }
        }
        if (reason == null) return

        val contactName = contact.name.orEmpty()
        val fullReason = "SMS sospetto: $reason"
        try {
            db.insertSms(sender, contactName, fullReason, System.currentTimeMillis())
        } catch (_: Throwable) {
        }

        if (!prefs.notifyBlocked) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val title = if (contactName.isNotBlank()) {
            "SMS sospetto: $contactName"
        } else {
            "SMS sospetto: $sender"
        }
        val details = if (contactName.isNotBlank()) "$sender · $reason" else reason
        val pi = PendingIntent.getActivity(
            context,
            sender.hashCode(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, App.CHANNEL_SMS_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setColor(0xFFDC2626.toInt())
            .setContentTitle(title)
            .setContentText(details)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(
                if (prefs.privacyNotifications) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(sender.hashCode(), n)
    }
}
