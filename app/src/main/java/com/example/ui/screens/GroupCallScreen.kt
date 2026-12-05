package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.call.ActiveCalls
import com.example.call.AudioRoute
import com.example.call.BbisoFirebaseMessagingService
import com.example.call.CallForegroundService
import com.example.call.CallParticipant
import com.example.call.CallStatus
import com.example.call.GroupCallController
import com.example.call.WebRtcClient
import com.example.data.firebase.OmniBackendRepository
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.util.concurrent.TimeUnit

/**
 * Group call screen.
 * [notifyOnStart] is false when the group call was created from a live 1-to-1 call: the new
 * person has already been rung once, and the person already on the call must not be rung again.
 */
@Composable
internal fun GroupCallScreen(
    chatId: String,
    groupName: String,
    isVideo: Boolean,
    isIncoming: Boolean,
    notifyOnStart: Boolean = true,
    onEnd: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { OmniBackendRepository(context) }
    val controller = remember(context, chatId) { GroupCallController(context, repository) }
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    // Pressing Accept on the notification / lock screen already answered: join without asking again.
    var accepted by remember(chatId) { mutableStateOf(!isIncoming || ActiveCalls.consumeAutoAccept(chatId)) }
    var hasAudioPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var elapsedSeconds by remember { mutableStateOf(0) }

    // This chat now has a call screen: a push for it must not ring again, and any ringing
    // notification for it is silenced.
    DisposableEffect(chatId) {
        ActiveCalls.enter(chatId)
        BbisoFirebaseMessagingService.cancelIncoming(context, chatId)
        onDispose { ActiveCalls.leave(chatId) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(accepted, hasAudioPermission, hasCameraPermission, chatId) {
        if (!accepted) return@LaunchedEffect
        if (!hasAudioPermission || (isVideo && !hasCameraPermission)) {
            val required = if (isVideo) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                else arrayOf(Manifest.permission.RECORD_AUDIO)
            permissionLauncher.launch(required)
            return@LaunchedEffect
        }
        if (accepted && state.call.status == CallStatus.IDLE) {
            if (!isIncoming && notifyOnStart) repository.notifyIncomingCall(chatId, if (isVideo) "video" else "voice", groupName)
            controller.start(chatId, isVideo)
            controller.setAudioRoute(if (isVideo) AudioRoute.SPEAKER else AudioRoute.EARPIECE)
        }
    }

    LaunchedEffect(state.call.startedAtMillis, state.call.status) {
        val connectedAt = state.call.startedAtMillis
        while (state.call.status == CallStatus.CONNECTED && connectedAt != null) {
            elapsedSeconds = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis() - connectedAt).toInt().coerceAtLeast(0)
            delay(1000)
        }
    }

    LaunchedEffect(state.call.status, isVideo, groupName) {
        when (state.call.status) {
            CallStatus.CONNECTING, CallStatus.CONNECTED -> CallForegroundService.start(context, groupName, isVideo)
            CallStatus.ENDED, CallStatus.FAILED -> CallForegroundService.stop(context)
            else -> Unit
        }
    }

    LaunchedEffect(state.call.status) {
        if (state.call.status == CallStatus.ENDED || state.call.status == CallStatus.FAILED) {
            delay(700)
            onEnd()
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }

    val time = "%02d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60)
    val participants = state.call.participants
    val local = participants.firstOrNull { it.isLocal }
    val tiles = participants.ifEmpty { listOf(CallParticipant("local", "You", isLocal = true)) }

    // Ringback tone while we are the caller and nobody else has joined yet.
    val waitingForOthers = !isIncoming && notifyOnStart && participants.size <= 1 &&
        (state.call.status == CallStatus.CONNECTING || state.call.status == CallStatus.CONNECTED)
    DisposableEffect(waitingForOthers) {
        var ringback: ToneGenerator? = null
        if (waitingForOthers) {
            ringback = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70) }.getOrNull()
            runCatching { ringback?.startTone(ToneGenerator.TONE_SUP_RINGTONE) }
        }
        onDispose {
            runCatching { ringback?.stopTone() }
            runCatching { ringback?.release() }
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF08080D))) {
        AnimatedMessagesBackground(BgAnimType.AURORA_WAVE, BgPalette.AURORA)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(groupName, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        when (state.call.status) {
                            CallStatus.CONNECTED -> "$time  •  ${participants.size} participants"
                            CallStatus.FAILED -> state.call.lastError ?: "Call failed"
                            CallStatus.ENDED -> "Call ended"
                            else -> if (isIncoming && !accepted) "Incoming group call" else "Connecting to group…"
                        },
                        color = Color(0xFFD0C8DE), fontSize = 12.sp
                    )
                }
                Text("LIVE", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(Color(0x2634D399)).padding(horizontal = 10.dp, vertical = 6.dp))
            }
            Spacer(Modifier.height(16.dp))

            if (isIncoming && !accepted) {
                Spacer(Modifier.weight(1f))
                Text("Join the group conversation", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("You can join while the call is in progress.", color = Color(0xFFD0C8DE), fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    GroupCallControl(Icons.Default.CallEnd, "Decline", Color(0xFFEF4444)) { onEnd() }
                    GroupCallControl(if (isVideo) Icons.Default.Videocam else Icons.Default.Call, "Join", Color(0xFF16A34A)) { accepted = true }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(tiles, key = { it.userId }) { participant ->
                        val track = if (participant.isLocal) state.localVideo else state.remoteVideos[participant.userId]
                        GroupParticipantTile(participant, track, participant.isLocal && state.call.frontCamera)
                    }
                }
                if (state.call.lastError != null && state.call.status == CallStatus.FAILED) {
                    Text(state.call.lastError!!, color = Color(0xFFFF9B9B), fontSize = 12.sp, modifier = Modifier.padding(8.dp))
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    GroupCallControl(if (state.call.micMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        if (state.call.micMuted) "Unmute" else "Mute", Color(0xFF292434)) {
                        controller.setMuted(!state.call.micMuted)
                    }
                    if (isVideo) {
                        GroupCallControl(if (state.call.cameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                            "Camera", Color(0xFF292434)) { controller.setCameraEnabled(!state.call.cameraEnabled) }
                        GroupCallControl(Icons.Default.Cameraswitch, "Flip", Color(0xFF292434)) { controller.switchCamera() }
                    }
                    GroupCallControl(if (state.call.audioRoute == AudioRoute.SPEAKER) Icons.Default.VolumeUp else Icons.Default.Hearing,
                        "Audio", Color(0xFF292434)) {
                        controller.setAudioRoute(if (state.call.audioRoute == AudioRoute.SPEAKER) AudioRoute.EARPIECE else AudioRoute.SPEAKER)
                    }
                    GroupCallControl(Icons.Default.CallEnd, "Leave", Color(0xFFEF4444)) {
                        controller.leave()
                        onEnd()
                    }
                }
                if (state.isHost) {
                    Text("End call for everyone", color = Color(0xFFFF9B9B), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { controller.endForEveryone(); onEnd() }.padding(12.dp))
                }
            }
        }
    }
}

