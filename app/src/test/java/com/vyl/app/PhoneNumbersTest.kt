package com.vyl.app

import com.vyl.app.core.PhoneNumbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumbersTest {

    @Test
    fun digitsStripsFormatting() {
        assertEquals("15550109999", PhoneNumbers.digits("+1 (555) 010-9999"))
        assertEquals("", PhoneNumbers.digits("no digits here"))
    }

    @Test
    fun shortDigitsKeepsTheLastTen() {
        assertEquals("5550109999", PhoneNumbers.shortDigits("+1 555 010 9999"))
        assertEquals("123456", PhoneNumbers.shortDigits("123456"))
    }

    @Test
    fun sameNumberMatchesDifferentWrittenForms() {
        assertTrue(PhoneNumbers.sameNumber("+1 (555) 010-9999", "15550109999"))
        assertTrue(PhoneNumbers.sameNumber("555 010 9999", "+15550109999"))
        assertFalse(PhoneNumbers.sameNumber("+1 555 010 9999", "+1 555 010 1111"))
        assertFalse(PhoneNumbers.sameNumber("", "123"))
    }

    @Test
    fun hashesMatchAcrossFormatsButNotAcrossNumbers() {
        val salt = PhoneNumbers.newSalt()
        val a = PhoneNumbers.fullHash(salt, "+1 (555) 010-9999")
        val b = PhoneNumbers.fullHash(salt, "15550109999")
        val c = PhoneNumbers.fullHash(salt, "+1 555 010 1111")
        assertEquals(a, b)
        assertFalse(a == c)
        assertEquals(PhoneNumbers.shortHash(salt, "+1 555 010 9999"), PhoneNumbers.shortHash(salt, "5550109999"))
    }

    @Test
    fun saltChangesTheHash() {
        val number = "+44 7700 900123"
        val h1 = PhoneNumbers.fullHash(PhoneNumbers.newSalt(), number)
        val h2 = PhoneNumbers.fullHash(PhoneNumbers.newSalt(), number)
        assertFalse(h1 == h2)
    }
}
