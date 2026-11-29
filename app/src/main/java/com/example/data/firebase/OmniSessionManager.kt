package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.data.model.UserProfile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class OmniSessionManager(
    context: Context
) {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()
    private val prefs = context.getSharedPreferences("omni_session_prefs", Context.MODE_PRIVATE)

    private val _currentUser = MutableStateFlow<FirebaseUser?>(auth.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(auth.currentUser != null)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    // Firebase ID tokens stay in memory only. Firebase Auth refreshes them when needed.
    private val _jwtToken = MutableStateFlow<String?>(null)
    val jwtToken: StateFlow<String?> = _jwtToken.asStateFlow()

    private val _sessionStatus = MutableStateFlow("Initialized")
    val sessionStatus: StateFlow<String> = _sessionStatus.asStateFlow()

    init {
        auth.addAuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            _currentUser.value = user
            _isLoggedIn.value = user != null
            if (user != null) {
                scope.launch { refreshJwtToken(false) }
            } else {
                clearCachedSession()
            }
        }

        if (auth.currentUser != null) {
            scope.launch { refreshJwtToken(false) }
        }
    }

    /**
     * Firebase proves the Google identity. Exchange that short-lived Firebase ID
     * token for a Bbiso API JWT; application data endpoints use only this JWT.
     * The Firebase token remains in memory and is used separately by Cloudflare
     * when it needs to verify the signed-in Google identity for upload signing.
     */
    suspend fun refreshJwtToken(forceRefresh: Boolean = false): String? {
        val user = auth.currentUser ?: return null
        return try {
            val firebaseToken = user.getIdToken(forceRefresh).await().token
                ?: throw IllegalStateException("Firebase did not return an ID token")
            val body = JSONObject().toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("${com.example.BuildConfig.API_BASE_URL.trimEnd('/')}/api/auth/google")
                .header("Authorization", "Bearer $firebaseToken")
                .post(body)
                .build()
            val payload = withContext(Dispatchers.IO) {
                apiClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val message = try { JSONObject(raw).optString("error") } catch (_: Exception) { "" }
                        throw IllegalStateException(message.ifBlank { "Bbiso API login failed (HTTP ${response.code})" })
                    }
                    JSONObject(raw)
                }
            }
            val jwt = payload.optString("token").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Bbiso API did not return a session token")
            val profile = payload.optJSONObject("user")
            if (profile != null) {
                _userProfile.value = com.example.data.model.UserProfile(
                    uid = profile.optString("uid", user.uid),
                    email = profile.optString("email", user.email.orEmpty()),
                    username = profile.optString("handle"),
                    full_name = profile.optString("name", user.displayName.orEmpty()),
                    display_name = profile.optString("name", user.displayName.orEmpty()),
                    dob = profile.optString("dob"),
                    avatar_url = profile.optString("avatarUrl", user.photoUrl?.toString().orEmpty()),
                    bio = profile.optString("bio"),
                    phone_number = profile.optString("phoneNumber"),
                    phone_or_email = profile.optString("email", user.email.orEmpty()),
                    private_account = profile.optBoolean("privateAccount", false)
                )
            }
            _jwtToken.value = jwt
            _sessionStatus.value = "Bbiso API session ready"
            jwt
        } catch (e: Exception) {
            Log.w("OmniSession", "Could not exchange Google login for Bbiso API token: ${e.message}")
            _jwtToken.value = null
            _sessionStatus.value = "Backend login unavailable"
            null
        }
    }

    fun updateCachedProfile(profile: UserProfile?) {
        _userProfile.value = profile
        if (profile != null) {
            prefs.edit()
                .putString("cached_username", profile.username)
                .putString("cached_full_name", profile.full_name)
                .putString("cached_avatar_url", profile.avatar_url)
                .apply()
        }
    }

    fun clearCachedSession() {
        _jwtToken.value = null
        _userProfile.value = null
        _sessionStatus.value = "Logged Out"
        prefs.edit().clear().apply()
    }

    fun getCurrentUserId(): String? = auth.currentUser?.uid

    fun isUserSignedIn(): Boolean = auth.currentUser != null
}
