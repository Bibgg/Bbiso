package com.example.call

import android.content.Context
import android.media.AudioManager
import com.example.data.firebase.OmniBackendRepository
import com.example.data.firebase.GroupCallSession
import com.example.data.firebase.SfuCallParticipant
import com.example.data.firebase.SfuTrackPublication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class GroupCallUiState(
    val call: CallUiState = CallUiState(kind = CallKind.GROUP),
    val localVideo: VideoTrack? = null,
    val remoteVideos: Map<String, VideoTrack> = emptyMap(),
    val isHost: Boolean = false
)

/**
 * One native WebRTC PeerConnection per phone, connected to Cloudflare Realtime SFU.
 * The SFU forwards tracks; this controller only handles authenticated REST signaling.
 */
class GroupCallController(
    private val context: Context,
    private val repository: OmniBackendRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val negotiationMutex = Mutex()
    private val _state = MutableStateFlow(GroupCallUiState())
    val state: StateFlow<GroupCallUiState> = _state.asStateFlow()

    private var rtc: WebRtcClient? = null
    private var session: GroupCallSession? = null
    private var pollJob: Job? = null
    private val subscribed = mutableSetOf<String>()
    private val remoteVideoOwners = mutableMapOf<String, String>()
    private var closed = false

    fun start(chatId: String, isVideo: Boolean) {
        if (session != null || closed) return
        scope.launch {
            try {
                _state.value = _state.value.copy(call = _state.value.call.copy(
                    kind = CallKind.GROUP,
                    status = CallStatus.CONNECTING,
                    lastError = null
                ))
                val created = repository.createGroupCallSession(chatId, if (isVideo) "video" else "voice").getOrThrow()
                session = created
                _state.value = _state.value.copy(isHost = created.hostId == created.userId)

                val iceServers = (created.iceServers.ifEmpty { listOf("stun:stun.cloudflare.com:3478") })
                    .map { PeerConnection.IceServer.builder(it).createIceServer() }
                val client = WebRtcClient(context, {}, ::onPeerConnectionState)
                rtc = client
                client.onRemoteVideoTrackWithMid = { mid, track ->
                    val ownerId = remoteVideoOwners[mid] ?: return@onRemoteVideoTrackWithMid
                    scope.launch {
                        _state.value = _state.value.copy(remoteVideos = _state.value.remoteVideos + (ownerId to track))
                    }
                }
                client.createPeer(iceServers, enableVideo = isVideo)
                _state.value = _state.value.copy(localVideo = client.localVideoTrack)

                val offer = createOffer(client)
                setLocalDescription(client, offer)
                awaitIceGathering(client)
                val localSdp = client.localDescription()?.description
                    ?: throw IllegalStateException("Local WebRTC offer is unavailable")
                val mids = client.localTrackMids()
                if (mids.none { it.second == "audio" }) throw IllegalStateException("Microphone track was not created")
                val published = repository.publishGroupCallTracks(chatId, created.sessionId, localSdp, mids).getOrThrow()
                setRemoteDescription(client, SessionDescription(SessionDescription.Type.ANSWER, published.sdp))

                _state.value = _state.value.copy(call = _state.value.call.copy(
                    callId = created.roomId,
                    kind = CallKind.GROUP,
                    status = CallStatus.CONNECTING,
                    participants = toUiParticipants(created.participants, created.userId)
                ))
                pollJob = scope.launch { monitorRoom(chatId, created) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(call = _state.value.call.copy(
                    status = CallStatus.FAILED,
                    lastError = error.message ?: "Could not join the group call"
                ))
            }
        }
    }

    private fun onPeerConnectionState(connection: PeerConnection.PeerConnectionState) {
        when (connection) {
            PeerConnection.PeerConnectionState.CONNECTED -> {
                val started = _state.value.call.startedAtMillis ?: System.currentTimeMillis()
                _state.value = _state.value.copy(call = _state.value.call.copy(
                    status = CallStatus.CONNECTED,
                    startedAtMillis = started
                ))
            }
            PeerConnection.PeerConnectionState.FAILED -> {
                _state.value = _state.value.copy(call = _state.value.call.copy(
                    status = CallStatus.FAILED,
                    lastError = "WebRTC connection failed. Check your network and try again."
                ))
            }
            else -> Unit
        }
    }

    private suspend fun monitorRoom(chatId: String, created: GroupCallSession) {
        while (scope.isActive && !closed) {
            val rosterResult = repository.getGroupCallRoster(chatId)
            val roster = rosterResult.getOrNull()
            if (roster != null) {
                _state.value = _state.value.copy(
                    isHost = roster.hostId == created.userId,
                    call = _state.value.call.copy(participants = toUiParticipants(roster.participants, created.userId))
                )
                val available = roster.participants
                    .filter { it.userId != created.userId && it.sessionId.isNotBlank() }
                    .flatMap { participant ->
                        participant.publishedTracks.map { publication ->
                            Triple(participant, publication, publication.sessionId + ":" + publication.trackName)
                        }
                    }
                    .filter { it.third !in subscribed && it.second.trackName in setOf("audio", "camera") }

                if (available.isNotEmpty()) {
                    negotiationMutex.withLock {
                        val currentRtc = rtc ?: return@withLock
                        val fresh = available.filter { it.third !in subscribed }
                        if (fresh.isNotEmpty()) {
                            val publications = fresh.map { (_, publication, _) -> publication }
                            val negotiation = repository.subscribeGroupCallTracks(chatId, created.sessionId, publications).getOrThrow()
                            val accepted = negotiation.tracks.filter { it.errorCode == null && it.mid.isNotBlank() }
                            accepted.forEach { remote ->
                                val publisher = fresh.firstOrNull { (_, publication, _) ->
                                    publication.sessionId == remote.sessionId && publication.trackName == remote.trackName
                                }?.first
                                if (publisher != null) remoteVideoOwners[remote.mid] = publisher.userId
                            }
                            setRemoteDescription(currentRtc, SessionDescription(SessionDescription.Type.OFFER, negotiation.sdp))
                            val answer = createAnswer(currentRtc)
                            setLocalDescription(currentRtc, answer)
                            awaitIceGathering(currentRtc)
                            val answerSdp = currentRtc.localDescription()?.description
                                ?: throw IllegalStateException("Local subscription answer is unavailable")
                            repository.renegotiateGroupCall(chatId, created.sessionId, answerSdp).getOrThrow()
                            fresh.forEach { (_, _, key) -> subscribed.add(key) }
                        }
                    }
                }
            } else if (rosterResult.exceptionOrNull()?.message?.contains("active call", ignoreCase = true) == true) {
                _state.value = _state.value.copy(call = _state.value.call.copy(
                    status = CallStatus.ENDED,
                    lastError = "The group call has ended"
                ))
                cleanupRtc()
                return
            }
            delay(2_500)
        }
    }

    private fun toUiParticipants(items: List<SfuCallParticipant>, localUserId: String): List<CallParticipant> =
        items.map { participant ->
            CallParticipant(
                userId = participant.userId,
                displayName = if (participant.userId == localUserId) "You" else participant.name,
                avatarUrl = participant.avatarUrl,
                isLocal = participant.userId == localUserId
            )
        }

    private suspend fun createOffer(client: WebRtcClient): SessionDescription =
        suspendCancellableCoroutine { continuation ->
            client.createOffer(
                { if (continuation.isActive) continuation.resume(it) },
                { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) }
            )
        }

    private suspend fun createAnswer(client: WebRtcClient): SessionDescription =
        suspendCancellableCoroutine { continuation ->
            client.createAnswer(
                { if (continuation.isActive) continuation.resume(it) },
                { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) }
            )
        }

    private suspend fun setLocalDescription(client: WebRtcClient, description: SessionDescription) {
        suspendCancellableCoroutine<Unit> { continuation ->
            client.setLocalDescription(
                description,
                { if (continuation.isActive) continuation.resume(Unit) },
                { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) }
            )
        }
    }

    private suspend fun setRemoteDescription(client: WebRtcClient, description: SessionDescription) {
        suspendCancellableCoroutine<Unit> { continuation ->
            client.setRemoteDescription(
                description,
                { if (continuation.isActive) continuation.resume(Unit) },
                { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) }
            )
        }
    }

    private suspend fun awaitIceGathering(client: WebRtcClient) {
        withTimeout(15_000) {
            suspendCancellableCoroutine<Unit> { continuation ->
                client.waitForIceGathering {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        rtc?.setMicrophoneEnabled(!muted)
        _state.value = _state.value.copy(call = _state.value.call.copy(micMuted = muted))
    }

    fun setCameraEnabled(enabled: Boolean) {
        rtc?.setCameraEnabled(enabled)
        _state.value = _state.value.copy(call = _state.value.call.copy(cameraEnabled = enabled))
    }

    fun switchCamera() {
        rtc?.switchCamera()
        _state.value = _state.value.copy(call = _state.value.call.copy(frontCamera = !_state.value.call.frontCamera))
    }

    fun setAudioRoute(route: AudioRoute) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.isSpeakerphoneOn = route == AudioRoute.SPEAKER
        _state.value = _state.value.copy(call = _state.value.call.copy(audioRoute = route))
    }

    fun leave() {
        if (closed) return
        closed = true
        pollJob?.cancel()
        scope.launch {
            session?.let { repository.leaveGroupCall(it.chatId) }
            cleanupRtc()
            _state.value = _state.value.copy(call = _state.value.call.copy(status = CallStatus.ENDED))
        }
    }

    fun endForEveryone() {
        if (closed) return
        closed = true
        pollJob?.cancel()
        scope.launch {
            session?.let { repository.endGroupCallForEveryone(it.chatId) }
            cleanupRtc()
            _state.value = _state.value.copy(call = _state.value.call.copy(status = CallStatus.ENDED))
        }
    }

    private fun cleanupRtc() {
        pollJob?.cancel()
        pollJob = null
        _state.value = _state.value.copy(localVideo = null, remoteVideos = emptyMap())
        rtc?.close()
        rtc = null
    }

    fun dispose() {
        if (!closed && session != null) leave()
        else cleanupRtc()
        scope.launch {
            delay(300)
            scope.coroutineContext[Job]?.cancel()
        }
    }
}
