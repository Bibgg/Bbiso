package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import androidx.core.content.ContextCompat
import com.example.call.ActiveCalls
import com.example.call.AudioRoute
import com.example.call.BbisoFirebaseMessagingService
import com.example.call.CallController
import com.example.call.CallForegroundService
import com.example.call.CallKind
import com.example.call.CallSignalingClient
import com.example.call.CallStatus
import com.example.call.WebRtcClient
import com.example.data.firebase.OmniBackendRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import java.util.concurrent.TimeUnit

/**
 * 1-to-1 call. If someone is added during the call (by either person) the call moves to a
 * group call on a new group chat; this wrapper swaps the screen without leaving the call UI.
 */
@Composable
internal fun CallScreen(
    chatId: String,
    peerUserId: String,
    peerName: String,
    isVideo: Boolean,
    isIncoming: Boolean,
    onEnd: () -> Unit
) {
    var upgradedGroup by remember(chatId) { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    val group = upgradedGroup
    if (group != null) {
        GroupCallScreen(
            chatId = group.first,
            groupName = group.second,
            isVideo = group.third,
            isIncoming = false,
            notifyOnStart = false,
            onEnd = onEnd
        )
    } else {
        DirectCallScreen(
            chatId = chatId,
            peerUserId = peerUserId,
            peerName = peerName,
            isVideo = isVideo,
            isIncoming = isIncoming,
            onEnd = onEnd,
            onUpgradedToGroup = { groupChatId, groupName, video -> upgradedGroup = Triple(groupChatId, groupName, video) }
        )
    }
}

@Composable
private fun DirectCallScreen(
    chatId: String,
    peerUserId: String,
    peerName: String,
    isVideo: Boolean,
    isIncoming: Boolean,
    onEnd: () -> Unit,
    onUpgradedToGroup: (groupChatId: String, groupName: String, video: Boolean) -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { OmniBackendRepository(context) }
    val scope = rememberCoroutineScope()
    var controller by remember(context, chatId) { mutableStateOf<CallController?>(null) }
    var callInitialized by remember(chatId, peerUserId) { mutableStateOf(false) }
    var showAddPeople by remember { mutableStateOf(false) }
    var addPeopleBusy by remember { mutableStateOf(false) }
    var addPeopleError by remember { mutableStateOf("") }

    // This chat now has a call screen: a push for it must not ring again, and any ringing
    // notification for it is silenced.
    DisposableEffect(chatId) {
        ActiveCalls.enter(chatId)
        BbisoFirebaseMessagingService.cancelIncoming(context, chatId)
        onDispose { ActiveCalls.leave(chatId) }
    }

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
    val localVideo = activeController?.localVideo?.collectAsState()?.value
    val remoteVideo = activeController?.remoteVideo?.collectAsState()?.value
    val groupUpgrade = activeController?.upgrade?.collectAsState()?.value
    val videoMode = isVideo || state.kind == CallKind.VIDEO
    val showRemoteVideo = videoMode && remoteVideo != null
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
                    launch { repository.notifyIncomingCall(chatId, kind, peerName) }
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

    // The user already pressed Accept on the notification or lock screen: answer straight away.
    LaunchedEffect(state.status, activeController) {
        if (state.status == CallStatus.INCOMING && ActiveCalls.consumeAutoAccept(chatId)) {
            activeController?.acceptIncoming()
        }
    }

    // The other person added someone: leave this 1-to-1 call and join the group call.
    LaunchedEffect(groupUpgrade) {
        val upgrade = groupUpgrade ?: return@LaunchedEffect
        onUpgradedToGroup(upgrade.chatId, upgrade.name, videoMode)
    }

    // Keep the call process active while the app is minimized or the screen is locked.
    LaunchedEffect(state.status, videoMode, peerName) {
        when (state.status) {
            CallStatus.OUTGOING, CallStatus.CONNECTING, CallStatus.CONNECTED -> CallForegroundService.start(context, peerName, videoMode)
            CallStatus.ENDED, CallStatus.FAILED -> CallForegroundService.stop(context)
            else -> Unit
        }
    }

    // Play the system ringtone for incoming calls and a ringback tone for outgoing calls.
    // The effect is keyed to call status, so audio stops as soon as the call is accepted,
    // rejected, connected, ended, or the screen is disposed.
    DisposableEffect(state.status) {
        var incomingRingtone: Ringtone? = null
        var outgoingRingback: ToneGenerator? = null

        when (state.status) {
            CallStatus.INCOMING -> {
                val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                incomingRingtone = RingtoneManager.getRingtone(context, ringtoneUri)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                    incomingRingtone?.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                }
                runCatching { incomingRingtone?.play() }
            }
            CallStatus.OUTGOING -> {
                outgoingRingback = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70)
                runCatching { outgoingRingback?.startTone(ToneGenerator.TONE_SUP_RINGTONE) }
            }
            else -> Unit
        }

        onDispose {
            runCatching { incomingRingtone?.stop() }
            runCatching { outgoingRingback?.stopTone() }
            runCatching { outgoingRingback?.release() }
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
        CallStatus.INCOMING -> if (videoMode) "Incoming video call" else "Incoming call"
        CallStatus.CONNECTING -> "Connecting…"
        CallStatus.CONNECTED -> "Connected"
        CallStatus.ENDED -> "Call ended"
        CallStatus.FAILED -> state.lastError ?: "Call failed"
    }
    val time = "%02d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60)

    Box(Modifier.fillMaxSize().background(Color(0xFF08080D))) {
        AnimatedMessagesBackground(BgAnimType.AURORA_WAVE, BgPalette.AURORA)

        // Live video: the other person fills the screen, our own camera is a small preview in the corner.
        if (showRemoteVideo && remoteVideo != null) {
            VideoRenderer(remoteVideo, mirror = false, overlay = false, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (showRemoteVideo) 0.12f else 0.42f)))

        if (showRemoteVideo) {
            Column(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp)) {
                Text(peerName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(if (state.status == CallStatus.CONNECTED) time else statusText, color = Color(0xFFE5E0EF), fontSize = 13.sp)
            }
        } else {
            Column(Modifier.align(Alignment.Center).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(112.dp).clip(CircleShape).background(Color(0xFF7137A8)), contentAlignment = Alignment.Center) {
                    Text(peerName.take(1).uppercase(), color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(18.dp))
                Text(peerName, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(if (state.status == CallStatus.CONNECTED) time else statusText, color = Color(0xFFD0C8DE), fontSize = 15.sp)
                if (state.lastError != null && state.status == CallStatus.FAILED) {
                    Spacer(Modifier.height(12.dp))
                    Text(state.lastError!!, color = Color(0xFFFF9B9B), fontSize = 12.sp)
                }
            }
        }

        if (videoMode && localVideo != null && state.cameraEnabled) {
            VideoRenderer(
                localVideo,
                mirror = state.frontCamera,
                overlay = true,
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).size(108.dp, 156.dp)
            )
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 22.dp, vertical = 28.dp)) {
            if (state.status == CallStatus.INCOMING) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    CallControl(Icons.Default.CallEnd, "Reject", Color(0xFFEF4444)) {
                        activeController?.rejectIncoming()
                        onEnd()
                    }
                    CallControl(if (videoMode) Icons.Default.Videocam else Icons.Default.Call, "Accept", Color(0xFF16A34A)) {
                        activeController?.acceptIncoming()
                    }
                }
            } else {
                if (state.status == CallStatus.CONNECTED) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.Center) {
                        AddPeoplePill { addPeopleError = ""; showAddPeople = true }
                    }
                }
                val controlWidth = if (videoMode) 60.dp else 82.dp
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    CallControl(if (state.micMuted) Icons.Default.MicOff else Icons.Default.Mic, if (state.micMuted) "Unmute" else "Mute", Color(0xFF292434), controlWidth) {
                        activeController?.setMuted(!state.micMuted)
                    }
                    if (videoMode) {
                        CallControl(if (state.cameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff, if (state.cameraEnabled) "Camera" else "Cam off", Color(0xFF292434), controlWidth) {
                            activeController?.setCameraEnabled(!state.cameraEnabled)
                        }
                        CallControl(Icons.Default.Cameraswitch, "Flip", Color(0xFF292434), controlWidth) {
                            activeController?.switchCamera()
                        }
                    }
                    CallControl(if (state.audioRoute == AudioRoute.SPEAKER) Icons.Default.VolumeUp else Icons.Default.Hearing,
                        if (state.audioRoute == AudioRoute.SPEAKER) "Speaker" else "Earpiece", Color(0xFF292434), controlWidth) {
                        activeController?.setAudioRoute(if (state.audioRoute == AudioRoute.SPEAKER) AudioRoute.EARPIECE else AudioRoute.SPEAKER)
                    }
                    CallControl(Icons.Default.CallEnd, "End", Color(0xFFEF4444), controlWidth) {
                        activeController?.end()
                        onEnd()
                    }
                }
            }
        }

        if (showAddPeople) {
            AddPeopleToCallSheet(
                repository = repository,
                excludeIds = setOf(peerUserId),
                busy = addPeopleBusy,
                error = addPeopleError,
                onDismiss = { if (!addPeopleBusy) showAddPeople = false },
                onPick = { user ->
                    if (!addPeopleBusy) {
                        addPeopleBusy = true
                        addPeopleError = ""
                        scope.launch {
                            val groupName = "$peerName, ${user.name}".take(60)
                            val created = repository.createGroup(groupName, "private", listOf(peerUserId, user.uid))
                            val group = created.getOrNull()
                            if (group == null) {
                                addPeopleBusy = false
                                addPeopleError = created.exceptionOrNull()?.message ?: "Could not add this person"
                                return@launch
                            }
                            // 1) Tell the person already on the call to move to the new group call.
                            activeController?.sendUpgradeToGroup(group.id, group.name)
                            // 2) Give their phone a moment to switch (so it does not ring), then ring the new person.
                            delay(1_000)
                            repository.notifyIncomingCall(group.id, if (videoMode) "video" else "voice", peerName)
                            addPeopleBusy = false
                            showAddPeople = false
                            // 3) Move this phone to the group call too.
                            onUpgradedToGroup(group.id, group.name, videoMode)
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun AddPeoplePill(onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Color(0xFF292434))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.PersonAdd, "Add people", tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Add people", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** Draws a WebRTC video track on a hardware-accelerated surface. */
@Composable
private fun VideoRenderer(track: VideoTrack, mirror: Boolean, overlay: Boolean, modifier: Modifier) {
    val eglContext = remember { WebRtcClient.eglBaseContext() }
    var renderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(eglContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(true)
                setZOrderMediaOverlay(overlay)
                renderer = this
            }
        },
        update = { it.setMirror(mirror) },
        onRelease = { try { it.release() } catch (_: Exception) { } }
    )
    DisposableEffect(track, renderer) {
        val view = renderer
        if (view != null) {
            try { track.addSink(view) } catch (_: Exception) { }
        }
        onDispose {
            if (view != null) {
                try { track.removeSink(view) } catch (_: Exception) { }
            }
        }
    }
}

@Composable
private fun CallControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    background: Color,
    width: Dp = 82.dp,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(width)) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(background)
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(7.dp))
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
