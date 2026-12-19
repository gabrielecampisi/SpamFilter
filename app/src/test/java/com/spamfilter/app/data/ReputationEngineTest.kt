package com.spamfilter.app.data

import com.spamfilter.app.data.reputation.ProviderErrorKind
import com.spamfilter.app.data.reputation.ProviderEvidence
import com.spamfilter.app.data.reputation.ProviderState
import com.spamfilter.app.data.reputation.ReputationCategory
import com.spamfilter.app.data.reputation.ReputationEngine
import com.spamfilter.app.data.reputation.ReputationRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReputationEngineTest {
    private val now = 1_000_000L

    private fun ev(
        state: ProviderState,
        reports: Int? = null,
        official: Boolean = false,
        label: String? = null,
        expired: Boolean = false,
        confidence: Float = 0.7f,
        expiresAt: Long = now + 10_000
    ) = ProviderEvidence(
        sourceId = "s",
        sourceName = "S",
        state = state,
        label = label,
        reports = reports,
        confidence = confidence,
        official = official,
        expired = expired,
        timestamp = now,
        expiresAt = expiresAt
    )

    @Test
    fun noEvidenceIsUnknown() {
        val r = ReputationEngine.combine("+393331234567", emptyList(), now)
        assertEquals(ReputationRisk.UNKNOWN, r.risk)
        assertEquals(ReputationCategory.UNKNOWN_NUMBER, r.category)
        assertFalse(r.isSpam)
        assertEquals(0, ReputationEngine.score(emptyList()))
    }

    @Test
    fun confirmedSpamFromOfficialSourceIsConfirmed() {
        val r = ReputationEngine.combine(
            "+393331234567",
            listOf(ev(ProviderState.CONFIRMED_SPAM, reports = 5, official = true, label = "Quietto: spam")),
            now
        )
        assertEquals(ReputationRisk.CONFIRMED_SPAM, r.risk)
        assertEquals(ReputationCategory.CONFIRMED_SPAM, r.category)
        assertTrue(r.isSpam)
        assertTrue(r.primaryReason!!.contains("Quietto"))
    }

    @Test
    fun singleReportIsSuspectedNotConfirmed() {
        val r = ReputationEngine.combine(
            "+393331234567",
            listOf(ev(ProviderState.SUSPECTED, reports = 1, label = "Tellows: punteggio 7")),
            now
        )
        assertEquals(ReputationRisk.SUSPECTED, r.risk)
        assertEquals(ReputationCategory.SUSPECTED, r.category)
        assertFalse(r.isSpam)
        assertEquals(ReputationEngine.WEIGHT_SINGLE, ReputationEngine.score(listOf(
            ev(ProviderState.SUSPECTED, reports = 1)
        )))
    }

    @Test
    fun multipleIndependentSourcesAddWeight() {
        val list = listOf(
            ev(ProviderState.CONFIRMED_SPAM, label = "A", confidence = 0.8f),
            ev(ProviderState.CONFIRMED_SPAM, label = "B", confidence = 0.8f)
        )
        val score = ReputationEngine.score(list)
        assertTrue(score >= 90)
        val r = ReputationEngine.combine("+393331234567", list, now)
        assertEquals(ReputationRisk.CONFIRMED_SPAM, r.risk)
    }

    @Test
    fun expiredEvidenceLosesWeight() {
        val expired = ev(ProviderState.CONFIRMED_SPAM, expired = true)
        assertEquals(ReputationEngine.WEIGHT_EXPIRED, ReputationEngine.score(listOf(expired)))
        val past = ev(ProviderState.CONFIRMED_SPAM, expiresAt = now - 1)
        val r = ReputationEngine.combine("+393331234567", listOf(past), now)
        assertFalse(r.isSpam)
        assertTrue(r.sources.first().expired)
    }

    @Test
    fun noReportsIsNotSafeAndNotSpam() {
        val r = ReputationEngine.combine(
            "+393331234567",
            listOf(ev(ProviderState.NO_REPORTS, confidence = 0.6f)),
            now
        )
        assertEquals(ReputationCategory.NO_REPORTS, r.category)
        assertEquals(ReputationRisk.UNKNOWN, r.risk)
        assertFalse(r.isSpam)
    }

    @Test
    fun timeoutAndErrorAreIncompleteNotNegative() {
        val timeout = ev(ProviderState.TIMEOUT, label = null, expiresAt = now)
        val error = ev(ProviderState.ERROR, label = null)
        val r = ReputationEngine.combine("+393331234567", listOf(timeout, error), now)
        assertTrue(r.incomplete)
        assertEquals(ReputationCategory.TIMEOUT, r.category)
        assertFalse(r.isSpam)
        // Un timeout non può diventare "nessuna segnalazione".
        assertFalse(r.category == ReputationCategory.NO_REPORTS)
    }

    @Test
    fun authErrorIsServiceError() {
        val auth = ProviderEvidence(
            sourceId = "ipqs", sourceName = "IPQS", state = ProviderState.ERROR,
            error = ProviderErrorKind.AUTH, confidence = 0f, timestamp = now, expiresAt = now + 10
        )
        val r = ReputationEngine.combine("+393331234567", listOf(auth), now)
        assertTrue(r.incomplete)
        assertFalse(r.isSpam)
    }

    @Test
    fun cacheSignatureChangesWithProviders() {
        assertEquals("a,b", ReputationEngine.cacheSignature(listOf("a", "b")))
        assertTrue(
            ReputationEngine.cacheSignature(listOf("a", "b")) !=
                ReputationEngine.cacheSignature(listOf("a"))
        )
    }
}
