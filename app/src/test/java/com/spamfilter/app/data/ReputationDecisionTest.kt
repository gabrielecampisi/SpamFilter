package com.spamfilter.app.data
import com.spamfilter.app.domain.DecisionOutcome
import com.spamfilter.app.domain.ScreeningInput
import com.spamfilter.app.domain.ScreeningPolicy

import com.spamfilter.app.data.reputation.ReputationRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReputationDecisionTest {
    private fun base() = ScreeningInput(
        protectionEnabled = true,
        paused = false,
        monitorOnly = false,
        ignoreContacts = false,
        contactState = ContactState.UNAVAILABLE,
        onlineLabel = "Quietto: spam",
        onlineRisk = ReputationRisk.CONFIRMED_SPAM
    )

    @Test
    fun defaultThresholdBlocksConfirmedSpam() {
        val d = ScreeningPolicy.decide(base())
        assertEquals(DecisionOutcome.BLOCK, d.outcome)
        assertEquals("Quietto: spam", d.reason)
    }

    @Test
    fun riskBelowThresholdIsAllowed() {
        val d = ScreeningPolicy.decide(
            base().copy(onlineRisk = ReputationRisk.SUSPECTED, onlineLabel = "Tellows: punteggio 7")
        )
        assertEquals(DecisionOutcome.ALLOW, d.outcome)
        assertFalse(d.isBlocked)
    }

    @Test
    fun riskBelowThresholdCanBeSilencedWhenEnabled() {
        val d = ScreeningPolicy.decide(
            base().copy(
                onlineRisk = ReputationRisk.SUSPECTED,
                onlineLabel = "Tellows: punteggio 7",
                uncertainSilence = true
            )
        )
        assertEquals(DecisionOutcome.SILENCE, d.outcome)
        assertEquals("Tellows: punteggio 7", d.reason)
    }

    @Test
    fun uncertainSilenceDoesNotOverrideCallbackOrWaiting() {
        val cb = ScreeningPolicy.decide(
            base().copy(
                onlineRisk = ReputationRisk.SUSPECTED,
                uncertainSilence = true,
                callbackProtection = true,
                callbackAllowed = true
            )
        )
        assertEquals(DecisionOutcome.ALLOW, cb.outcome)
        val waiting = ScreeningPolicy.decide(
            base().copy(onlineRisk = ReputationRisk.SUSPECTED, uncertainSilence = true, callWaitingActive = true)
        )
        assertEquals(DecisionOutcome.ALLOW, waiting.outcome)
    }

    @Test
    fun monitorModeAlwaysAllowsWithReason() {
        val d = ScreeningPolicy.decide(
            base().copy(onlineRisk = ReputationRisk.SUSPECTED, uncertainSilence = true, monitorOnly = true)
        )
        assertEquals(DecisionOutcome.ALLOW, d.outcome)
        assertEquals(true, d.reason!!.startsWith("Monitoraggio:"))
    }

    @Test
    fun strictThresholdCanBlockSuspected() {
        val d = ScreeningPolicy.decide(
            base().copy(
                onlineRisk = ReputationRisk.SUSPECTED,
                minRejectRisk = ReputationRisk.SUSPECTED
            )
        )
        assertEquals(DecisionOutcome.BLOCK, d.outcome)
    }

    @Test
    fun unknownRiskNeverBlocks() {
        val d = ScreeningPolicy.decide(
            base().copy(onlineRisk = ReputationRisk.UNKNOWN, onlineLabel = "Sconosciuto")
        )
        assertEquals(DecisionOutcome.ALLOW, d.outcome)
    }
}
