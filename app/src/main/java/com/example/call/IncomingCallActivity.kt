package com.example.call

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MainActivity
import kotlinx.coroutines.delay

/**
 * Full-screen incoming-call screen. Android launches it over the lock screen (full-screen intent)
 * and the notification's Accept button opens it with auto-accept, which unlocks the phone and
 * hands the call over to the main app.
 */
class IncomingCallActivity : ComponentActivity() {
    private var chatId = ""
    private var kind = "voice"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        chatId = intent.getStringExtra(MainActivity.EXTRA_CHAT_ID).orEmpty()
        kind = intent.getStringExtra(MainActivity.EXTRA_CALL_KIND).orEmpty().ifBlank { "voice" }
        val callerName = intent.getStringExtra(EXTRA_CALLER_NAME).orEmpty().ifBlank { "Bbiso user" }
        if (chatId.isBlank()) {
            finish()
            return
        }
        if (intent.getBooleanExtra(EXTRA_AUTO_ACCEPT, false)) {
            acceptCall()
            return
        }
        setContent {
            IncomingCallContent(
                callerName = callerName,
                isVideo = kind == "video",
                onAccept = { acceptCall() },
                onDecline = { declineCall() },
                onTimeout = { finish() }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun acceptCall() {
        BbisoFirebaseMessagingService.cancelIncoming(this, chatId)
        ActiveCalls.markAutoAccept(chatId)
        val openApp = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_INCOMING_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_CHAT_ID, chatId)
            putExtra(MainActivity.EXTRA_CALL_KIND, kind)
        }
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && keyguard.isKeyguardLocked) {
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    startActivity(openApp)
                    finish()
                }
                override fun onDismissError() {
                    startActivity(openApp)
                    finish()
                }
                override fun onDismissCancelled() {
                    finish()
                }
            })
        } else {
            startActivity(openApp)
            finish()
        }
    }

    private fun declineCall() {
        sendBroadcast(CallActionReceiver.declineIntent(this, chatId))
        finish()
    }

    companion object {
        const val EXTRA_CALLER_NAME = "bbiso_caller_name"
        const val EXTRA_AUTO_ACCEPT = "bbiso_auto_accept"

        fun intent(context: Context, chatId: String, kind: String, callerName: String, autoAccept: Boolean): Intent =
            Intent(context, IncomingCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_CHAT_ID, chatId)
                putExtra(MainActivity.EXTRA_CALL_KIND, kind)
                putExtra(EXTRA_CALLER_NAME, callerName)
                putExtra(EXTRA_AUTO_ACCEPT, autoAccept)
            }
    }
}

@Composable
private fun IncomingCallContent(
    callerName: String,
    isVideo: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onTimeout: () -> Unit
) {
    LaunchedEffect(Unit) {
        delay(60_000)
        onTimeout()
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF08080D))) {
        Column(
            Modifier.align(Alignment.Center).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(120.dp).clip(CircleShape).background(Color(0xFF7137A8)),
                contentAlignment = Alignment.Center
            ) {
                Text(callerName.take(1).uppercase(), color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(20.dp))
            Text(callerName, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                if (isVideo) "Incoming video call" else "Incoming call",
                color = Color(0xFFD0C8DE),
                fontSize = 16.sp
            )
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 36.dp, vertical = 64.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CallButton(Icons.Default.CallEnd, "Decline", Color(0xFFEF4444), onDecline)
            CallButton(if (isVideo) Icons.Default.Videocam else Icons.Default.Call, "Accept", Color(0xFF16A34A), onAccept)
        }
    }
}

@Composable
private fun CallButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(90.dp)) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}
