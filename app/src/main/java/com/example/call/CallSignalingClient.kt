package com.example.call

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.URLEncoder
import java.io.IOException
import java.util.concurrent.TimeUnit

/** WebSocket transport only. Authentication is a short-lived call-scoped JWT from /api/calls/token. */
class CallSignalingClient(
    private val baseUrl: String,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    interface Listener {
        fun onEvent(event: JSONObject)
        fun onClosed(reason: String)
        fun onFailure(error: Throwable)
    }

    private var socket: WebSocket? = null

    fun connect(credentials: CallCredentials, listener: Listener) {
        if (!credentials.isValid()) {
            listener.onFailure(IllegalArgumentException("Call credentials are incomplete or mismatched"))
            return
        }
        socket?.close(1000, "replaced-call")
        val wsBase = baseUrl.trimEnd('/').replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        val encodedToken = URLEncoder.encode(credentials.token, "UTF-8")
        val url = "$wsBase/api/calls/ws?roomId=${credentials.roomId}&token=$encodedToken"
        socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject()
                    .put("type", "join")
                    .put("roomId", credentials.roomId)
                    .put("participantId", credentials.participantId)
                    .toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try { listener.onEvent(JSONObject(text)) } catch (error: Exception) { listener.onFailure(error) }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = listener.onClosed(reason)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                socket = null
                val serverError = response?.let { "Call signaling rejected (HTTP ${it.code})" }
                listener.onFailure(IOException(serverError ?: t.message ?: "Call signaling connection failed", t))
            }
        })
    }

    fun send(type: String, payload: JSONObject = JSONObject()): Boolean {
        val message = JSONObject(payload.toString()).put("type", type)
        return socket?.send(message.toString()) == true
    }

    fun close() {
        socket?.close(1000, "call-ended")
        socket = null
    }
}
