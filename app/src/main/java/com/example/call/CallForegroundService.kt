package com.example.call

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity

class CallForegroundService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        BbisoFirebaseMessagingService.ensureChannels(this)
        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME).orEmpty().ifBlank { "Bbiso call" }
        val isVideo = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_OPEN_MESSAGES
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = android.app.PendingIntent.getActivity(this, 7302, openIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, BbisoFirebaseMessagingService.ONGOING_CHANNEL)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(if (isVideo) "Bbiso video call" else "Bbiso voice call")
            .setContentText("In a call with $peerName · Tap to return")
            .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pendingIntent).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (isVideo) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            startForeground(NOTIFICATION_ID, notification, type)
        } else startForeground(NOTIFICATION_ID, notification)
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_START = "com.example.bbiso.call.START_FOREGROUND"
        private const val ACTION_STOP = "com.example.bbiso.call.STOP_FOREGROUND"
        private const val EXTRA_PEER_NAME = "peer_name"
        private const val EXTRA_VIDEO = "is_video"
        private const val NOTIFICATION_ID = 7303
        fun start(context: Context, peerName: String, isVideo: Boolean) {
            val intent = Intent(context, CallForegroundService::class.java).apply {
                action = ACTION_START; putExtra(EXTRA_PEER_NAME, peerName); putExtra(EXTRA_VIDEO, isVideo)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, CallForegroundService::class.java).setAction(ACTION_STOP)) }
        }
    }
}