@Composable
private fun GroupParticipantTile(participant: CallParticipant, track: VideoTrack?, mirror: Boolean) {
    Box(
        Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF171522)).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (track != null && participant.cameraEnabled) {
            GroupVideoRenderer(track, mirror, Modifier.fillMaxSize())
        } else {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF7137A8)), contentAlignment = Alignment.Center) {
                Text(participant.displayName.take(1).uppercase(), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(participant.displayName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(8.dp))
                .background(Color(0x9908080D)).padding(horizontal = 9.dp, vertical = 5.dp))
    }
}

@Composable
private fun GroupVideoRenderer(track: VideoTrack, mirror: Boolean, modifier: Modifier) {
    val egl = remember { WebRtcClient.eglBaseContext() }
    var renderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            SurfaceViewRenderer(context).apply {
                init(egl, null)
                setMirror(mirror)
                setEnableHardwareScaler(true)
                renderer = this
            }
        },
        update = { it.setMirror(mirror) },
        onRelease = { view -> runCatching { view.release() } }
    )
    DisposableEffect(track, renderer) {
        val view = renderer
        if (view != null) runCatching { track.addSink(view) }
        onDispose { if (view != null) runCatching { track.removeSink(view) } }
    }
}

@Composable
private fun GroupCallControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(66.dp).clickable(onClick = onClick)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color.White, fontSize = 10.sp)
    }
}
