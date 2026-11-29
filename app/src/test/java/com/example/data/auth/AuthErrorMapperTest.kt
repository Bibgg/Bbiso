package com.example.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AuthErrorMapperTest {

    @Test
    fun knownCodesGetFriendlyMessages() {
        assertEquals("Email or password is incorrect", AuthErrorMapper.messageForAuthErrorCode("ERROR_WRONG_PASSWORD"))
        assertEquals("Email or password is incorrect", AuthErrorMapper.messageForAuthErrorCode("ERROR_INVALID_LOGIN_CREDENTIALS"))
        assertEquals(
            "An account already exists with this email. Try logging in.",
            AuthErrorMapper.messageForAuthErrorCode("ERROR_EMAIL_ALREADY_IN_USE")
        )
    }

    @Test
    fun unknownCodeFallsBackToGenericMessage() {
        val generic = AuthErrorMapper.messageForAuthErrorCode("SOMETHING_NEW")
        assertEquals(generic, AuthErrorMapper.messageForAuthErrorCode(null))
        assertNotEquals(generic, AuthErrorMapper.messageForAuthErrorCode("ERROR_USER_NOT_FOUND"))
    }

    @Test
    fun usernameTakenIsExplained() {
        val message = AuthErrorMapper.messageFor(UsernameTakenException("bibek"))
        assert(message.contains("bibek") || message.contains("taken", ignoreCase = true)) { message }
    }
}
