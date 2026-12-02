package com.example.call

data class CallCredentials(
    val roomId: String,
    val userId: String,
    val participantId: String,
    val identity: String,
    val token: String,
    val expiresInSeconds: Long
) {
    fun isValid(): Boolean =
        roomId.matches(Regex("[A-Za-z0-9_-]{8,80}")) &&
            userId.matches(Regex("[a-fA-F0-9]{24}")) &&
            participantId == userId && identity == userId &&
            token.isNotBlank() && expiresInSeconds > 0
}

enum class CallKind { VOICE, VIDEO, GROUP }
enum class CallStatus { IDLE, OUTGOING, INCOMING, CONNECTING, CONNECTED, ENDED, FAILED }
enum class AudioRoute { EARPIECE, SPEAKER, BLUETOOTH }

data class CallParticipant(
    val userId: String,
    val displayName: String,
    val avatarUrl: String = "",
    val isMuted: Boolean = false,
    val cameraEnabled: Boolean = true,
    val isSpeaking: Boolean = false,
    val isLocal: Boolean = false
)

data class CallUiState(
    val callId: String = "",
    val kind: CallKind = CallKind.VOICE,
    val status: CallStatus = CallStatus.IDLE,
    val participants: List<CallParticipant> = emptyList(),
    val startedAtMillis: Long? = null,
    val micMuted: Boolean = false,
    val cameraEnabled: Boolean = true,
    val frontCamera: Boolean = true,
    val audioRoute: AudioRoute = AudioRoute.EARPIECE,
    val miniBarVisible: Boolean = false,
    val screenSharing: Boolean = false,
    val captionsEnabled: Boolean = false,
    val lastError: String? = null
) {
    val isGroup: Boolean get() = kind == CallKind.GROUP || participants.size > 2
}
