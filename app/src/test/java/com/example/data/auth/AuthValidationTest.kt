package com.example.data.auth

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthValidationTest {

    private fun utcDay(year: Int, month: Int, day: Int): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day)
        }

    @Test
    fun emailValidation() {
        assertTrue(AuthValidation.isValidEmail("bibek@example.com"))
        assertTrue(AuthValidation.isValidEmail("  a.b+c@mail.co.in "))
        assertFalse(AuthValidation.isValidEmail("bibek@"))
        assertFalse(AuthValidation.isValidEmail("bibek.example.com"))
        assertNotNull(AuthValidation.emailError(""))
        assertNull(AuthValidation.emailError("me@bbiso.app"))
    }

    @Test
    fun passwordStrengthAndRules() {
        assertEquals(AuthValidation.PasswordStrength.EMPTY, AuthValidation.passwordStrength(""))
        assertEquals(AuthValidation.PasswordStrength.WEAK, AuthValidation.passwordStrength("abc1"))
        assertEquals(AuthValidation.PasswordStrength.STRONG, AuthValidation.passwordStrength("Bbiso#Secure2026"))
        assertNotNull(AuthValidation.newPasswordError("short1"))
        assertNotNull(AuthValidation.newPasswordError("onlyletters"))
        assertNull(AuthValidation.newPasswordError("letters123"))
        assertNotNull(AuthValidation.confirmPasswordError("letters123", "letters124"))
        assertNull(AuthValidation.confirmPasswordError("letters123", "letters123"))
    }

    @Test
    fun handleRules() {
        assertEquals("bibek_gc", AuthValidation.normalizeHandle(" @Bibek_GC "))
        assertNull(AuthValidation.handleError("bibek.gc"))
        assertNotNull(AuthValidation.handleError("ab"))
        assertNotNull(AuthValidation.handleError("bad name"))
        assertNotNull(AuthValidation.handleError(".bibek"))
        assertNotNull(AuthValidation.handleError("bibek."))
        assertNotNull(AuthValidation.handleError("bi..bek"))
        assertNotNull(AuthValidation.handleError("a".repeat(31)))
    }

    @Test
    fun handleSuggestionsAreAllValid() {
        assertEquals("bibek_gc", AuthValidation.handleFromText("Bibek GC"))
        assertEquals("bibekgc07", AuthValidation.handleFromText("bibekgc07@gmail.com"))
        val suggestions = AuthValidation.handleSuggestions("Bibek GC", seed = 42)
        assertTrue(suggestions.isNotEmpty())
        suggestions.forEach { assertNull("$it should be valid", AuthValidation.handleError(it)) }
    }

    @Test
    fun birthdayAndAge() {
        val today = utcDay(2026, 11, 29)
        assertEquals("2000-01-15", AuthValidation.formatDob(utcDay(2000, 1, 15).timeInMillis))
        assertEquals(26, AuthValidation.ageInYears("2000-01-15", today))
        assertEquals(12, AuthValidation.ageInYears("2013-11-30", today))
        assertEquals(13, AuthValidation.ageInYears("2013-11-29", today))
        assertNotNull(AuthValidation.dobError("2013-11-30", today))
        assertNull(AuthValidation.dobError("2013-11-29", today))
        assertNotNull(AuthValidation.dobError("not-a-date", today))
        assertNotNull(AuthValidation.dobError("", today))
    }

    @Test
    fun bioLimit() {
        assertNull(AuthValidation.bioError("a".repeat(150)))
        assertNotNull(AuthValidation.bioError("a".repeat(151)))
    }
}
