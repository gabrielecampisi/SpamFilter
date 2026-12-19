package com.spamfilter.app.domain
import com.spamfilter.app.data.ContactState

enum class DecisionOutcome { ALLOW, BLOCK, SILENCE }

data class ScreeningInput(
    val protectionEnabled: Boolean,
    val paused: Boolean,
    val monitorOnly: Boolean,
    val ignoreContacts: Boolean,
    val contactState: ContactState,
    val contactName: String? = null,
    val whiteMatched: Boolean = false,
    val blackReason: String? = null,
    val spamLabel: String? = null,
    val onlineLabel: String? = null,
    val onlineRisk: com.spamfilter.app.data.reputation.ReputationRisk =
        com.spamfilter.app.data.reputation.ReputationRisk.UNKNOWN,
    val minRejectRisk: com.spamfilter.app.data.reputation.ReputationRisk =
        com.spamfilter.app.data.reputation.ReputationRisk.PROBABLE_SPAM,
    val uncertainSilence: Boolean = false,
    val callbackProtection: Boolean = false,
    val callbackAllowed: Boolean = false,
    val callWaitingActive: Boolean = false,
    val blockUnverified: Boolean = false,
    val verificationStatus: Int? = null,
    val blockForeign: Boolean = false,
    val isForeign: Boolean = false,
    val blockNonContacts: Boolean = false,
    val quietHoursEnabled: Boolean = false,
    val inQuietHours: Boolean = false,
    val silenceBlocked: Boolean = false,
    val greylistEnabled: Boolean = false,
    val recentGreylist: Boolean = false
)

data class ScreeningDecision(
    val outcome: DecisionOutcome,
    val reason: String?,
    val monitorReason: String? = null,
    val contactName: String? = null,
    val isContact: Boolean = false,
    val contactState: ContactState = ContactState.UNAVAILABLE
) {
    val isBlocked: Boolean get() = outcome != DecisionOutcome.ALLOW
    val logOutcome: String
        get() = when (outcome) {
            DecisionOutcome.BLOCK -> "blocked"
            DecisionOutcome.SILENCE -> "silenced"
            DecisionOutcome.ALLOW -> "allowed"
        }
}

object VerificationPolicy {
    // Valori ufficiali Call.Details, ripetuti qui per i test JVM.
    const val NOT_VERIFIED = 0
    const val PASSED = 1
    const val FAILED = 2

    fun isFailed(status: Int?): Boolean = status == FAILED
    fun isPassed(status: Int?): Boolean = status == PASSED
    fun isNotVerified(status: Int?): Boolean = status == null || status == NOT_VERIFIED
}

/**
 * Precedenza esplicita:
 * 1. Protezione disattivata o in pausa.
 * 2. Eccezioni personali e contatti (se configurati).
 * 3. Liste personali (lista bianca, lista nera).
 * 4. Spam ad alta affidabilità (database locale / online confermato).
 * 5. Chiamata attesa.
 * 6. Protezione callback.
 * 7. Regole euristiche (STIR/SHAKEN, estero, non in rubrica).
 * 8. Ore di quiete.
 * Il monitoraggio registra il motivo ma consente sempre la chiamata.
 * Se il permesso contatti manca, le regole dipendenti dai contatti sono sospese.
 */
object ScreeningPolicy {
    fun decide(input: ScreeningInput): ScreeningDecision {
        val contactKnown = input.contactState == ContactState.KNOWN
        if (!input.protectionEnabled) {
            return allow("Protezione disattivata", input)
        }
        if (input.paused) {
            return allow("Protezione in pausa", input)
        }
        if (input.whiteMatched) {
            return allow("Lista bianca", input)
        }

        val risk = input.onlineRisk
        val onlineMeetsThreshold = !input.onlineLabel.isNullOrBlank() &&
            risk.order >= input.minRejectRisk.order &&
            risk.order >= com.spamfilter.app.data.reputation.ReputationRisk.SUSPECTED.order

        var reason: String? = null
        if (!input.blackReason.isNullOrBlank()) {
            reason = input.blackReason
        } else if (contactKnown && input.ignoreContacts) {
            return allow("Contatto in rubrica", input)
        } else if (!input.spamLabel.isNullOrBlank()) {
            reason = "Database spam: ${input.spamLabel.take(60)}"
        } else if (onlineMeetsThreshold) {
            reason = input.onlineLabel
        } else if (input.callWaitingActive) {
            return allow("Chiamata attesa", input)
        } else if (input.callbackProtection && input.callbackAllowed) {
            return allow("Protezione callback", input)
        } else if (input.contactState != ContactState.UNAVAILABLE) {
            if (input.blockUnverified && VerificationPolicy.isFailed(input.verificationStatus)) {
                reason = "Verifica chiamante fallita (STIR/SHAKEN)"
            } else if (input.blockForeign && input.isForeign) {
                reason = "Chiamata dall'estero"
            } else if (input.blockNonContacts && !contactKnown) {
                reason = "Numero non in rubrica"
            } else if (input.quietHoursEnabled && input.inQuietHours && !contactKnown) {
                reason = "Ore di quiete"
            }
        }

        // Casi incerti: sotto la soglia scelta, ma almeno sospetti, possono essere silenziati.
        val greyCandidate = reason == null && input.greylistEnabled && input.contactState == ContactState.NOT_FOUND &&
            !input.onlineLabel.isNullOrBlank() && risk.order >= com.spamfilter.app.data.reputation.ReputationRisk.SUSPECTED.order &&
            risk.order < input.minRejectRisk.order
        val uncertain = reason == null && input.uncertainSilence &&
            !input.onlineLabel.isNullOrBlank() &&
            risk.order >= com.spamfilter.app.data.reputation.ReputationRisk.SUSPECTED.order &&
            risk.order < input.minRejectRisk.order

        if (reason == null && !uncertain && !greyCandidate) {
            return allow(null, input)
        }

        if (input.monitorOnly) {
            val why = reason ?: input.onlineLabel ?: "Numero sospetto"
            return ScreeningDecision(
                outcome = DecisionOutcome.ALLOW,
                reason = "Monitoraggio: $why",
                monitorReason = why,
                contactName = input.contactName,
                isContact = contactKnown,
                contactState = input.contactState
            )
        }

        val outcome = if (input.silenceBlocked || (if (greyCandidate) !input.recentGreylist else uncertain)) DecisionOutcome.SILENCE else DecisionOutcome.BLOCK
        return ScreeningDecision(
            outcome = outcome,
            reason = reason ?: (if (greyCandidate) { if (input.recentGreylist) "Greylist: sospetto ripetuto" else "Greylist: sospetto" } else input.onlineLabel ?: "Numero sospetto"),
            contactName = input.contactName,
            isContact = contactKnown,
            contactState = input.contactState
        )
    }

    private fun allow(reason: String?, input: ScreeningInput): ScreeningDecision =
        ScreeningDecision(
            outcome = DecisionOutcome.ALLOW,
            reason = reason,
            contactName = input.contactName,
            isContact = input.contactState == ContactState.KNOWN,
            contactState = input.contactState
        )
}
