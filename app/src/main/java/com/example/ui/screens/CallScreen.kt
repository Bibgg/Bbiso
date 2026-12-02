package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.example.call.AudioRoute
import com.example.call.CallController
import com.example.call.CallKind
import com.example.call.CallSignalingClient
import com.example.call.CallStatus
import com.example.call.WebRtcClient
import com.example.data.firebase.OmniBackendRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

@Composable
internal fun CallScreen(
    chatId: String,
    peerUserId: String,
    peerName: String,
    isVideo: Boolean,
    isIncoming: Boolean,
    onEnd: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { OmniBackendRepository(context) }
    var controller by remember(context, chatId) { mutableStateOf<CallController?>(null) }
    var callInitialized by remember(chatId, peerUserId) { mutableStateOf(false) }

    LaunchedEffect(context, chatId) {
        withContext(Dispatchers.Default) {
            WebRtcClient.getOrCreateFactory(context)
        }
        if (controller == null) {
            controller = CallController(context, CallSignalingClient())
        }
    }

    val activeController = controller
    val state = activeController?.state?.collectAsState()?.value ?: com.example.call.CallUiState()
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var hasAudioPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (!hasAudioPermission || (isVideo && !hasCameraPermission)) {
            activeController?.fail("Microphone and camera permissions are required for this call")
        }
    }

    LaunchedEffect(activeController, chatId, peerUserId, isVideo, isIncoming, hasAudioPermission, hasCameraPermission) {
        val ctrl = activeController ?: return@LaunchedEffect
        if (!hasAudioPermission || (isVideo && !hasCameraPermission)) {
            if (state.status == CallStatus.IDLE) {
                val required = if (isVideo) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                    else arrayOf(Manifest.permission.RECORD_AUDIO)
                mediaPermissionLauncher.launch(required)
            }
            return@LaunchedEffect
        }
        if (callInitialized) return@LaunchedEffect
        if (chatId.isBlank() || peerUserId.isBlank()) {
            ctrl.fail("This conversation has no verified recipient identity")
            return@LaunchedEffect
        }
        callInitialized = true
        val kind = if (isVideo) "video" else "voice"
        repository.createCallCredentials(chatId, kind)
            .onSuccess { credentials ->
                if (isIncoming) {
                    ctrl.listenIncoming(
                        roomId = credentials.roomId,
                        token = credentials.token,
                        peerName = peerName,
                        localUserId = credentials.userId,
                        peerUserId = peerUserId,
                        kind = if (isVideo) CallKind.VIDEO else CallKind.VOICE
                    )
                } else {
                    ctrl.startOutgoing(
                        roomId = credentials.roomId,
                        kind = if (isVideo) CallKind.VIDEO else CallKind.VOICE,
                        token = credentials.token,
                        peerName = peerName,
                        localUserId = credentials.userId,
                        peerUserId = peerUserId
                    )
                }
            }
            .onFailure {
                callInitialized = false
                ctrl.fail(it.message ?: "Could not authenticate this call")
            }
    }

    LaunchedEffect(state.status) {
        if (state.status == CallStatus.ENDED) {
            delay(500)
            onEnd()
        }
    }

    LaunchedEffect(state.startedAtMillis, state.status) {
        val connectedAt = state.startedAtMillis
        while (state.status == CallStatus.CONNECTED && connectedAt != null) {
            elapsedSeconds = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis() - connectedAt).toInt().coerceAtLeast(0)
            delay(1000)
        }
    }

    DisposableEffect(activeController) {
        onDispose { activeController?.dispose() }
    }

    val statusText = when (state.status) {
        CallStatus.IDLE -> "Preparing secure call…"
        CallStatus.OUTGOING -> "Calling…"
        CallStatus.INCOMING -> "Incoming call"
        CallStatus.CONNECTING -> "Connecting…"
        CallStatus.CONNECTED -> "Connected"
        CallStatus.ENDED -> "Call ended"
        CallStatus.FAILED -> state.lastError ?: "Call failed"
    }
    val time = "%02d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60)

    Box(Modifier.fillMaxSize().background(Color(0xFF08080D))) {
        AnimatedMessagesBackground(BgAnimType.AURORA_WAVE, BgPalette.AURORA)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
        Column(Modifier.align(Alignment.Center).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(112.dp).clip(CircleShape).background(Color(0xFF7137A8)), contentAlignment = Alignment.Center) {
                Text(peerName.take(1).uppercase(), color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(18.dp))
            Text(peerName, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(if (state.status == CallStatus.CONNECTED) time else statusText, color = Color(0xFFD0C8DE), fontSize = 15.sp)
            if (isVideo) {
                Spacer(Modifier.height(12.dp))
                Text("Video preview is not enabled yet. Complete voice-call validation first.", color = Color(0xFFFFD28A), fontSize = 12.sp)
            }
            if (state.lastError != null && state.status == CallStatus.FAILED) {
                Spacer(Modifier.height(12.dp))
                Text(state.lastError!!, color = Color(0xFFFF9B9B), fontSize = 12.sp)
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 22.dp, vertical = 28.dp)) {
            if (state.status == CallStatus.INCOMING) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    CallControl(Icons.Default.CallEnd, "Reject", Color(0xFFEF4444)) {
                        activeController?.rejectIncoming()
                        onEnd()
                    }
                    CallControl(Icons.Default.Call, "Accept", Color(0xFF16A34A)) {
                        activeController?.acceptIncoming()
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    CallControl(if (state.micMuted) Icons.Default.MicOff else Icons.Default.Mic, if (state.micMuted) "Unmute" else "Mute", Color(0xFF292434)) {
                        activeController?.setMuted(!state.micMuted)
                    }
                    CallControl(if (state.audioRoute == AudioRoute.SPEAKER) Icons.Default.VolumeUp else Icons.Default.Hearing,
                        if (state.audioRoute == AudioRoute.SPEAKER) "Speaker" else "Earpiece", Color(0xFF292434)) {
                        activeController?.setAudioRoute(if (state.audioRoute == AudioRoute.SPEAKER) AudioRoute.EARPIECE else AudioRoute.SPEAKER)
                    }
                    CallControl(Icons.Default.CallEnd, "End", Color(0xFFEF4444)) {
                        activeController?.end()
                        onEnd()
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    background: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(82.dp)) {
        Box(
            Modifier.size(58.dp).clip(CircleShape).background(background)
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(25.dp))
        }
        Spacer(Modifier.height(7.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
