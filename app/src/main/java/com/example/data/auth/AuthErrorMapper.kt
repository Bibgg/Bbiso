package com.example.data.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.storage.StorageException

/** Converts SDK exceptions into short messages people can act on. */
object AuthErrorMapper {

    fun messageFor(error: Throwable?): String = when (error) {
        null -> GENERIC
        is GetCredentialCancellationException -> "Sign-in was cancelled"
        is NoCredentialException -> "No Google account found on this phone. Add one in Settings or use email."
        is GetCredentialException -> googleMessage(error.message)
        is FirebaseNetworkException -> NETWORK
        is FirebaseTooManyRequestsException -> TOO_MANY
        is FirebaseAuthException -> messageForAuthErrorCode(error.errorCode)
        is FirebaseFirestoreException -> when (error.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "You don't have permission to do that"
            FirebaseFirestoreException.Code.UNAVAILABLE -> NETWORK
            FirebaseFirestoreException.Code.ABORTED -> "Something changed at the same time. Please try again."
            else -> GENERIC
        }
        is StorageException -> when (error.errorCode) {
            StorageException.ERROR_NOT_AUTHORIZED -> "Photo upload was blocked. Sign in again and retry."
            StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> NETWORK
            StorageException.ERROR_QUOTA_EXCEEDED -> "Storage is full right now. Try again later."
            else -> "Couldn't upload the photo. Please try again."
        }
        is UsernameTakenException -> "That username was just taken. Try another one."
        else -> error.message?.takeIf { it.isNotBlank() && it.length < 120 } ?: GENERIC
    }

    /** Firebase Auth error codes are stable strings, which keeps this mapping JVM-testable. */
    fun messageForAuthErrorCode(code: String?): String = when (code) {
        "ERROR_INVALID_EMAIL" -> "This email address doesn't look right"
        "ERROR_WRONG_PASSWORD",
        "ERROR_INVALID_CREDENTIAL",
        "ERROR_INVALID_LOGIN_CREDENTIALS" -> "Email or password is incorrect"
        "ERROR_USER_NOT_FOUND" -> "No account found with this email"
        "ERROR_USER_DISABLED" -> "This account has been disabled"
        "ERROR_EMAIL_ALREADY_IN_USE" -> "An account already exists with this email. Try logging in."
        "ERROR_WEAK_PASSWORD" -> "Choose a stronger password"
        "ERROR_TOO_MANY_REQUESTS" -> TOO_MANY
        "ERROR_NETWORK_REQUEST_FAILED" -> NETWORK
        "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
            "This email is linked to another sign-in method. Try Google or email login."
        "ERROR_REQUIRES_RECENT_LOGIN" -> "For your security, log in again and retry"
        "ERROR_OPERATION_NOT_ALLOWED" -> "This sign-in method is turned off in Firebase"
        "ERROR_USER_TOKEN_EXPIRED", "ERROR_INVALID_USER_TOKEN" -> "Your session expired. Please log in again."
        else -> GENERIC
    }

    private fun googleMessage(raw: String?): String {
        val text = raw.orEmpty()
        return when {
            text.contains("10:") || text.contains("DEVELOPER_ERROR", ignoreCase = true) ->
                "Google sign-in isn't set up for this app build (SHA-1 missing in Firebase)"
            text.contains("network", ignoreCase = true) -> NETWORK
            else -> "Google sign-in failed. Please try again."
        }
    }

    const val GENERIC = "Something went wrong. Please try again."
    const val NETWORK = "No internet connection. Check your network and try again."
    const val TOO_MANY = "Too many attempts. Wait a minute and try again."
}

class UsernameTakenException(val handle: String) : IllegalStateException("Username @$handle is taken")
