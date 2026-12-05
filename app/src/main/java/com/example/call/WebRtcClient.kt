package com.example.call

import android.content.Context
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/** Owns local media and one peer connection. Signaling remains in CallSignalingClient. */
class WebRtcClient(
    private val context: Context,
    private val onIceCandidate: (IceCandidate) -> Unit,
    private val onConnectionState: (PeerConnection.PeerConnectionState) -> Unit
) {
    companion object {
        @Volatile
        private var sharedFactory: PeerConnectionFactory? = null
        private val sharedEgl: EglBase by lazy { EglBase.create() }

        /** EGL context shared by the encoder, decoder, camera capture and the on-screen video renderers. */
        fun eglBaseContext(): EglBase.Context = sharedEgl.eglBaseContext

        fun getOrCreateFactory(context: Context): PeerConnectionFactory {
            return sharedFactory ?: synchronized(this) {
                sharedFactory ?: run {
                    PeerConnectionFactory.initialize(
                        PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                            .createInitializationOptions()
                    )
                    PeerConnectionFactory.builder()
                        .setVideoEncoderFactory(DefaultVideoEncoderFactory(sharedEgl.eglBaseContext, true, true))
                        .setVideoDecoderFactory(DefaultVideoDecoderFactory(sharedEgl.eglBaseContext))
                        .createPeerConnectionFactory()
                        .also { sharedFactory = it }
                }
            }
        }
    }

    private val factory: PeerConnectionFactory = getOrCreateFactory(context)
    private var peer: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var remoteDescriptionSet = false
    private val pendingIceCandidates = mutableListOf<IceCandidate>()

    /** Called when the other person's video track arrives. May be invoked on a WebRTC thread. */
    var onRemoteVideoTrack: ((VideoTrack) -> Unit)? = null
    var onRemoteVideoTrackWithMid: ((String, VideoTrack) -> Unit)? = null
    private var iceGatheringCompleteCallback: (() -> Unit)? = null

    /** The local camera track, or null for voice-only calls. */
    val localVideoTrack: VideoTrack? get() = videoTrack

    fun createPeer(iceServers: List<PeerConnection.IceServer>, enableVideo: Boolean = true) {
        closePeer()
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        peer = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
            override fun onStandardizedIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
            override fun onConnectionChange(state: PeerConnection.PeerConnectionState) = onConnectionState(state)
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
                if (state == PeerConnection.IceGatheringState.COMPLETE) {
                    val callback = iceGatheringCompleteCallback
                    iceGatheringCompleteCallback = null
                    callback?.invoke()
                }
            }
            override fun onIceCandidate(candidate: IceCandidate) { this@WebRtcClient.onIceCandidate(candidate) }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
            override fun onAddStream(stream: org.webrtc.MediaStream) = Unit
            override fun onRemoveStream(stream: org.webrtc.MediaStream) = Unit
            override fun onDataChannel(channel: org.webrtc.DataChannel) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: org.webrtc.RtpReceiver, streams: Array<out org.webrtc.MediaStream>) = Unit
            override fun onTrack(transceiver: org.webrtc.RtpTransceiver) {
                val track = transceiver.receiver.track()
                if (track is VideoTrack) {
                    this@WebRtcClient.onRemoteVideoTrack?.invoke(track)
                    transceiver.mid?.let { mid -> this@WebRtcClient.onRemoteVideoTrackWithMid?.invoke(mid, track) }
                }
            }
        }) ?: error("Unable to create WebRTC peer connection")

        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        audioSource = factory.createAudioSource(audioConstraints)
        audioTrack = factory.createAudioTrack("bbiso-audio", audioSource).also {
            peer?.addTrack(it, listOf("bbiso-stream"))
        }
        if (enableVideo) startCamera()
    }

    private fun startCamera() {
        val enumerator = Camera2Enumerator(context)
        val cameraName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: enumerator.deviceNames.firstOrNull() ?: return
        val videoCapturer = enumerator.createCapturer(cameraName, null) as? CameraVideoCapturer ?: return
        capturer = videoCapturer
        textureHelper = SurfaceTextureHelper.create("BbisoCameraCapture", sharedEgl.eglBaseContext)
        videoSource = factory.createVideoSource(videoCapturer.isScreencast)
        videoCapturer.initialize(textureHelper, context.applicationContext, videoSource!!.capturerObserver)
        videoCapturer.startCapture(960, 540, 24)
        videoTrack = factory.createVideoTrack("bbiso-video", videoSource).also {
            peer?.addTrack(it, listOf("bbiso-stream"))
        }
    }

    fun createOffer(onSdp: (SessionDescription) -> Unit, onError: (String) -> Unit) {
        peer?.createOffer(sdpObserver(onSdp, onError), MediaConstraints())
            ?: onError("Peer connection is not ready")
    }

    fun createAnswer(onSdp: (SessionDescription) -> Unit, onError: (String) -> Unit) {
        peer?.createAnswer(sdpObserver(onSdp, onError), MediaConstraints())
            ?: onError("Peer connection is not ready")
    }

    fun setLocalDescription(sdp: SessionDescription, onError: (String) -> Unit) =
        setLocalDescription(sdp, {}, onError)

    fun setLocalDescription(sdp: SessionDescription, onSuccess: () -> Unit, onError: (String) -> Unit) {
        peer?.setLocalDescription(descriptionObserver(onSuccess, onError), sdp)
            ?: onError("Peer connection is not ready")
    }

    fun setRemoteDescription(sdp: SessionDescription, onError: (String) -> Unit) =
        setRemoteDescription(sdp, {}, onError)

    fun setRemoteDescription(sdp: SessionDescription, onSuccess: () -> Unit, onError: (String) -> Unit) {
        peer?.setRemoteDescription(descriptionObserver({
            remoteDescriptionSet = true
            pendingIceCandidates.toList().forEach { peer?.addIceCandidate(it) }
            pendingIceCandidates.clear()
            onSuccess()
        }, onError), sdp) ?: onError("Peer connection is not ready")
    }

    fun addIceCandidate(candidate: IceCandidate) {
        if (!remoteDescriptionSet) pendingIceCandidates.add(candidate)
        else peer?.addIceCandidate(candidate)
    }
    /** Wait until the local SDP includes gathered ICE candidates before sending it to the SFU. */
    fun waitForIceGathering(onComplete: () -> Unit) {
        if (peer?.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE) {
            onComplete()
        } else {
            iceGatheringCompleteCallback = onComplete
        }
    }

    fun localDescription(): SessionDescription? = peer?.localDescription

    /** Maps local WebRTC transceiver mids to the SFU publication names. */
    fun localTrackMids(): List<Pair<String, String>> =
        peer?.transceivers.orEmpty().mapNotNull { transceiver ->
            val track = transceiver.sender.track() ?: return@mapNotNull null
            val mid = transceiver.mid ?: return@mapNotNull null
            val name = when (track.kind()) {
                "audio" -> "audio"
                "video" -> "camera"
                else -> null
            }
            name?.let { mid to it }
        }

    fun setMicrophoneEnabled(enabled: Boolean) { audioTrack?.setEnabled(enabled) }
    fun setCameraEnabled(enabled: Boolean) { videoTrack?.setEnabled(enabled) }
    fun switchCamera() { capturer?.switchCamera(null) }

    private fun sdpObserver(onSuccess: (SessionDescription) -> Unit, onError: (String) -> Unit) =
        object : SdpObserver {
            override fun onCreateSuccess(description: SessionDescription) = onSuccess(description)
            override fun onSetSuccess() = Unit
            override fun onCreateFailure(error: String) = onError(error)
            override fun onSetFailure(error: String) = onError(error)
        }

    private fun descriptionObserver(onSuccess: () -> Unit, onError: (String) -> Unit) =
        object : SdpObserver {
            override fun onCreateSuccess(description: SessionDescription) = Unit
            override fun onSetSuccess() = onSuccess()
            override fun onCreateFailure(error: String) = onError(error)
            override fun onSetFailure(error: String) = onError(error)
        }

    fun closePeer() {
        remoteDescriptionSet = false
        iceGatheringCompleteCallback = null
        pendingIceCandidates.clear()
        try { capturer?.stopCapture() } catch (_: Exception) { }
        capturer?.dispose(); capturer = null
        textureHelper?.dispose(); textureHelper = null
        videoTrack?.dispose(); videoTrack = null
        videoSource?.dispose(); videoSource = null
        audioTrack?.dispose(); audioTrack = null
        audioSource?.dispose(); audioSource = null
        peer?.close(); peer?.dispose(); peer = null
    }

    fun close() {
        closePeer()
    }
}
