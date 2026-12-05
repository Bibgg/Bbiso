package com.example.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.data.firebase.OmniBackendRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Handles the Decline button of the incoming-call notification, even when the app is closed. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DECLINE) return
        val chatId = intent.getStringExtra(MainActivity.EXTRA_CHAT_ID).orEmpty()
        if (chatId.isBlank()) return
        BbisoFirebaseMessagingService.cancelIncoming(context, chatId)

        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000L) { tellCallerDeclined(appContext, chatId) }
            } finally {
                pending.finish()
            }
        }
    }

    /** Lets the caller's phone stop ringing by sending a signaling "reject" to the call room. */
    private suspend fun tellCallerDeclined(context: Context, chatId: String) {
        val credentials = OmniBackendRepository(context).createCallCredentials(chatId, "voice").getOrNull() ?: return
        val signaling = CallSignalingClient()
        val finished = CompletableDeferred<Unit>()
        try {
            signaling.connect(credentials.roomId, credentials.token, object : CallSignalingClient.Listener {
                override fun onEvent(event: JSONObject) {
                    if (event.optString("type") == "connected") {
                        signaling.send("reject")
                        finished.complete(Unit)
                    }
                }
                override fun onClosed(reason: String) { finished.complete(Unit) }
                override fun onFailure(error: Throwable) { finished.complete(Unit) }
            })
            finished.await()
            delay(300)
        } finally {
            signaling.close()
        }
    }

    companion object {
        const val ACTION_DECLINE = "com.example.bbiso.call.DECLINE"

        fun declineIntent(context: Context, chatId: String): Intent =
            Intent(context, CallActionReceiver::class.java).apply {
                action = ACTION_DECLINE
                putExtra(MainActivity.EXTRA_CHAT_ID, chatId)
            }
    }
}
