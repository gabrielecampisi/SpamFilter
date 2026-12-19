package com.spamfilter.app.data
import com.spamfilter.app.domain.ScheduledProfile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledProfileTest {
    @Test
    fun daytimeWindow() {
        assertFalse(ScheduledProfile.isActive(8 * 60, 9 * 60, 17 * 60))
        assertTrue(ScheduledProfile.isActive(9 * 60, 9 * 60, 17 * 60))
        assertTrue(ScheduledProfile.isActive(16 * 60 + 59, 9 * 60, 17 * 60))
        assertFalse(ScheduledProfile.isActive(17 * 60, 9 * 60, 17 * 60))
    }

    @Test
    fun windowAcrossMidnight() {
        assertTrue(ScheduledProfile.isActive(23 * 60 + 30, 23 * 60, 7 * 60))
        assertTrue(ScheduledProfile.isActive(0, 23 * 60, 7 * 60))
        assertTrue(ScheduledProfile.isActive(6 * 60 + 59, 23 * 60, 7 * 60))
        assertFalse(ScheduledProfile.isActive(7 * 60, 23 * 60, 7 * 60))
        assertFalse(ScheduledProfile.isActive(12 * 60, 23 * 60, 7 * 60))
    }

    @Test
    fun equalStartAndEndIsNeverActive() {
        assertFalse(ScheduledProfile.isActive(12 * 60, 8 * 60, 8 * 60))
    }

    @Test
    fun midnightBorderIsActiveAtStartNotAtEnd() {
        assertTrue(ScheduledProfile.isActive(0, 0, 6 * 60))
        assertFalse(ScheduledProfile.isActive(0, 22 * 60, 0))
    }
}
