package com.example.call

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription

/** Coordinates call lifecycle; transport, RTC media, and UI state remain independently testable. */
class CallController(
    context: Context,
    private val signaling: CallSignalingClient
) {
    private val _state = MutableStateFlow(CallUiState())
    private var activeCredentials: CallCredentials? = null
    val state: StateFlow<CallUiState> = _state.asStateFlow()
    private val rtc = WebRtcClient(context, ::sendIceCandidate) { connection ->
        if (connection == PeerConnection.PeerConnectionState.CONNECTED) {
            _state.value = _state.value.copy(status = CallStatus.CONNECTED, startedAtMillis = System.currentTimeMillis())
        } else if (connection == PeerConnection.PeerConnectionState.FAILED) {
            _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = "WebRTC connection failed")
        }
    }

    fun startOutgoing(credentials: CallCredentials, kind: CallKind, peerName: String) {
        if (!credentials.isValid()) {
            _state.value = CallUiState(
                callId = credentials.roomId,
                kind = kind,
                status = CallStatus.FAILED,
                lastError = "Call server returned incomplete or mismatched participant credentials"
            )
            signaling.close()
            rtc.closePeer()
            return
        }
        activeCredentials = credentials
        _state.value = CallUiState(
            callId = credentials.roomId, kind = kind, status = CallStatus.OUTGOING,
            participants = listOf(
                CallParticipant(credentials.userId, "You", isLocal = true),
                CallParticipant("pending", peerName)
            ),
            lastError = null
        )
        rtc.createPeer(listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()), enableVideo = kind != CallKind.VOICE)
        signaling.connect(credentials, listener)
    }

    /** Explicit retry entry point: callers must obtain a fresh room-bound token first. */
    fun retryOutgoing(credentials: CallCredentials, kind: CallKind, peerName: String) {
        if (_state.value.status != CallStatus.FAILED && _state.value.status != CallStatus.ENDED) return
        startOutgoing(credentials, kind, peerName)
    }

    private fun failCall(message: String) {
        signaling.close()
        rtc.closePeer()
        _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = message)
    }

    fun acceptIncoming(iceServers: List<PeerConnection.IceServer>) {
        rtc.createPeer(iceServers, enableVideo = _state.value.kind != CallKind.VOICE)
        _state.value = _state.value.copy(status = CallStatus.CONNECTING)
        signaling.send("accept")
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
        rtc.setCameraEnabled(enabled)
        _state.value = _state.value.copy(cameraEnabled = enabled)
        signaling.send("participant-state", JSONObject().put("cameraEnabled", enabled))
    }

    fun switchCamera() { rtc.switchCamera(); _state.value = _state.value.copy(frontCamera = !_state.value.frontCamera) }
    fun setAudioRoute(route: AudioRoute) { _state.value = _state.value.copy(audioRoute = route) }
    fun setMiniBarVisible(visible: Boolean) { _state.value = _state.value.copy(miniBarVisible = visible) }
    fun setScreenSharing(enabled: Boolean) { _state.value = _state.value.copy(screenSharing = enabled); signaling.send("screen-share-state", JSONObject().put("enabled", enabled)) }
    fun setCaptionsEnabled(enabled: Boolean) { _state.value = _state.value.copy(captionsEnabled = enabled) }
    fun sendReaction(emoji: String) { signaling.send("reaction", JSONObject().put("emoji", emoji.take(8))) }

    private fun sendIceCandidate(candidate: IceCandidate) {
        signaling.send("ice", JSONObject().put("sdpMid", candidate.sdpMid).put("sdpMLineIndex", candidate.sdpMLineIndex).put("candidate", candidate.sdp))
    }

    private val listener = object : CallSignalingClient.Listener {
        override fun onEvent(event: JSONObject) {
            when (event.optString("type")) {
                "connected" -> {
                    val expected = activeCredentials
                    val matches = expected != null &&
                        event.optString("roomId") == expected.roomId &&
                        event.optString("userId") == expected.userId &&
                        event.optString("participantId") == expected.participantId &&
                        event.optString("identity") == expected.identity
                    if (!matches) {
                        failCall("Call server returned incomplete or mismatched participant credentials")
                    } else if (_state.value.status == CallStatus.OUTGOING) {
                        signaling.send("invite", JSONObject().put("kind", _state.value.kind.name.lowercase()))
                        rtc.createOffer({ offer ->
                            rtc.setLocalDescription(offer) { error -> if (error != null) failCall(error) }
                            signaling.send("offer", JSONObject().put("sdp", offer.description).put("sdpType", "offer"))
                        }) { error -> failCall(error) }
                    }
                }
                "error" -> failCall(event.optString("message").ifBlank { "Call signaling rejected the credentials" })
                "invite" -> {
                    val kind = runCatching { CallKind.valueOf(event.optString("kind", "voice").uppercase()) }.getOrDefault(CallKind.VOICE)
                    _state.value = _state.value.copy(kind = kind, status = CallStatus.INCOMING)
                }
                "participant-joined" -> {
                    val id = event.optString("userId")
                    val current = _state.value
                    if (id.isNotBlank() && current.participants.none { it.userId == id }) {
                        _state.value = current.copy(participants = current.participants + CallParticipant(id, event.optString("displayName", "Participant")))
                    }
                }
                "accept" -> _state.value = _state.value.copy(status = CallStatus.CONNECTING)
                "reject", "end", "room-ended" -> _state.value = _state.value.copy(status = CallStatus.ENDED)
                "offer" -> {
                    if (_state.value.status == CallStatus.INCOMING) {
                        rtc.createPeer(listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()), enableVideo = _state.value.kind != CallKind.VOICE)
                        _state.value = _state.value.copy(status = CallStatus.CONNECTING)
                    }
                    val sdp = SessionDescription(SessionDescription.Type.OFFER, event.optString("sdp"))
                    rtc.setRemoteDescription(sdp) { _state.value = _state.value.copy(lastError = it) }
                    rtc.createAnswer({ answer ->
                        rtc.setLocalDescription(answer) { _state.value = _state.value.copy(lastError = it) }
                        signaling.send("answer", JSONObject().put("sdp", answer.description))
                    }) { _state.value = _state.value.copy(lastError = it) }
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
            if (_state.value.status != CallStatus.ENDED && _state.value.status != CallStatus.FAILED) {
                _state.value = _state.value.copy(status = CallStatus.FAILED, lastError = reason.ifBlank { "Call signaling closed before connection" })
            }
        }
        override fun onFailure(error: Throwable) { failCall(error.message ?: "Call signaling connection failed") }
    }

    fun end() {
        signaling.send("end")
        signaling.close()
        rtc.closePeer()
        activeCredentials = null
        _state.value = _state.value.copy(status = CallStatus.ENDED)
    }

    fun dispose() { activeCredentials = null; signaling.close(); rtc.close() }
}
