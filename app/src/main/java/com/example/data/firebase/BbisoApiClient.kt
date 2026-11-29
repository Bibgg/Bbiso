package com.example.data.firebase

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Single authenticated transport for all Bbiso application data.
 * Firebase is used only to prove Google sign-in; all app data requests use
 * the short-lived Bbiso JWT issued by the Render API.
 */
class BbisoApiClient(context: Context) {
    private val auth = FirebaseAuth.getInstance()
    private val baseUrl = com.example.BuildConfig.API_BASE_URL.trimEnd('/')
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    @Volatile private var apiToken: String? = null

    private suspend fun exchangeGoogleIdentity(forceRefresh: Boolean = false): String {
        val user = auth.currentUser ?: throw IOException("Please sign in with Google first")
        val firebaseToken = user.getIdToken(forceRefresh).await().token
            ?: throw IOException("Google authentication token is unavailable")
        val request = Request.Builder()
            .url("$baseUrl/api/auth/google")
            .header("Authorization", "Bearer $firebaseToken")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()
        val json = execute(request)
        return json.optString("token").takeIf { it.isNotBlank() }
            ?.also { apiToken = it }
            ?: throw IOException("Bbiso API did not return a session token")
    }

    suspend fun request(
        path: String,
        method: String = "GET",
        payload: JSONObject? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        suspend fun send(token: String): JSONObject {
            val body = (payload?.toString() ?: "{}").toRequestBody("application/json".toMediaType())
            val builder = Request.Builder().url("$baseUrl/${path.trimStart('/')}")
                .header("Authorization", "Bearer $token")
            when (method.uppercase()) {
                "GET" -> builder.get()
                "POST" -> builder.post(body)
                "PATCH" -> builder.patch(body)
                "PUT" -> builder.put(body)
                "DELETE" -> builder.delete()
                else -> throw IllegalArgumentException("Unsupported HTTP method: $method")
            }
            return execute(builder.build())
        }
        var token = apiToken ?: exchangeGoogleIdentity()
        try {
            send(token)
        } catch (error: HttpFailure) {
            if (error.status != 401) throw error
            apiToken = null
            token = exchangeGoogleIdentity(true)
            send(token)
        }
    }

    suspend fun publicRequest(path: String): JSONObject = withContext(Dispatchers.IO) {
        execute(Request.Builder().url("$baseUrl/${path.trimStart('/')}").get().build())
    }

    fun clearSession() { apiToken = null }

    private fun execute(request: Request): JSONObject {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
            if (!response.isSuccessful) {
                val message = json.optString("error").ifBlank { "Bbiso API request failed (HTTP ${response.code})" }
                throw HttpFailure(response.code, message)
            }
            return json
        }
    }

    private class HttpFailure(val status: Int, message: String) : IOException(message)
}
