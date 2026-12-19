package com.spamfilter.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {
    @Test
    fun exactRuleMatchesNormalizedNumber() {
        assertTrue(Rules.matches("+39 333 123 4567", "3331234567", true))
        assertTrue(Rules.matches("3331234567", "+393331234567", true))
        assertTrue(Rules.matches("+390212345678", "0212345678", true))
        assertFalse(Rules.matches("+393331234567", "+393331234568", true))
    }

    @Test
    fun noArbitraryLastNineDigitMatch() {
        assertFalse(Rules.matches("333123456", "+393331234567", true))
        assertFalse(Rules.matches("+33123456789", "+393331234567", true))
    }

    @Test
    fun wildcardAndSingleDigitRules() {
        assertTrue(Rules.matches("+39333*", "+393331234567", true))
        assertFalse(Rules.matches("+39333*", "+393441234567", true))
        assertTrue(Rules.matches("+39333#######", "+393331234567", true))
        assertFalse(Rules.matches("+39333#######", "+39333123456", true))
        assertFalse(Rules.matches("+39333*", "+393331234567", false))
    }

    @Test
    fun prefixRule() {
        assertTrue(Rules.matches("prefix:39333", "+393331234567", true))
        assertFalse(Rules.matches("prefix:39333", "+393441234567", true))
    }

    @Test
    fun rangeRule() {
        assertTrue(Rules.matches("3900000000-3909999999", "3901234567", true))
        assertFalse(Rules.matches("3900000000-3909999999", "3911234567", true))
        assertFalse(Rules.matches("3910000000-3900000000", "3901234567", true))
    }

    @Test
    fun validRegexRule() {
        assertTrue(Rules.matches("regex:^3933.*$", "+393331234567", true))
        assertFalse(Rules.matches("regex:^3933.*$", "+393441234567", true))
    }

    @Test
    fun invalidRegexDoesNotBecomeNumericRule() {
        val check = RuleEngine.validate(RuleType.REGEX, "regex:[", true)
        assertFalse(check.valid)
        assertNull(check.storedPattern)
        assertFalse(Rules.matches("regex:[", "3331234567", true))
        assertFalse(Rules.matches("regex:", "3331234567", true))
    }

    @Test
    fun dangerousRegexIsRejected() {
        assertTrue(RuleEngine.isUnsafeRegex("(.*)+"))
        assertTrue(RuleEngine.isUnsafeRegex("([0-9]+)*"))
        assertFalse(RuleEngine.validate(RuleType.REGEX, "regex:(.*)+", true).valid)
        assertTrue(RuleEngine.validate(RuleType.REGEX, "regex:^39\\d{9}$", true).valid)
        assertTrue(RuleEngine.validate(RuleType.REGEX, "regex:^3933.*$", true).valid)
    }

    @Test
    fun validationProducesStoredPatterns() {
        assertEquals("+393331234567", RuleEngine.validate(RuleType.EXACT, "333 123 4567").storedPattern)
        assertEquals("prefix:39333", RuleEngine.validate(RuleType.PREFIX, "+39 333").storedPattern)
        assertEquals("+39333*", RuleEngine.validate(RuleType.WILDCARD, "+39 333*").storedPattern)
        assertEquals("3900000000-3909999999", RuleEngine.validate(RuleType.RANGE, "3900000000-3909999999").storedPattern)
        assertEquals("regex:^3933.*$", RuleEngine.validate(RuleType.REGEX, "regex:^3933.*$").storedPattern)
    }

    @Test
    fun invalidAndGenericRules() {
        assertFalse(RuleEngine.validate(RuleType.EXACT, "").valid)
        assertFalse(RuleEngine.validate(RuleType.EXACT, "1234567").valid)
        assertFalse(RuleEngine.validate(RuleType.WILDCARD, "+39333*", wildcardsEnabled = false).valid)
        assertFalse(RuleEngine.validate(RuleType.REGEX, "regex:[", true).valid)
        assertNotNull(RuleEngine.validate(RuleType.WILDCARD, "*", true).warning)
        assertNotNull(RuleEngine.validate(RuleType.PREFIX, "+393", true).warning)
    }

    @Test
    fun conflictDetectionBetweenLists() {
        val white = listOf(RuleEntry(1, "+393331234567", "OK"))
        assertNotNull(Rules.findConflict("3331234567", white, true))
        assertNotNull(Rules.findConflict("+39333*", white, true))
        assertNull(Rules.findConflict("+393441234567", white, true))
    }
}
