package com.example.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.data.firebase.OmniBackendRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BbisoFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (FirebaseAuth.getInstance().currentUser == null) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            OmniBackendRepository(applicationContext).registerFcmToken(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        if (data["type"] != "incoming_call") return
        val chatId = data["chatId"].orEmpty()
        if (!chatId.matches(Regex("^[a-fA-F0-9]{24}$"))) return
        // The user already has this call open (the call screen rings by itself) - do not ring twice.
        if (ActiveCalls.isActive(chatId)) return
        showIncomingCall(chatId, data["kind"].orEmpty().ifBlank { "voice" }, data["callerName"].orEmpty().ifBlank { "Bbiso user" })
    }

    private fun showIncomingCall(chatId: String, kind: String, callerName: String) {
        ensureChannels(this)
        val id = notificationId(chatId)
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        // Tapping the notification body opens the app on the incoming call (Accept / Reject there).
        val openCall = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_INCOMING_CALL
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_CHAT_ID, chatId)
            putExtra(MainActivity.EXTRA_CALL_KIND, kind)
        }
        val contentIntent = PendingIntent.getActivity(this, id, openCall, pendingFlags)
        // Shown over the lock screen when the phone is locked or the screen is off.
        val fullScreenIntent = PendingIntent.getActivity(
            this, id + 1, IncomingCallActivity.intent(this, chatId, kind, callerName, autoAccept = false), pendingFlags
        )
        val acceptIntent = PendingIntent.getActivity(
            this, id + 2, IncomingCallActivity.intent(this, chatId, kind, callerName, autoAccept = true), pendingFlags
        )
        val declineIntent = PendingIntent.getBroadcast(
            this, id + 3, CallActionReceiver.declineIntent(this, chatId), pendingFlags
        )

        val notification = NotificationCompat.Builder(this, INCOMING_CHANNEL)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(if (kind == "video") "Incoming video call" else "Incoming call")
            .setContentText(callerName).setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true).setTimeoutAfter(60_000).setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(contentIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declineIntent)
            .addAction(android.R.drawable.sym_action_call, "Accept", acceptIntent)
            .build()
        // Keep ringing until the call is answered, declined, or the notification times out.
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        runCatching { NotificationManagerCompat.from(this).notify(id, notification) }
    }

    companion object {
        const val INCOMING_CHANNEL = "bbiso_incoming_calls_v1"
        const val ONGOING_CHANNEL = "bbiso_ongoing_calls_v1"

        fun notificationId(chatId: String): Int = chatId.hashCode()

        /** Stops the ringing notification for a chat (call answered, declined or opened). */
        fun cancelIncoming(context: Context, chatId: String) {
            if (chatId.isBlank()) return
            runCatching { NotificationManagerCompat.from(context).cancel(notificationId(chatId)) }
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(INCOMING_CHANNEL) == null) {
                val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                manager.createNotificationChannel(NotificationChannel(INCOMING_CHANNEL, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Incoming Bbiso voice and video calls"
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), attributes)
                    enableVibration(true); vibrationPattern = longArrayOf(0, 500, 250, 500)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                })
            }
            if (manager.getNotificationChannel(ONGOING_CHANNEL) == null) {
                manager.createNotificationChannel(NotificationChannel(ONGOING_CHANNEL, "Ongoing calls", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows when a Bbiso call is active"; setSound(null, null); setShowBadge(false)
                })
            }
        }
    }
}
