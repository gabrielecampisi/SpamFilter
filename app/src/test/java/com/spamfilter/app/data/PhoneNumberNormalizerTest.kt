package com.spamfilter.app.data
import com.spamfilter.app.domain.NumberKind
import com.spamfilter.app.domain.PhoneNumberNormalizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberNormalizerTest {
    @Test
    fun italianMobileWithPlus() {
        val n = PhoneNumberNormalizer.normalize("+39 333 123 4567")
        assertEquals("+393331234567", n.e164)
        assertEquals(NumberKind.E164, n.kind)
    }

    @Test
    fun italianMobileWithoutPrefix() {
        assertEquals("+393331234567", PhoneNumberNormalizer.toE164("3331234567"))
    }

    @Test
    fun italianMobileWith0039() {
        assertEquals("+393331234567", PhoneNumberNormalizer.toE164("0039 333 123 4567"))
    }

    @Test
    fun landlineKeepsLeadingZero() {
        val withPlus = PhoneNumberNormalizer.normalize("+39 02 12345678")
        val with0039 = PhoneNumberNormalizer.normalize("0039 02 12345678")
        val national = PhoneNumberNormalizer.normalize("02 12345678")
        assertEquals("+390212345678", withPlus.e164)
        assertEquals("+390212345678", with0039.e164)
        assertEquals("+390212345678", national.e164)
        assertEquals("0212345678", national.national)
    }

    @Test
    fun formattingCharactersAreIgnored() {
        assertEquals("+393331234567", PhoneNumberNormalizer.toE164("(333) 123-4567"))
        assertEquals("+390212345678", PhoneNumberNormalizer.toE164("02.1234.5678"))
    }

    @Test
    fun internationalNumbers() {
        assertEquals("+33123456789", PhoneNumberNormalizer.toE164("+33 1 23 45 67 89"))
        assertEquals("+33123456789", PhoneNumberNormalizer.toE164("0033 1 23 45 67 89"))
        assertEquals("+14155552671", PhoneNumberNormalizer.toE164("+1 (415) 555-2671"))
    }

    @Test
    fun sameLastNineDigitsDoNotCollide() {
        val italian = PhoneNumberNormalizer.canonicalKey("+39 333 123 4567")
        val other = PhoneNumberNormalizer.canonicalKey("+33 3 33 12 34 567")
        assertNotEquals(italian, other)
        assertNotEquals(PhoneNumberNormalizer.canonicalKey("+390212345678"), PhoneNumberNormalizer.canonicalKey("+120212345678"))
    }

    @Test
    fun shortNumbersAreSeparate() {
        val n = PhoneNumberNormalizer.normalize("112")
        assertEquals(NumberKind.SHORT, n.kind)
        assertEquals("short:112", n.key)
        assertNull(n.e164)
    }

    @Test
    fun alphanumericSendersAreSeparate() {
        val n = PhoneNumberNormalizer.normalize("PosteInfo")
        assertEquals(NumberKind.ALPHANUMERIC, n.kind)
        assertEquals("alpha:POSTEINFO", n.key)
        assertTrue(PhoneNumberNormalizer.toE164("PosteInfo") == null)
    }

    @Test
    fun invalidNumbersAreRejected() {
        assertEquals(NumberKind.INVALID, PhoneNumberNormalizer.normalize("1234567").kind)
        assertEquals(NumberKind.INVALID, PhoneNumberNormalizer.normalize("abc!@#").kind)
        assertEquals(NumberKind.INVALID, PhoneNumberNormalizer.normalize("+0123456789").kind)
        assertEquals(NumberKind.EMPTY, PhoneNumberNormalizer.normalize("   ").kind)
    }

    @Test
    fun wildcardsAndMalformedNumbersAreNotExactNumbers() {
        assertNull(PhoneNumberNormalizer.toE164("+393331234567*"))
        assertNull(PhoneNumberNormalizer.toE164("+393331234567#"))
        assertNull(PhoneNumberNormalizer.toE164("++393331234567"))
    }

    @Test
    fun legacyKeyIsExplicitOnly() {
        assertEquals("333123456", PhoneNumberNormalizer.legacyNineDigitKey("+39 333 123 456"))
        assertNull(PhoneNumberNormalizer.legacyNineDigitKey("112"))
    }
}
