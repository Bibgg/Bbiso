package com.example.data.firebase

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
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
 * Cloudflare-first transport for all Bbiso application data.
 * Render is retained as an automatic backup. Both APIs must use the same
 * MongoDB Atlas database and JWT signing secret for seamless failover.
 */
class BbisoApiClient(context: Context) {
    private val auth = FirebaseAuth.getInstance()
    private val baseUrls = listOf(
        com.example.BuildConfig.API_PRIMARY_BASE_URL,
        com.example.BuildConfig.API_BACKUP_BASE_URL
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

    suspend fun publicRequest(path: String): JSONObject = withContext(Dispatchers.IO) {
        executeWithFailover { baseUrl ->
            Request.Builder().url("$baseUrl/${path.trimStart('/')}").get().build()
        }
    }

    fun clearSession() { apiToken = null }

    /**
     * Fail over only on transport failures, 5xx, or a missing route (404).
     * Auth/validation errors (4xx) are returned immediately and never hidden.
     * Requests are not retried after an HTTP response that may represent a
     * completed write, except for 404 which means the route is absent.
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
        throw IOException("Bbiso servers are unavailable. Please try again shortly.", lastError)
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
