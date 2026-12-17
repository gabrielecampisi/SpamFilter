package com.spamfilter.app

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
            val paused = prefs.pauseUntil > System.currentTimeMillis()
            if (paused) {
                respondToCall(callDetails, allowResponse)
                return
            }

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
