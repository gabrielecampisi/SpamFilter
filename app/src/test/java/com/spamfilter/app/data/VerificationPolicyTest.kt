package com.spamfilter.app.data
import com.spamfilter.app.domain.ScreeningInput
import com.spamfilter.app.domain.VerificationPolicy
import com.spamfilter.app.domain.ScreeningPolicy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationPolicyTest {
    @Test
    fun failedStatusIsTwo() {
        assertTrue(VerificationPolicy.isFailed(2))
        assertFalse(VerificationPolicy.isFailed(1))
        assertFalse(VerificationPolicy.isFailed(0))
        assertFalse(VerificationPolicy.isFailed(null))
    }

    @Test
    fun passedStatusIsOneAndNeverFailed() {
        assertTrue(VerificationPolicy.isPassed(1))
        assertFalse(VerificationPolicy.isFailed(VerificationPolicy.PASSED))
    }

    @Test
    fun notVerifiedIsZeroOrUnavailable() {
        assertTrue(VerificationPolicy.isNotVerified(0))
        assertTrue(VerificationPolicy.isNotVerified(null))
        assertFalse(VerificationPolicy.isNotVerified(1))
        assertFalse(VerificationPolicy.isNotVerified(2))
    }

    @Test
    fun onlyFailedStatusBlocksWhenUnverifiedBlockingIsOn() {
        val base = ScreeningInput(
            protectionEnabled = true,
            paused = false,
            monitorOnly = false,
            ignoreContacts = false,
            contactState = ContactState.NOT_FOUND,
            blockUnverified = true
        )
        assertTrue(ScreeningPolicy.decide(base.copy(verificationStatus = 2)).isBlocked)
        assertFalse(ScreeningPolicy.decide(base.copy(verificationStatus = 1)).isBlocked)
        assertFalse(ScreeningPolicy.decide(base.copy(verificationStatus = 0)).isBlocked)
        assertFalse(ScreeningPolicy.decide(base.copy(verificationStatus = null)).isBlocked)
    }
}
