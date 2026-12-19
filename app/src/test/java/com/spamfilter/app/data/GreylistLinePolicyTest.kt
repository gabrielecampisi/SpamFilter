package com.spamfilter.app.data

import com.spamfilter.app.data.reputation.ReputationRisk
import com.spamfilter.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class GreylistLinePolicyTest {
    private val input = ScreeningInput(true, false, false, true, ContactState.NOT_FOUND,
        onlineLabel = "Segnalazione sospetta", onlineRisk = ReputationRisk.SUSPECTED, greylistEnabled = true)
    @Test fun greylistSilencesFirstAndBlocksRepeat() {
        assertEquals(DecisionOutcome.SILENCE, ScreeningPolicy.decide(input).outcome)
        assertEquals(DecisionOutcome.BLOCK, ScreeningPolicy.decide(input.copy(recentGreylist = true)).outcome)
    }
    @Test fun greylistDoesNotBlockWithoutCurrentEvidence() {
        assertEquals(DecisionOutcome.ALLOW, ScreeningPolicy.decide(input.copy(onlineRisk = ReputationRisk.UNKNOWN, recentGreylist = true)).outcome)
    }
    @Test fun confirmedSpamAndPersonalRulesKeepPriority() {
        assertEquals(DecisionOutcome.BLOCK, ScreeningPolicy.decide(input.copy(spamLabel = "Spam")).outcome)
        assertEquals(DecisionOutcome.BLOCK, ScreeningPolicy.decide(input.copy(blackReason = "Lista nera")).outcome)
        assertEquals(DecisionOutcome.ALLOW, ScreeningPolicy.decide(input.copy(whiteMatched = true)).outcome)
        assertEquals(DecisionOutcome.ALLOW, ScreeningPolicy.decide(input.copy(monitorOnly = true)).outcome)
    }
    @Test fun globalRulesAreNeverWeakenedByLineOptions() {
        for (mode in listOf("global", "strict", "contacts", "unknown"))
            assertTrue(LineProtection.restrict(true, mode, "foreign"))
        assertTrue(LineProtection.restrict(false, "strict", "foreign"))
        assertTrue(LineProtection.restrict(false, "contacts", "noncontacts"))
        assertFalse(LineProtection.restrict(false, "global", "private"))
    }
    @Test fun lineHashSeparatesAccountsAndComponents() {
        val key = LineProtection.key("component", "sim1")
        assertEquals(64, key.length)
        assertEquals(key, LineProtection.key("component", "sim1"))
        assertNotEquals(key, LineProtection.key("component", "sim2"))
        assertNotEquals(key, LineProtection.key("other", "sim1"))
    }
}
