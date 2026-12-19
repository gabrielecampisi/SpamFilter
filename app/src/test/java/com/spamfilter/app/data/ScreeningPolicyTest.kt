package com.spamfilter.app.data
import com.spamfilter.app.domain.DecisionOutcome
import com.spamfilter.app.domain.ScreeningInput
import com.spamfilter.app.domain.Profiles
import com.spamfilter.app.domain.ScreeningPolicy
import com.spamfilter.app.domain.ProtectionProfile
import com.spamfilter.app.domain.CallbackTracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallbackTrackerTest {
    @Test
    fun secondCallWithinWindowIsRepeat() {
        val tracker = CallbackTracker(windowMs = 5 * 60_000L, maxEntries = 200)
        assertFalse(tracker.noteIncoming("+393331234567", 1_000L))
        assertTrue(tracker.noteIncoming("+393331234567", 1_000L + 60_000L))
    }

    @Test
    fun callAfterWindowIsNotRepeat() {
        val tracker = CallbackTracker(windowMs = 5 * 60_000L)
        assertFalse(tracker.noteIncoming("+393331234567", 0L))
        assertFalse(tracker.noteIncoming("+393331234567", 6 * 60_000L))
    }

    @Test
    fun oldEntriesExpire() {
        val tracker = CallbackTracker(windowMs = 5 * 60_000L, maxAgeMs = 60_000L)
        tracker.noteIncoming("+393331234567", 0L)
        tracker.prune(120_000L)
        assertEquals(0, tracker.size())
    }

    @Test
    fun sizeIsBounded() {
        val tracker = CallbackTracker(maxEntries = 2)
        tracker.noteIncoming("+393330000001", 1L)
        tracker.noteIncoming("+393330000002", 2L)
        tracker.noteIncoming("+393330000003", 3L)
        assertTrue(tracker.size() <= 2)
    }
}

class ProtectionProfileTest {
    @Test
    fun profilesAreDeterministic() {
        val recommended = Profiles.values(ProtectionProfile.RECOMMENDED)!!
        assertTrue(recommended.protectionEnabled)
        assertFalse(recommended.monitorOnly)
        assertFalse(recommended.blockForeign)
        assertTrue(recommended.ignoreContacts)

        val strict = Profiles.values(ProtectionProfile.STRICT)!!
        assertTrue(strict.blockForeign)
        assertTrue(strict.blockUnverified)
        assertFalse(strict.silenceBlocked)
        assertTrue(strict.protectionEnabled)

        val contacts = Profiles.values(ProtectionProfile.CONTACTS)!!
        assertTrue(contacts.blockNonContacts)
        assertFalse(contacts.blockForeign)
        assertTrue(contacts.ignoreContacts)

        val monitor = Profiles.values(ProtectionProfile.MONITOR)!!
        assertTrue(monitor.monitorOnly)
        assertTrue(monitor.protectionEnabled)
        assertFalse(monitor.blockNonContacts)
        assertFalse(monitor.blockForeign)

        val off = Profiles.values(ProtectionProfile.OFF)!!
        assertFalse(off.protectionEnabled)
        assertFalse(off.blockNonContacts)
        assertFalse(off.blockForeign)
        assertFalse(off.callbackProtection)
        assertFalse(off.quietHoursEnabled)

        assertNull(Profiles.values(ProtectionProfile.CUSTOM))
    }

    @Test
    fun profileIdsMapCorrectly() {
        assertEquals(ProtectionProfile.STRICT, ProtectionProfile.fromId("strict"))
        assertEquals(ProtectionProfile.CUSTOM, ProtectionProfile.fromId("personalizzato"))
        assertEquals(ProtectionProfile.RECOMMENDED, ProtectionProfile.fromId("sconosciuto"))
        assertEquals("personalizzato", ProtectionProfile.CUSTOM.id)
    }
}

class ScreeningPolicyTest {
    private fun base() = ScreeningInput(
        protectionEnabled = true,
        paused = false,
        monitorOnly = false,
        ignoreContacts = false,
        contactState = ContactState.NOT_FOUND
    )

    @Test
    fun disabledOrPausedAlwaysAllow() {
        assertEquals(DecisionOutcome.ALLOW, ScreeningPolicy.decide(base().copy(protectionEnabled = false)).outcome)
        val paused = ScreeningPolicy.decide(base().copy(paused = true, blackReason = "Lista nera"))
        assertEquals(DecisionOutcome.ALLOW, paused.outcome)
        assertEquals("Protezione in pausa", paused.reason)
    }

