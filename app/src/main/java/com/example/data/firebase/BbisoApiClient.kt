package com.example.data.firebase

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.example.call.CallCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import java.util.concurrent.TimeUnit

/**
 * Cloudflare-only transport for all Bbiso application data.
 * Every authenticated and public API request goes directly to the Cloudflare Worker.
 */
class BbisoApiClient(context: Context) {
    private val auth = FirebaseAuth.getInstance()
    private val baseUrls = listOf(
        com.example.BuildConfig.API_PRIMARY_BASE_URL
    ).map { it.trimEnd('/') }.distinct()

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .eventListenerFactory { call ->
            val state = call.request().tag(AttemptState::class.java)
            object : EventListener() {
                override fun requestHeadersStart(call: Call) {
                    state?.requestStarted = true
                }
            }
        }
        .build()

    @Volatile private var apiToken: String? = null

    private suspend fun exchangeGoogleIdentity(forceRefresh: Boolean = false): String {
        val user = auth.currentUser ?: throw IOException("Please sign in with Google first")
        val firebaseToken = user.getIdToken(forceRefresh).await().token
            ?: throw IOException("Google authentication token is unavailable")

        val json = executeWithFailover { baseUrl ->
            Request.Builder()
                .url("$baseUrl/api/auth/google")
                .header("Authorization", "Bearer $firebaseToken")
                .post("{}".toRequestBody("application/json".toMediaType()))
                .build()
        }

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
            return executeWithFailover { baseUrl ->
                val builder = Request.Builder()
                    .url("$baseUrl/${path.trimStart('/')}")
                    .header("Authorization", "Bearer $token")
                when (method.uppercase()) {
                    "GET" -> builder.get()
                    "POST" -> builder.post(body)
                    "PATCH" -> builder.patch(body)
                    "PUT" -> builder.put(body)
                    "DELETE" -> builder.delete()
                    else -> throw IllegalArgumentException("Unsupported HTTP method: $method")
                }
                builder.build()
            }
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

    suspend fun createCallCredentials(roomId: String): CallCredentials {
        require(roomId.matches(Regex("[A-Za-z0-9_-]{8,80}"))) { "Invalid call room id" }
        val response = request(
            "/api/calls/token",
            "POST",
            JSONObject().put("roomId", roomId)
        )
        val credentials = CallCredentials(
            roomId = response.optString("roomId"),
            userId = response.optString("userId"),
            participantId = response.optString("participantId"),
            identity = response.optString("identity"),
            token = response.optString("token"),
            expiresInSeconds = response.optLong("expiresInSeconds", 0L)
        )
        if (!credentials.isValid() || credentials.roomId != roomId) {
            throw IOException("Call server returned incomplete or mismatched participant credentials")
        }
        return credentials
    }

    suspend fun publicRequest(path: String): JSONObject = withContext(Dispatchers.IO) {
        executeWithFailover { baseUrl ->
            Request.Builder().url("$baseUrl/${path.trimStart('/')}").get().build()
        }
    }

    fun clearSession() { apiToken = null }

    /**
     * Cloudflare-only request transport. All requests use the configured Cloudflare Worker origin.
     * Network and server errors are returned clearly to the caller.
     */
    private fun executeWithFailover(requestFor: (String) -> Request): JSONObject {
        var lastError: IOException? = null
        for (baseUrl in baseUrls) {
            val state = AttemptState()
            val request = requestFor(baseUrl).newBuilder()
                .tag(AttemptState::class.java, state)
                .build()
            try {
                return execute(request)
            } catch (error: HttpFailure) {
                val safeReadFailure = request.method == "GET" && error.status in 500..599
                if (error.status != 503 && error.status != 404 && !safeReadFailure) throw error
                lastError = error
            } catch (error: ConnectException) {
                lastError = error
            } catch (error: UnknownHostException) {
                lastError = error
            } catch (error: NoRouteToHostException) {
                lastError = error
            } catch (error: SSLHandshakeException) {
                lastError = error
            } catch (error: SocketTimeoutException) {
                if (state.requestStarted) throw error
                lastError = error
            }
        }
        throw IOException("Bbiso Cloudflare API is unavailable. Please try again shortly.", lastError)
    }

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

    private class AttemptState {
        @Volatile var requestStarted: Boolean = false
    }

    private class HttpFailure(val status: Int, message: String) : IOException(message)
}
