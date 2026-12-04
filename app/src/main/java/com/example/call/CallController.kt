package com.example.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack

/** Coordinates call lifecycle; transport, RTC media, and UI state remain independently testable. */
class CallController(
    private val context: Context,
    private val signaling: CallSignalingClient
) {
    private val _state = MutableStateFlow(CallUiState())
    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    private val _remoteVideo = MutableStateFlow<VideoTrack?>(null)
    private var pendingOffer: String? = null
    private var peerCreated = false
    private var signalingConnected = false
    private var localDescriptionReady = false
    private val outgoingIceQueue = mutableListOf<JSONObject>()
    private var audioFocusRequest: AudioFocusRequest? = null
    val state: StateFlow<CallUiState> = _state.asStateFlow()

    /** Our own camera preview track (always prepared so camera can be turned on mid-call). */
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    /** The other person's live video track (null until it arrives). */
    val remoteVideo: StateFlow<VideoTrack?> = _remoteVideo.asStateFlow()

    private val rtc = WebRtcClient(context, ::sendIceCandidate) { connection ->
        if (connection == PeerConnection.PeerConnectionState.CONNECTED) {
            val currentStart = _state.value.startedAtMillis ?: System.currentTimeMillis()
            _state.value = _state.value.copy(
                status = CallStatus.CONNECTED,
                startedAtMillis = currentStart
            )
        } else if (connection == PeerConnection.PeerConnectionState.FAILED) {
            _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = "WebRTC connection failed")
        }
    }

    init {
        rtc.onRemoteVideoTrack = { track -> _remoteVideo.value = track }
    }

    private fun createPeerConnection(extraServers: List<PeerConnection.IceServer> = emptyList()) {
        _remoteVideo.value = null
        // Always prepare the video track. For pure voice we start with it disabled so the user
        // can later turn the camera on without renegotiating.
        val startCamera = _state.value.kind != CallKind.VOICE || _state.value.cameraEnabled
        rtc.createPeer(buildIceServers(extraServers), startCameraEnabled = startCamera)
        peerCreated = true
        _localVideo.value = rtc.localVideoTrack
    }

    private fun acquireCallAudioFocus() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.isSpeakerphoneOn = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .build()
            audioFocusRequest = req
            audio.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        }
    }

    private fun releaseCallAudioFocus() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.isSpeakerphoneOn = false
        audio.mode = AudioManager.MODE_NORMAL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audio.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(null)
        }
    }

    private fun buildIceServers(extraServers: List<PeerConnection.IceServer> = emptyList()): List<PeerConnection.IceServer> {
        val servers = mutableListOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        )
        val turnUrl = runCatching {
            com.example.BuildConfig::class.java.getField("WEBRTC_TURN_URL").get(null) as? String
        }.getOrNull().orEmpty().trim()
        if (turnUrl.isNotBlank()) {
            val turnUser = runCatching {
                com.example.BuildConfig::class.java.getField("WEBRTC_TURN_USERNAME").get(null) as? String
            }.getOrNull().orEmpty()
            val turnPass = runCatching {
                com.example.BuildConfig::class.java.getField("WEBRTC_TURN_CREDENTIAL").get(null) as? String
            }.getOrNull().orEmpty()
            val builder = PeerConnection.IceServer.builder(turnUrl)
            if (turnUser.isNotBlank()) builder.setUsername(turnUser)
            if (turnPass.isNotBlank()) builder.setPassword(turnPass)
            servers.add(builder.createIceServer())
        }
        servers.addAll(extraServers)
        return servers
    }

    fun startOutgoing(
        roomId: String,
        kind: CallKind,
        token: String,
        peerName: String,
        localUserId: String,
        peerUserId: String
    ) {
        pendingOffer = null
        peerCreated = false
        signalingConnected = false
        localDescriptionReady = false
        outgoingIceQueue.clear()
        acquireCallAudioFocus()
        val cameraOn = kind != CallKind.VOICE
        _state.value = CallUiState(
            callId = roomId,
            kind = kind,
            status = CallStatus.OUTGOING,
            cameraEnabled = cameraOn,
            participants = listOf(
                CallParticipant(localUserId, "You", isLocal = true, cameraEnabled = cameraOn),
                CallParticipant(peerUserId, peerName)
            )
        )
        // Video calls default to the loudspeaker because the phone is held away from the ear.
        if (kind != CallKind.VOICE) setAudioRoute(AudioRoute.SPEAKER)
        createPeerConnection()
        signaling.connect(roomId, token, listener)
    }

    fun listenIncoming(roomId: String, token: String, peerName: String, localUserId: String, peerUserId: String, kind: CallKind) {
        pendingOffer = null
        peerCreated = false
        signalingConnected = false
        localDescriptionReady = false
        outgoingIceQueue.clear()
        acquireCallAudioFocus()
        val cameraOn = kind != CallKind.VOICE
        _state.value = CallUiState(
            callId = roomId,
            kind = kind,
            status = CallStatus.INCOMING,
            cameraEnabled = cameraOn,
            participants = listOf(
                CallParticipant(localUserId, "You", isLocal = true, cameraEnabled = cameraOn),
                CallParticipant(peerUserId, peerName)
            )
        )
        if (kind != CallKind.VOICE) setAudioRoute(AudioRoute.SPEAKER)
        signaling.connect(roomId, token, listener)
    }

    fun acceptIncoming(iceServers: List<PeerConnection.IceServer> = emptyList()) {
        if (!peerCreated) {
            createPeerConnection(iceServers)
        }
        _state.value = _state.value.copy(status = CallStatus.CONNECTING)
        signaling.send("accept")
        pendingOffer?.let { offer ->
            pendingOffer = null
            answerOffer(offer)
        }
    }

    private fun answerOffer(sdpText: String) {
        if (!peerCreated) {
            createPeerConnection()
        }
        val offer = SessionDescription(SessionDescription.Type.OFFER, sdpText)
        rtc.setRemoteDescription(offer, {
            rtc.createAnswer({ answer ->
                rtc.setLocalDescription(answer, {
                    localDescriptionReady = true
                    signaling.send("answer", JSONObject().put("sdp", answer.description))
                    flushIceQueue()
                }) { error ->
                    _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = error)
                }
            }) { error ->
                _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = error)
            }
        }) { error ->
            _state.value = _state.value.copy(lastError = error, status = CallStatus.FAILED)
        }
    }

    fun rejectIncoming() {
        signaling.send("reject")
        end()
    }

    fun setMuted(muted: Boolean) {
        rtc.setMicrophoneEnabled(!muted)
        _state.value = _state.value.copy(micMuted = muted)
        signaling.send("participant-state", JSONObject().put("muted", muted))
    }

    fun setCameraEnabled(enabled: Boolean) {
        // Keep call state unchanged if the camera cannot be opened (permission revoked,
        // camera unavailable, or capture initialization failed).
        try {
            rtc.setCameraEnabled(enabled)
        } catch (error: Throwable) {
            _state.value = _state.value.copy(
                lastError = error.message ?: "Unable to start the camera"
            )
            return
        }
        // If user turns camera on during a voice call, treat the call as video from this point.
        val newKind = if (enabled && _state.value.kind == CallKind.VOICE) CallKind.VIDEO else _state.value.kind
        _state.value = _state.value.copy(
            cameraEnabled = enabled,
            kind = newKind,
            lastError = null,
            participants = _state.value.participants.map {
                if (it.isLocal) it.copy(cameraEnabled = enabled) else it
            }
        )
        signaling.send("participant-state", JSONObject().put("cameraEnabled", enabled))
        if (enabled) setAudioRoute(AudioRoute.SPEAKER)
        _localVideo.value = rtc.localVideoTrack
    }

    fun switchCamera() { rtc.switchCamera(); _state.value = _state.value.copy(frontCamera = !_state.value.frontCamera) }
    fun setAudioRoute(route: AudioRoute) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.isSpeakerphoneOn = route == AudioRoute.SPEAKER
        _state.value = _state.value.copy(audioRoute = route)
    }

    fun fail(message: String) {
        _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = message)
    }
    fun setMiniBarVisible(visible: Boolean) { _state.value = _state.value.copy(miniBarVisible = visible) }
    fun setScreenSharing(enabled: Boolean) { _state.value = _state.value.copy(screenSharing = enabled); signaling.send("screen-share-state", JSONObject().put("enabled", enabled)) }
    fun setCaptionsEnabled(enabled: Boolean) { _state.value = _state.value.copy(captionsEnabled = enabled) }
    fun sendReaction(emoji: String) { signaling.send("reaction", JSONObject().put("emoji", emoji.take(8))) }

    private fun sendIceCandidate(candidate: IceCandidate) {
        val payload = JSONObject()
            .put("sdpMid", candidate.sdpMid)
            .put("sdpMLineIndex", candidate.sdpMLineIndex)
            .put("candidate", candidate.sdp)
        if (signalingConnected && localDescriptionReady) {
            signaling.send("ice", payload)
        } else {
            synchronized(outgoingIceQueue) {
                outgoingIceQueue.add(payload)
            }
        }
    }

    private fun flushIceQueue() {
        if (!signalingConnected || !localDescriptionReady) return
        synchronized(outgoingIceQueue) {
            outgoingIceQueue.forEach { signaling.send("ice", it) }
            outgoingIceQueue.clear()
        }
    }

    private val listener = object : CallSignalingClient.Listener {
        override fun onEvent(event: JSONObject) {
            when (event.optString("type")) {
                "connected" -> {
                    signalingConnected = true
                    if (_state.value.status == CallStatus.OUTGOING) {
                        signaling.send("invite", JSONObject().put("kind", _state.value.kind.name.lowercase()))
                        rtc.createOffer({ offer ->
                            rtc.setLocalDescription(offer, {
                                localDescriptionReady = true
                                signaling.send("offer", JSONObject().put("sdp", offer.description).put("sdpType", "offer"))
                                flushIceQueue()
                            }) { error ->
                                _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = error)
                            }
                        }) { _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = it) }
                    }
                }
                "invite" -> {
                    val kind = runCatching { CallKind.valueOf(event.optString("kind", "voice").uppercase()) }.getOrDefault(CallKind.VOICE)
                    if (_state.value.status != CallStatus.CONNECTING && _state.value.status != CallStatus.CONNECTED) {
                        _state.value = _state.value.copy(kind = kind, status = CallStatus.INCOMING)
                    }
                }
                "participant-joined" -> {
                    val id = event.optString("userId")
                    val current = _state.value
                    if (id.isNotBlank() && current.participants.none { it.userId == id }) {
                        _state.value = current.copy(participants = current.participants + CallParticipant(id, event.optString("displayName", "Participant")))
                    }
                }
                "accept" -> {
                    val syncStart = event.optLong("acceptedAt", 0L).takeIf { it > 0L }
                    _state.value = _state.value.copy(
                        status = CallStatus.CONNECTING,
                        startedAtMillis = syncStart ?: _state.value.startedAtMillis
                    )
                }
                "reject", "end", "room-ended" -> _state.value = _state.value.copy(status = CallStatus.ENDED)
                "offer" -> {
                    val sdpText = event.optString("sdp")
                    if (sdpText.isBlank()) {
                        _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = "Caller sent an empty offer")
                    } else if (_state.value.status == CallStatus.INCOMING || (_state.value.status == CallStatus.CONNECTING && !peerCreated)) {
                        pendingOffer = sdpText
                    } else if (_state.value.status == CallStatus.CONNECTING) {
                        answerOffer(sdpText)
                    }
                }
                "answer" -> rtc.setRemoteDescription(SessionDescription(SessionDescription.Type.ANSWER, event.optString("sdp"))) {
                    _state.value = _state.value.copy(lastError = it)
                }
                "ice" -> rtc.addIceCandidate(IceCandidate(event.optString("sdpMid"), event.optInt("sdpMLineIndex"), event.optString("candidate")))
                "participant-state" -> {
                    val id = event.optString("userId")
                    _state.value = _state.value.copy(participants = _state.value.participants.map {
                        if (it.userId == id) it.copy(isMuted = event.optBoolean("muted", it.isMuted), cameraEnabled = event.optBoolean("cameraEnabled", it.cameraEnabled)) else it
                    })
                }
            }
        }
        override fun onClosed(reason: String) {
            signalingConnected = false
            if (_state.value.status != CallStatus.ENDED) _state.value = _state.value.copy(status = CallStatus.ENDED)
        }
        override fun onFailure(error: Throwable) {
            signalingConnected = false
            _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = error.message)
        }
    }

    fun end() {
        signaling.send("end")
        pendingOffer = null
        peerCreated = false
        signalingConnected = false
        localDescriptionReady = false
        outgoingIceQueue.clear()
        // Detach the on-screen renderers before the tracks are disposed.
        _localVideo.value = null
        _remoteVideo.value = null
        signaling.close()
        rtc.closePeer()
        releaseCallAudioFocus()
        _state.value = _state.value.copy(status = CallStatus.ENDED)
    }

    fun dispose() {
        signalingConnected = false
        localDescriptionReady = false
        outgoingIceQueue.clear()
        _localVideo.value = null
        _remoteVideo.value = null
        signaling.close()
        rtc.close()
        releaseCallAudioFocus()
    }
}