    @Test
    fun blacklistBlocksEvenWithCallbackOrCallWaiting() {
        val black = base().copy(
            blackReason = "Lista nera",
            callbackProtection = true,
            callbackAllowed = true,
            callWaitingActive = true
        )
        val d = ScreeningPolicy.decide(black)
        assertEquals(DecisionOutcome.BLOCK, d.outcome)
        assertEquals("Lista nera", d.reason)
    }

    @Test
    fun whitelistOverridesBlacklistAndContacts() {
        val white = base().copy(whiteMatched = true, blackReason = "Lista nera")
        assertEquals(DecisionOutcome.ALLOW, ScreeningPolicy.decide(white).outcome)
    }

    @Test
    fun confirmedSpamBlocksBeforeCallbackAndCallWaiting() {
        val spam = base().copy(
            spamLabel = "Spam noto",
            callbackProtection = true,
            callbackAllowed = true,
            callWaitingActive = true
        )
        val d = ScreeningPolicy.decide(spam)
        assertEquals(DecisionOutcome.BLOCK, d.outcome)
        assertTrue(d.reason!!.contains("Database spam"))
    }

    @Test
    fun callbackAllowsUnknownButNotBlacklisted() {
        val callback = base().copy(callbackProtection = true, callbackAllowed = true)
        val d = ScreeningPolicy.decide(callback)
        assertEquals(DecisionOutcome.ALLOW, d.outcome)
        assertEquals("Protezione callback", d.reason)
    }

    @Test
    fun callWaitingAllowsUnknownHeuristics() {
        val waiting = base().copy(
            callWaitingActive = true,
            blockForeign = true,
            isForeign = true,
            blockNonContacts = true,
            blockUnverified = true,
            verificationStatus = 2,
            quietHoursEnabled = true,
            inQuietHours = true
        )
        val d = ScreeningPolicy.decide(waiting)
        assertEquals(DecisionOutcome.ALLOW, d.outcome)
        assertEquals("Chiamata attesa", d.reason)
    }

    @Test
    fun callWaitingDoesNotBypassSpam() {
        val waiting = base().copy(callWaitingActive = true, spamLabel = "Spam")
        assertEquals(DecisionOutcome.BLOCK, ScreeningPolicy.decide(waiting).outcome)
    }

    @Test
    fun quietHoursBlocksUnknownLast() {
        val d = ScreeningPolicy.decide(base().copy(quietHoursEnabled = true, inQuietHours = true))
        assertEquals(DecisionOutcome.BLOCK, d.outcome)
        assertEquals("Ore di quiete", d.reason)
    }

    @Test
    fun missingContactPermissionSuspendsContactRules() {
        val noPermission = base().copy(
            contactState = ContactState.UNAVAILABLE,
            blockNonContacts = true,
            blockForeign = true,
            isForeign = true,
            quietHoursEnabled = true,
            inQuietHours = true
        )
        val d = ScreeningPolicy.decide(noPermission)
        assertEquals(DecisionOutcome.ALLOW, d.outcome)
        assertNull(d.reason)
    }

    @Test
    fun knownContactIsAllowedWhenIgnoreContactsIsOnButBlacklistWins() {
        val contact = base().copy(contactState = ContactState.KNOWN, ignoreContacts = true)
        assertEquals(DecisionOutcome.ALLOW, ScreeningPolicy.decide(contact).outcome)

        val contactBlack = contact.copy(blackReason = "Lista nera")
        assertEquals(DecisionOutcome.BLOCK, ScreeningPolicy.decide(contactBlack).outcome)
    }

    @Test
    fun monitorOnlyAlwaysAllowsButRecordsReason() {
        val d = ScreeningPolicy.decide(
            base().copy(monitorOnly = true, blackReason = "Lista nera", silenceBlocked = true)
        )
        assertEquals(DecisionOutcome.ALLOW, d.outcome)
        assertNotNull(d.reason)
        assertTrue(d.reason!!.startsWith("Monitoraggio"))
    }

    @Test
    fun silenceUsesSilenceOutcome() {
        val d = ScreeningPolicy.decide(base().copy(blackReason = "Lista nera", silenceBlocked = true))
        assertEquals(DecisionOutcome.SILENCE, d.outcome)
        assertEquals("silenced", d.logOutcome)
    }
}
