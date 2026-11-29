package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.data.auth.AuthErrorMapper
import com.example.data.auth.AuthValidation
import com.example.data.auth.UsernameTakenException
import com.example.data.model.UserProfile
import com.example.data.model.UsernameReservation
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await

sealed interface HandleValidationState {
    object Idle : HandleValidationState
    object Checking : HandleValidationState
    data class Available(val handle: String) : HandleValidationState
    data class Taken(val handle: String) : HandleValidationState
    data class Invalid(val reason: String) : HandleValidationState
}

class OmniAuthRepository(
    private val context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    ),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val credentialManager = CredentialManager.create(context)

    fun getCurrentUser(): FirebaseUser? = auth.currentUser

    fun getWebClientId(): String? {
        return try {
            context.getString(R.string.default_web_client_id)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Interactive Google Sign-In with Jetpack CredentialManager
     */
    suspend fun signInWithGoogle(activity: Activity): Result<FirebaseUser> {
        val clientId = getWebClientId()
            ?: return Result.failure(IllegalStateException("Google Web Client ID missing in google-services.json"))

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()

        return try {
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                val authResult = auth.signInWithCredential(authCredential).await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Firebase user is null after sign-in"))
                Result.success(user)
            } else {
                Result.failure(IllegalStateException("Unsupported credential response received"))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled by user: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    /**
     * Silent background auto-sign-in for returning users
     */
    suspend fun attemptAutoSignIn(): Result<FirebaseUser> {
        if (auth.currentUser != null) {
            return Result.success(auth.currentUser!!)
        }
        val clientId = getWebClientId()
            ?: return Result.failure(IllegalStateException("Client ID missing"))

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()

        val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()

        return try {
            val result = credentialManager.getCredential(context, request)
            val credential = result.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                val authResult = auth.signInWithCredential(authCredential).await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Firebase user is null after auto-sign-in"))
                Result.success(user)
            } else {
                Result.failure(IllegalStateException("No auto-sign-in credential"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Live username check: format rules first, then Firestore /usernames/{handle}.
     */
    fun validateHandleInRealTime(rawHandle: String): Flow<HandleValidationState> = flow {
        val clean = AuthValidation.normalizeHandle(rawHandle)
        if (clean.isBlank()) {
            emit(HandleValidationState.Idle)
            return@flow
        }
        AuthValidation.handleError(clean)?.let { reason ->
            emit(HandleValidationState.Invalid(reason))
            return@flow
        }

        emit(HandleValidationState.Checking)

        try {
            val snapshot = db.collection("usernames").document(clean).get().await()
            val ownerUid = snapshot.getString("uid")
            if (!snapshot.exists() || ownerUid == auth.currentUser?.uid) {
                emit(HandleValidationState.Available(clean))
            } else {
                emit(HandleValidationState.Taken(clean))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "usernames/$clean")
            emit(HandleValidationState.Invalid(AuthErrorMapper.messageFor(e)))
        }
    }.flowOn(Dispatchers.IO)

    /** First available suggestion, for the "try one of these" chips when a username is taken. */
    suspend fun findAvailableHandles(base: String, limit: Int = 3): List<String> {
        val candidates = AuthValidation.handleSuggestions(base, seed = (System.currentTimeMillis() % 1000).toInt())
        val available = mutableListOf<String>()
        for (candidate in candidates) {
            if (available.size >= limit) break
            try {
                val snapshot = db.collection("usernames").document(candidate).get().await()
                if (!snapshot.exists()) available += candidate
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Suggestions are optional; skip candidates we couldn't check.
            }
        }
        return available
    }

    /** Loads the signed-in user's profile, or null when onboarding hasn't been finished yet. */
    suspend fun fetchCurrentProfile(): Result<UserProfile?> {
        val user = auth.currentUser ?: return Result.success(null)
        return try {
            val snapshot = db.collection("users").document(user.uid).get().await()
            Result.success(if (snapshot.exists()) snapshot.toObject(UserProfile::class.java) else null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/${user.uid}")
            Result.failure(e)
        }
    }

    suspend fun sendEmailVerification(): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Refreshes the Firebase user so isEmailVerified reflects a link the user just tapped. */
    suspend fun reloadAndCheckEmailVerified(): Boolean {
        val user = auth.currentUser ?: return false
        return try {
            user.reload().await()
            auth.currentUser?.isEmailVerified == true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            user.isEmailVerified
        }
    }

    fun isPasswordAccount(): Boolean =
        auth.currentUser?.providerData?.any { it.providerId == "password" } == true

    /**
     * Authenticate using Email and Password
     */
    suspend fun signInWithEmailAndPassword(email: String, pass: String): Result<FirebaseUser> {
        return try {
            val authResult = auth.signInWithEmailAndPassword(email.trim(), pass).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("User is null after sign in"))
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Email sign-in failed", e)
            Result.failure(e)
        }
    }

    /**
     * Create account with Email and Password
     */
    suspend fun createUserWithEmailAndPassword(email: String, pass: String): Result<FirebaseUser> {
        return try {
            val authResult = auth.createUserWithEmailAndPassword(email.trim(), pass).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("User is null after account creation"))
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Email account creation failed", e)
            Result.failure(e)
        }
    }

    /**
     * Send password reset email
     */
    suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        return try {
            auth.sendPasswordResetEmail(email.trim()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Creates the profile and reserves the @username in one transaction, so two people
     * can never end up with the same username even if they tap "Next" at the same moment.
     */
    suspend fun registerUserProfileWithHandle(
        username: String,
        fullName: String,
        dob: String = "",
        avatarUrl: String = "",
        bio: String = ""
    ): Result<UserProfile> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("User must be authenticated before registering profile"))

        val cleanHandle = AuthValidation.normalizeHandle(username)
        AuthValidation.handleError(cleanHandle)?.let { return Result.failure(IllegalArgumentException(it)) }
        val email = user.email ?: "user@bbiso.app"

        val usernameRef = db.collection("usernames").document(cleanHandle)
        val userRef = db.collection("users").document(user.uid)
        val profile = UserProfile(
            uid = user.uid,
            email = email,
            username = cleanHandle,
            full_name = fullName.trim().ifBlank { user.displayName ?: cleanHandle },
            display_name = fullName.trim().ifBlank { user.displayName ?: cleanHandle },
            dob = dob,
            avatar_url = avatarUrl.ifBlank { user.photoUrl?.toString().orEmpty() },
            bio = bio.trim().take(AuthValidation.MAX_BIO_LENGTH),
            phone_or_email = email
        )

        return try {
            db.runTransaction { tx ->
                val reservation = tx.get(usernameRef)
                if (reservation.exists() && reservation.getString("uid") != user.uid) {
                    throw UsernameTakenException(cleanHandle)
                }
                tx.set(
                    usernameRef,
                    mapOf("uid" to user.uid, "username" to cleanHandle, "created_at" to FieldValue.serverTimestamp())
                )
                tx.set(userRef, profile)
                true
            }.await()
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val taken = generateSequence<Throwable>(e) { it.cause }.firstOrNull { it is UsernameTakenException }
            if (taken != null) return Result.failure(taken)
            handleFirestoreError(e, OperationType.WRITE, "users/${user.uid}")
            Result.failure(e)
        }
    }

    /**
     * Moves the user to a new @username: reserves the new one, frees the old one and
     * updates the profile in a single transaction.
     */
    suspend fun changeUsername(newUsername: String): Result<String> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("User not logged in"))
        val newHandle = AuthValidation.normalizeHandle(newUsername)
        AuthValidation.handleError(newHandle)?.let { return Result.failure(IllegalArgumentException(it)) }

        val userRef = db.collection("users").document(user.uid)
        val newRef = db.collection("usernames").document(newHandle)
        return try {
            db.runTransaction { tx ->
                val profileSnap = tx.get(userRef)
                val oldHandle = profileSnap.getString("username").orEmpty()
                if (oldHandle == newHandle) return@runTransaction false
                val newSnap = tx.get(newRef)
                if (newSnap.exists() && newSnap.getString("uid") != user.uid) {
                    throw UsernameTakenException(newHandle)
                }
                val oldRef = if (oldHandle.isNotBlank()) db.collection("usernames").document(oldHandle) else null
                val oldSnap = oldRef?.let { tx.get(it) }

                tx.set(newRef, mapOf("uid" to user.uid, "username" to newHandle, "created_at" to FieldValue.serverTimestamp()))
                if (oldRef != null && oldSnap?.getString("uid") == user.uid) tx.delete(oldRef)
                tx.update(userRef, mapOf("username" to newHandle, "updated_at" to FieldValue.serverTimestamp()))
                true
            }.await()
            Result.success(newHandle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val taken = generateSequence<Throwable>(e) { it.cause }.firstOrNull { it is UsernameTakenException }
            if (taken != null) return Result.failure(taken)
            handleFirestoreError(e, OperationType.UPDATE, "users/${user.uid}")
            Result.failure(e)
        }
    }

    /** Clears the profile photo (falls back to the initials avatar in the UI). */
    suspend fun removeAvatar(): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("User not logged in"))
        return try {
            db.collection("users").document(user.uid)
                .update(mapOf("avatar_url" to "", "updated_at" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }


    /**
     * Update existing user profile (Name, Bio, Avatar, DOB, Phone, Privacy)
     */
    suspend fun updateUserProfile(
        fullName: String? = null,
        bio: String? = null,
        avatarUrl: String? = null,
        dob: String? = null,
        phoneNumber: String? = null,
        privateAccount: Boolean? = null
    ): Result<UserProfile> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("User not authenticated"))

        val userRef = db.collection("users").document(user.uid)
        return try {
            val snapshot = userRef.get().await()
            val existing = snapshot.toObject(UserProfile::class.java)
                ?: UserProfile(uid = user.uid, email = user.email ?: "", username = "user")

            val updated = existing.copy(
                full_name = fullName ?: existing.full_name,
                display_name = fullName ?: existing.display_name,
                bio = bio ?: existing.bio,
                avatar_url = avatarUrl ?: existing.avatar_url,
                dob = dob ?: existing.dob,
                phone_number = phoneNumber ?: existing.phone_number,
                private_account = privateAccount ?: existing.private_account
            )

            userRef.set(updated).await()
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${user.uid}")
            Result.failure(e)
        }
    }

    /**
     * Change user account password
     */
    suspend fun updatePassword(newPass: String): Result<Unit> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("User not logged in"))
        return try {
            user.updatePassword(newPass).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Change user account phone number in profile
     */
    suspend fun updatePhoneNumber(newPhone: String): Result<Unit> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("User not logged in"))
        val userRef = db.collection("users").document(user.uid)
        return try {
            userRef.update("phone_number", newPhone.trim()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${user.uid}")
            Result.failure(e)
        }
    }

    /**
     * Delete user account and corresponding Firestore records
     */
    suspend fun deleteAccount(): Result<Unit> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("User not logged in"))
        return try {
            val uid = user.uid
            val userRef = db.collection("users").document(uid)
            val snapshot = userRef.get().await()
            val handle = snapshot.getString("username")

            val batch = db.batch()
            batch.delete(userRef)
            if (!handle.isNullOrBlank()) {
                batch.delete(db.collection("usernames").document(handle))
            }
            batch.commit().await()

            user.delete().await()
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sign out user and clear Credential Manager state
     */
    suspend fun signOut(): Result<Unit> {
        return try {
            auth.signOut()
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("Auth", "Sign out error", e)
            Result.failure(e)
        }
    }
}
