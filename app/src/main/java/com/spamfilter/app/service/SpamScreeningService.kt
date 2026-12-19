package com.spamfilter.app.service
import com.spamfilter.app.R
import com.spamfilter.app.App
import com.spamfilter.app.domain.LineProtection
import com.spamfilter.app.domain.DecisionOutcome
import com.spamfilter.app.domain.ScreeningDecision
import com.spamfilter.app.domain.ScreeningInput

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.core.app.NotificationCompat
import com.spamfilter.app.domain.CallbackTracker
import com.spamfilter.app.data.ContactState
import com.spamfilter.app.data.ContactUtils
import com.spamfilter.app.data.Db
import com.spamfilter.app.data.OnlineLookup
import com.spamfilter.app.domain.PhoneNumberNormalizer
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.Rules
import com.spamfilter.app.domain.ScheduledProfile
import com.spamfilter.app.domain.ScreeningPolicy
import com.spamfilter.app.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

class SpamScreeningService : CallScreeningService() {
    private companion object {
        const val TOTAL_BUDGET_MS = 2500L
        const val ONLINE_BUDGET_MS = 1900L
        // Scope breve: il servizio deve rispondere anche se l'oggetto viene distrutto.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val callbackTracker = CallbackTracker()
    }

    override fun onScreenCall(callDetails: Call.Details) {
        val answered = AtomicBoolean(false)
        fun respondOnce(response: CallResponse): Boolean {
            if (!answered.compareAndSet(false, true)) return false
            try {
                respondToCall(callDetails, response)
                return true
            } catch (_: Throwable) {
                return false
            }
        }

        val allowResponse = allowResponse()
        try {
            if (Build.VERSION.SDK_INT >= 29 &&
                callDetails.callDirection != Call.Details.DIRECTION_INCOMING
            ) {
                respondOnce(allowResponse)
                return
            }

            val prefs = Prefs(this)
            val lineKey = LineProtection.key(callDetails.accountHandle)
            lineKey?.let { prefs.noteLine(it) }
            val lineMode = prefs.lineMode(lineKey)
            val effective = ScheduledProfile.activeValues(prefs)
            if (!(effective?.protectionEnabled ?: prefs.protectionEnabled)) {
                respondOnce(allowResponse)
                return
            }
            val now = System.currentTimeMillis()
            if (prefs.pauseUntil > now) {
                respondOnce(allowResponse)
                return
            }

            val rawNumber = callDetails.handle?.schemeSpecificPart ?: ""
            if (rawNumber.isBlank()) {
                val schedPrivate = ScheduledProfile.activeValues(prefs)
                handlePrivateCall(
                    prefs,
                    now,
                    allowResponse,
                    { respondOnce(it) },
                    blockPrivate = !(schedPrivate?.monitorOnly ?: prefs.monitorOnly) && LineProtection.restrict(schedPrivate?.blockPrivate ?: prefs.blockPrivate, lineMode, "private"),
                    silence = schedPrivate?.silenceBlocked ?: prefs.silenceBlocked,
                    lineKey = lineKey
                )
                return
            }

            val started = SystemClock.elapsedRealtime()
            // Il watchdog è indipendente da query SQLite/contatti o rete bloccante.
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            val watchdog = Runnable { respondOnce(allowResponse) }
            handler.postDelayed(watchdog, 3500L)
            scope.launch {
                val decision = try {
                    withTimeoutOrNull(TOTAL_BUDGET_MS) {
                        decide(rawNumber, callDetails, prefs, started, lineMode)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }

                // In caso di timeout o errore la chiamata viene consentita,
                // salvo una decisione locale di blocco già determinata.
                val finalDecision = decision ?: ScreeningDecision(
                    outcome = DecisionOutcome.ALLOW,
                    reason = null
                )
                val response = when (finalDecision.outcome) {
                    DecisionOutcome.SILENCE -> silentResponse()
                    DecisionOutcome.BLOCK -> rejectResponse()
                    DecisionOutcome.ALLOW -> allowResponse
                }
                val delivered = withContext(Dispatchers.Main) {
                    handler.removeCallbacks(watchdog)
                    respondOnce(response)
                }
                if (!delivered) return@launch

                try {
                    val db = Db.get(applicationContext)
                    db.insertCall(
                        rawNumber,
                        finalDecision.contactName.orEmpty(),
                        finalDecision.logOutcome,
                        finalDecision.reason,
                        System.currentTimeMillis(),
                        lineKey = lineKey
                    )
                    if (finalDecision.isBlocked && prefs.notifyBlocked) {
                        notifyBlocked(rawNumber, finalDecision.reason.orEmpty(), finalDecision.contactName.orEmpty(), prefs)
                    }
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
            respondOnce(allowResponse)
        }
    }

    private fun handlePrivateCall(
        prefs: Prefs,
        now: Long,
        allowResponse: CallResponse,
        respondOnce: (CallResponse) -> Unit,
        blockPrivate: Boolean,
        silence: Boolean,
        lineKey: String?
    ) {
        if (!blockPrivate) {
            respondOnce(allowResponse)
            return
        }
        val outcome = if (silence) "silenced" else "blocked"
        val reason = "Numero privato (solo se inoltrato dal sistema)"
        respondOnce(if (silence) silentResponse() else rejectResponse())
        scope.launch {
            try {
                Db.get(applicationContext).insertCall("", "", outcome, reason, now, lineKey = lineKey)
                if (prefs.notifyBlocked) notifyBlocked("", reason, "", prefs)
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun decide(
        rawNumber: String,
        callDetails: Call.Details,
        prefs: Prefs,
        started: Long,
        lineMode: String
    ): ScreeningDecision {
        val app = applicationContext
        val now = System.currentTimeMillis()
        val normalized = PhoneNumberNormalizer.normalize(rawNumber)
        val key = normalized.key ?: rawNumber.trim()

        val db = Db.get(app)
        val contactLookup = ContactUtils.lookup(app, rawNumber)
        val contactName = contactLookup.name
        val contactState: ContactState = contactLookup.state

        val white = Rules.matchesAny(db.getRules("white"), rawNumber, prefs.wildcards)
        val black = Rules.matchesAny(db.getRules("black"), rawNumber, prefs.wildcards)
        val offline = if (prefs.isServiceEnabled(com.spamfilter.app.data.OnlineService.CALLFILTER)) {
            normalized.e164?.let { com.spamfilter.app.data.providers.CallFilterOfflineDb.lookup(app, it) }
        } else null
        val spamLabel = db.lookupSpam(rawNumber) ?: if (
            offline is com.spamfilter.app.data.providers.CallFilterOfflineDb.Lookup.Found && offline.blocked
        ) "CallFilter (offline)" else null

        val recentGrey = prefs.greylistEnabled && db.hasRecentGreylist(rawNumber, now - 24L * 3600 * 1000, now)
        val repeat = callbackTracker.noteIncoming(key, now)
        val sched = ScheduledProfile.activeValues(prefs)
        val callbackAllowed = (sched?.callbackProtection ?: prefs.callbackProtection) && (
            ((sched?.callbackAllowRepeats ?: prefs.callbackAllowRepeats) && repeat && !recentGrey) ||
                isRecentOutgoingOrAnswered(rawNumber, normalized.e164, now)
            )

        val callWaiting = prefs.expectingUntil > now
        val verificationStatus = if (Build.VERSION.SDK_INT >= 30) {
            callDetails.callerNumberVerificationStatus
        } else {
            null
        }
        val quiet = inQuietHours(prefs)

        fun input(online: com.spamfilter.app.data.reputation.ReputationResult?) = ScreeningInput(
            protectionEnabled = sched?.protectionEnabled ?: prefs.protectionEnabled,
            paused = prefs.pauseUntil > now,
            monitorOnly = sched?.monitorOnly ?: prefs.monitorOnly,
            ignoreContacts = sched?.ignoreContacts ?: prefs.ignoreContacts,
            contactState = contactState,
            contactName = contactName,
            whiteMatched = white != null,
            blackReason = if (black != null) "Lista nera" else null,
            spamLabel = spamLabel,
            onlineLabel = online?.takeIf {
                it.risk.order >= com.spamfilter.app.data.reputation.ReputationRisk.SUSPECTED.order
            }?.let { it.primaryReason ?: it.category.title },
            onlineRisk = online?.risk ?: com.spamfilter.app.data.reputation.ReputationRisk.UNKNOWN,
            minRejectRisk = com.spamfilter.app.data.reputation.ReputationRisk.fromId(prefs.minRejectRisk),
            uncertainSilence = prefs.uncertainSilence,
            callbackProtection = sched?.callbackProtection ?: prefs.callbackProtection,
            callbackAllowed = callbackAllowed,
            callWaitingActive = callWaiting,
            blockUnverified = LineProtection.restrict(sched?.blockUnverified ?: prefs.blockUnverified, lineMode, "unverified"),
            verificationStatus = verificationStatus,
            blockForeign = LineProtection.restrict(sched?.blockForeign ?: prefs.blockForeign, lineMode, "foreign"),
            isForeign = Rules.isForeign(rawNumber),
            blockNonContacts = LineProtection.restrict(sched?.blockNonContacts ?: prefs.blockNonContacts, lineMode, "noncontacts"),
            quietHoursEnabled = sched?.quietHoursEnabled ?: prefs.quietHoursEnabled,
            inQuietHours = quiet,
            silenceBlocked = sched?.silenceBlocked ?: prefs.silenceBlocked,
            greylistEnabled = prefs.greylistEnabled,
            recentGreylist = recentGrey
        )

        // Prima decisione locale: nessuna attesa di rete.
        val local = ScreeningPolicy.decide(input(null))
        if (local.outcome != DecisionOutcome.ALLOW || local.reason != null) {
            return local
        }

        // Numero incerto: controllo online solo se attivo e con budget residuo.
        if (!prefs.onlineLookup || callWaiting || prefs.pauseUntil > now) return local
        val elapsed = SystemClock.elapsedRealtime() - started
        val remaining = (TOTAL_BUDGET_MS - elapsed - 300).coerceAtMost(ONLINE_BUDGET_MS)
        if (remaining < 200) return local

        val online = withContext(Dispatchers.IO) {
            OnlineLookup.lookupBlocking(app, rawNumber, prefs, remaining)
        } ?: return local
        return ScreeningPolicy.decide(input(online))
    }

    private fun isRecentOutgoingOrAnswered(rawNumber: String, e164: String?, now: Long): Boolean {
        val since = now - 24L * 3600 * 1000
        val db = Db.get(applicationContext)
        if (db.hasRecentAnswered(rawNumber, since)) return true
        if (checkSelfPermission(Manifest.permission.READ_CALL_LOG) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return try {
            val candidates = listOfNotNull(rawNumber, e164, PhoneNumberNormalizer.canonicalKey(rawNumber))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (candidates.isEmpty()) return false
            val placeholders = candidates.joinToString(",") { "?" }
            val uri = android.provider.CallLog.Calls.CONTENT_URI
            val sel = "${android.provider.CallLog.Calls.NUMBER} IN ($placeholders) " +
                "AND ${android.provider.CallLog.Calls.TYPE}=? AND ${android.provider.CallLog.Calls.DATE}>=?"
            val args = (candidates + listOf(
                android.provider.CallLog.Calls.OUTGOING_TYPE.toString(),
                since.toString()
            )).toTypedArray()
            contentResolver.query(uri, arrayOf(android.provider.CallLog.Calls._ID), sel, args, null)?.use { c ->
                return c.moveToFirst()
            }
            false
        } catch (_: Throwable) {
            false
        }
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

    private fun allowResponse(): CallResponse = CallResponse.Builder()
        .setDisallowCall(false)
        .setRejectCall(false)
        .setSilenceCall(false)
        .setSkipCallLog(false)
        .setSkipNotification(false)
        .build()

    /** Rifiuto classico oppure modalità silenziosa (squilla senza suono né vibrazione). */
    private fun blockedResponse(prefs: Prefs): CallResponse =
        if (prefs.silenceBlocked) silentResponse() else rejectResponse()

    private fun silentResponse(): CallResponse = CallResponse.Builder()
        .setDisallowCall(false)
        .setRejectCall(false)
        .setSilenceCall(true)
        .setSkipCallLog(false)
        .setSkipNotification(false)
        .build()

    private fun rejectResponse(): CallResponse = CallResponse.Builder()
        .setDisallowCall(true)
        .setRejectCall(true)
        .setSilenceCall(false)
        .setSkipCallLog(false)
        .setSkipNotification(false)
        .build()

    private fun notifyBlocked(number: String, reason: String, contactName: String, prefs: Prefs) {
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
            .setVisibility(
                if (prefs.privacyNotifications) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(displayNumber.hashCode(), n)
    }
}
