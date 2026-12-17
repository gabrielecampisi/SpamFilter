package com.spamfilter.app

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.concurrent.ConcurrentHashMap
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.core.app.NotificationCompat
import com.spamfilter.app.data.ContactUtils
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.data.SpamRepository
import com.spamfilter.app.ui.MainActivity

class SpamScreeningService : CallScreeningService() {
    private companion object {
        // Call.Details.VERIFICATION_STATUS_FAILED (API 30)
        const val VERIFICATION_STATUS_FAILED = 1
        val recentIncoming = ConcurrentHashMap<String, MutableList<Long>>()

        fun recordIncoming(number: String) {
            val key = number.trim()
            val list = recentIncoming.getOrPut(key) { mutableListOf() }
            synchronized(list) { list.add(System.currentTimeMillis()) }
        }

        fun isSecondTry(number: String): Boolean {
            val key = number.trim()
            val list = recentIncoming[key] ?: return false
            val now = System.currentTimeMillis()
            synchronized(list) {
                val recent = list.filter { now - it <= 5 * 60 * 1000L }
                return recent.size >= 2
            }
        }
    }

    override fun onScreenCall(callDetails: Call.Details) {
        var allowResponse = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(false)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 29 &&
                callDetails.callDirection != Call.Details.DIRECTION_INCOMING
            ) {
                respondToCall(callDetails, allowResponse)
                return
            }

            val prefs = Prefs(this)
            val number = callDetails.handle?.schemeSpecificPart ?: ""

            if (!prefs.protectionEnabled) {
                respondToCall(callDetails, allowResponse)
                return
            }
            val paused = prefs.pauseUntil > System.currentTimeMillis()
            if (paused) {
                respondToCall(callDetails, allowResponse)
                return
            }

            if (number.isNotBlank()) recordIncoming(number)

            if (number.isBlank()) {
                if (!prefs.blockPrivate) {
                    respondToCall(callDetails, allowResponse)
                    return
                }
                val reason = "Numero privato"
                Db.get(this).insertCall("", "", "blocked", reason, System.currentTimeMillis())
                if (prefs.notifyBlocked) notifyBlocked("", reason, "")
                respondToCall(callDetails, blockedResponse(prefs))
                return
            }

            val db = Db.get(this)
            val needContact = prefs.ignoreContacts || prefs.blockNonContacts ||
                prefs.blockForeign || prefs.blockUnverified || prefs.showContactName
            val contactName = if (needContact) ContactUtils.name(this, number) else null
            val isContact = contactName != null

            var reason: String? = null

            if (prefs.ignoreContacts && isContact) {
                reason = null
            } else if (Rules.matchesAny(db.getRules("white"), number, prefs.wildcards) != null) {
                reason = null
            } else {
                val black = Rules.matchesAny(db.getRules("black"), number, prefs.wildcards)
                if (black != null) {
                    reason = "Lista nera"
                } else if (prefs.callbackProtection && isCallback(number, db, prefs)) {
                    reason = null
                } else if (prefs.expectingUntil > System.currentTimeMillis()) {
                    reason = null
                } else {
                    val spam = SpamRepository.lookup(this, number)
                    if (spam != null) {
                        reason = "Database spam: $spam"
                    } else if (prefs.onlineLookup) {
                        val online = OnlineLookup.lookupBlocking(this, number, prefs)
                        if (online != null) reason = online
                    }
                }
                // Le regole euristiche non bloccano mai i numeri presenti in rubrica.
                if (reason == null && prefs.blockUnverified && !isContact && Build.VERSION.SDK_INT >= 30 &&
                    callDetails.callerNumberVerificationStatus == VERIFICATION_STATUS_FAILED
                ) {
                    reason = "Numero non verificato"
                }
                if (reason == null && prefs.blockForeign && !isContact && Rules.isForeign(number)) {
                    reason = "Chiamata dall'estero"
                }
                if (reason == null && prefs.blockNonContacts && !isContact) {
                    reason = "Numero non in rubrica"
                }
                if (reason == null && prefs.quietHoursEnabled && !isContact && inQuietHours(prefs)) {
                    reason = "Ore di quiete"
                }
            }

            val blocked = reason != null
            if (blocked) {
                allowResponse = blockedResponse(prefs)
            }

            val outcome = if (blocked) "blocked" else "answered"
            val reasonForDb = if (blocked) reason else null
            db.insertCall(
                number,
                contactName ?: "",
                outcome,
                reasonForDb,
                System.currentTimeMillis()
            )

            if (blocked && prefs.notifyBlocked) notifyBlocked(number, reason!!, contactName.orEmpty())
            respondToCall(callDetails, allowResponse)
        } catch (_: Throwable) {
            respondToCall(callDetails, allowResponse)
        }
    }

    private fun isCallback(number: String, db: Db, prefs: Prefs): Boolean {
        if (isSecondTry(number)) return true
        val since = System.currentTimeMillis() - 24L * 3600 * 1000
        if (db.hasRecentAnswered(number, since)) return true
        if (this.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            try {
                val uri = android.provider.CallLog.Calls.CONTENT_URI
                val sel = "${android.provider.CallLog.Calls.NUMBER}=? AND ${android.provider.CallLog.Calls.TYPE}=? AND ${android.provider.CallLog.Calls.DATE}>=?"
                val args = arrayOf(number, android.provider.CallLog.Calls.OUTGOING_TYPE.toString(), since.toString())
                contentResolver.query(uri, null, sel, args, null)?.use { c ->
                    if (c.moveToFirst()) return true
                }
            } catch (_: Throwable) {
            }
        }
        return false
    }

    private fun inQuietHours(prefs: Prefs): Boolean {
        val cal = java.util.Calendar.getInstance()
        val nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val start = prefs.quietStart
        val end = prefs.quietEnd
        return if (start < end) {
            nowMin in start until end
        } else {
            nowMin >= start || nowMin < end
        }
    }

    /** Rifiuto classico oppure modalità silenziosa (squilla senza suono né vibrazione). */
    private fun blockedResponse(prefs: Prefs): CallResponse =
        if (prefs.silenceBlocked) {
            CallResponse.Builder()
                .setDisallowCall(false)
                .setRejectCall(false)
                .setSilenceCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build()
        } else {
            CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSilenceCall(false)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build()
        }

    private fun notifyBlocked(number: String, reason: String, contactName: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val displayNumber = number.ifBlank { "Numero privato" }
        val title = if (contactName.isNotBlank()) {
            "Chiamata bloccata: $contactName"
        } else {
            "Chiamata bloccata: $displayNumber"
        }
        val details = if (contactName.isNotBlank()) "$displayNumber · $reason" else reason
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, displayNumber.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setColor(0xFF0E9F6E.toInt())
            .setContentTitle(title)
            .setContentText(details)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(displayNumber.hashCode(), n)
    }
}
