package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.data.auth.AuthErrorMapper
import com.example.data.auth.AuthValidation
import com.example.data.auth.UsernameTakenException
import com.example.data.model.UserProfile
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

sealed interface HandleValidationState {
    object Idle : HandleValidationState
    object Checking : HandleValidationState
    data class Available(val handle: String) : HandleValidationState
    data class Taken(val handle: String) : HandleValidationState
    data class Invalid(val reason: String) : HandleValidationState
}

/** Firebase Authentication is used only for Google identity; profile data lives in MongoDB. */
class OmniAuthRepository(private val context: Context) {
    private val credentialManager = CredentialManager.create(context)
    private val auth = FirebaseAuth.getInstance()
    private val api = BbisoApiClient(context)

    fun getCurrentUser(): FirebaseUser? = auth.currentUser

    fun getWebClientId(): String? = try { context.getString(com.example.R.string.default_web_client_id) } catch (_: Exception) { null }

    suspend fun signInWithGoogle(activity: Activity): Result<FirebaseUser> {
        val clientId = getWebClientId() ?: return Result.failure(IllegalStateException("Google Web Client ID missing in google-services.json"))
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(serverClientId = clientId).build())
            .build()
        return try {
            val credential = credentialManager.getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                val user = result.user ?: return Result.failure(IllegalStateException("Google user is unavailable"))
                api.request("/api/users/me")
                Result.success(user)
            } else Result.failure(IllegalStateException("Unsupported Google credential"))
        } catch (e: GetCredentialCancellationException) { Result.failure(e) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { Log.e("Auth", "Google sign-in failed", e); Result.failure(e) }
    }

    suspend fun attemptAutoSignIn(): Result<FirebaseUser> {
        auth.currentUser?.let { return Result.success(it) }
        val clientId = getWebClientId() ?: return Result.failure(IllegalStateException("Google Client ID missing"))
        val option = GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(true).setServerClientId(clientId).setAutoSelectEnabled(true).build()
        return try {
            val credential = credentialManager.getCredential(context, GetCredentialRequest.Builder().addCredentialOption(option).build()).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                val user = result.user ?: return Result.failure(IllegalStateException("Google user is unavailable"))
                api.request("/api/users/me")
                Result.success(user)
            } else Result.failure(IllegalStateException("No Google account available for auto sign-in"))
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }

    fun validateHandleInRealTime(rawHandle: String): Flow<HandleValidationState> = flow {
        val handle = AuthValidation.normalizeHandle(rawHandle)
        if (handle.isBlank()) { emit(HandleValidationState.Idle); return@flow }
        AuthValidation.handleError(handle)?.let { emit(HandleValidationState.Invalid(it)); return@flow }
        emit(HandleValidationState.Checking)
        try {
            val available = api.request("/api/users/handle-availability?handle=$handle").optBoolean("available")
            if (available) emit(HandleValidationState.Available(handle)) else emit(HandleValidationState.Taken(handle))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { emit(HandleValidationState.Invalid(AuthErrorMapper.messageFor(e))) }
    }.flowOn(Dispatchers.IO)

    suspend fun findAvailableHandles(base: String, limit: Int = 3): List<String> {
        val candidates = AuthValidation.handleSuggestions(base, seed = (System.currentTimeMillis() % 1000).toInt())
        val available = mutableListOf<String>()
        for (candidate in candidates) {
            if (available.size >= limit) break
            try {
                if (api.request("/api/users/handle-availability?handle=$candidate").optBoolean("available")) available += candidate
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
        return available
    }

    private fun parseProfile(json: JSONObject, fallback: FirebaseUser? = auth.currentUser) = UserProfile(
        uid = json.optString("uid", json.optString("id", fallback?.uid.orEmpty())),
        email = json.optString("email", fallback?.email.orEmpty()),
        username = json.optString("username", json.optString("handle")),
        full_name = json.optString("name", fallback?.displayName.orEmpty()),
        display_name = json.optString("name", fallback?.displayName.orEmpty()),
        dob = json.optString("dob"),
        avatar_url = json.optString("avatarUrl", fallback?.photoUrl?.toString().orEmpty()),
        bio = json.optString("bio"),
        phone_number = json.optString("phoneNumber"),
        phone_or_email = json.optString("email", fallback?.email.orEmpty()),
        private_account = json.optBoolean("privateAccount", false)
    )

    suspend fun fetchCurrentProfile(): Result<UserProfile?> {
        if (auth.currentUser == null) return Result.success(null)
        return try {
            Result.success(api.request("/api/users/me").optJSONObject("user")?.let { parseProfile(it) })
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun sendEmailVerification(): Result<Unit> = try {
        val user = auth.currentUser ?: throw IllegalStateException("Not signed in")
        user.sendEmailVerification().await(); Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun reloadAndCheckEmailVerified(): Boolean {
        val user = auth.currentUser ?: return false
        return try { user.reload().await(); auth.currentUser?.isEmailVerified == true } catch (_: Exception) { user.isEmailVerified }
    }

    fun isPasswordAccount(): Boolean = auth.currentUser?.providerData?.any { it.providerId == "password" } == true

    suspend fun signInWithEmailAndPassword(email: String, pass: String): Result<FirebaseUser> = try {
        val user = auth.signInWithEmailAndPassword(email.trim(), pass).await().user
            ?: throw IllegalStateException("User is unavailable")
        Result.success(user)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun createUserWithEmailAndPassword(email: String, pass: String): Result<FirebaseUser> = try {
        val user = auth.createUserWithEmailAndPassword(email.trim(), pass).await().user
            ?: throw IllegalStateException("User is unavailable")
        Result.success(user)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> = try {
        auth.sendPasswordResetEmail(email.trim()).await(); Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun registerUserProfileWithHandle(
        username: String, fullName: String, dob: String = "", avatarUrl: String = "", bio: String = ""
    ): Result<UserProfile> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in with Google first"))
        val handle = AuthValidation.normalizeHandle(username)
        AuthValidation.handleError(handle)?.let { return Result.failure(IllegalArgumentException(it)) }
        return try {
            val body = JSONObject()
                .put("handle", handle)
                .put("name", fullName.trim().ifBlank { user.displayName ?: handle })
                .put("dob", dob)
                .put("avatarUrl", avatarUrl.ifBlank { user.photoUrl?.toString().orEmpty() })
                .put("bio", bio.trim().take(AuthValidation.MAX_BIO_LENGTH))
            val profile = api.request("/api/users/me", "PATCH", body).optJSONObject("user")
                ?: throw IllegalStateException("Profile response missing")
            Result.success(parseProfile(profile, user))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (e.message?.contains("already taken", true) == true) Result.failure(UsernameTakenException(handle))
            else Result.failure(e)
        }
    }

    suspend fun changeUsername(newUsername: String): Result<String> {
        val handle = AuthValidation.normalizeHandle(newUsername)
        AuthValidation.handleError(handle)?.let { return Result.failure(IllegalArgumentException(it)) }
        return try {
            api.request("/api/users/me/handle", "PATCH", JSONObject().put("handle", handle))
            Result.success(handle)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun removeAvatar(): Result<Unit> = try {
        api.request("/api/users/me", "PATCH", JSONObject().put("avatarUrl", ""))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun updateUserProfile(
        fullName: String? = null, bio: String? = null, avatarUrl: String? = null,
        dob: String? = null, phoneNumber: String? = null, privateAccount: Boolean? = null
    ): Result<UserProfile> {
        if (auth.currentUser == null) return Result.failure(IllegalStateException("User not authenticated"))
        return try {
            val body = JSONObject()
            fullName?.let { body.put("name", it) }
            bio?.let { body.put("bio", it) }
            avatarUrl?.let { body.put("avatarUrl", it) }
            dob?.let { body.put("dob", it) }
            phoneNumber?.let { body.put("phoneNumber", it) }
            privateAccount?.let { body.put("privateAccount", it) }
            val json = api.request("/api/users/me", "PATCH", body).optJSONObject("user")
                ?: throw IllegalStateException("Profile response missing")
            Result.success(parseProfile(json))
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun updatePassword(newPass: String): Result<Unit> = try {
        val user = auth.currentUser ?: throw IllegalStateException("Not signed in")
        user.updatePassword(newPass).await(); Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun updatePhoneNumber(newPhone: String): Result<Unit> = try {
        api.request("/api/users/me", "PATCH", JSONObject().put("phoneNumber", newPhone.trim()))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun deleteAccount(): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            api.request("/api/users/me", "DELETE")
            user.delete().await()
            api.clearSession()
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun signOut(): Result<Unit> = try {
        auth.signOut()
        api.clearSession()
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
        Result.success(Unit)
    } catch (e: Exception) { Log.e("Auth", "Sign out error", e); Result.failure(e) }
}
