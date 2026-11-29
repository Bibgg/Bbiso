package com.example.data.firebase

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.model.OmniPostDocument
import com.example.data.model.PostFormat
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

sealed interface UploadProgressState {
    object Idle : UploadProgressState
    data class Uploading(val progressPercent: Int, val bytesTransferred: Long, val totalBytes: Long) : UploadProgressState
    data class Completed(val downloadUrl: String, val mediaType: String, val storagePath: String) : UploadProgressState
    data class Error(val message: String) : UploadProgressState
}

sealed interface MediaPipelineResult {
    object Idle : MediaPipelineResult
    data class Uploading(val progressPercent: Int) : MediaPipelineResult
    /** Kept for UI compatibility; metadata is now saved to Render/MongoDB. */
    object SavingToFirestore : MediaPipelineResult
    data class Success(val postId: String, val permanentMediaUrl: String) : MediaPipelineResult
    data class Failed(val error: String) : MediaPipelineResult
}

/** All media bytes go to Cloudinary; all media metadata goes to Render + MongoDB. */
class OmniStorageRepository(
    private val context: Context,
    private val firestoreRepository: OmniFirestoreRepository = OmniFirestoreRepository(context),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private fun requireUserId(): String = auth.currentUser?.uid
        ?: throw IllegalStateException("Please sign in with Google before uploading")

    fun uploadMediaWithProgress(
        fileUri: Uri,
        isVideo: Boolean,
        customFilename: String? = null
    ): Flow<UploadProgressState> = channelFlow {
        trySend(UploadProgressState.Uploading(0, 0L, 0L))
        launch {
            try {
                requireUserId()
                val result = CloudinaryUploadRepository(context, auth).upload(
                    uri = fileUri,
                    isVideo = isVideo,
                    purpose = "post",
                    onProgress = { percent -> trySend(UploadProgressState.Uploading(percent, 0L, 0L)) }
                )
                trySend(UploadProgressState.Completed(result.secureUrl, if (isVideo) "video" else "photo", result.publicId))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { trySend(UploadProgressState.Error(e.localizedMessage ?: "Upload failed")) }
        }
    }

    suspend fun uploadAvatarSync(imageUri: Uri): Result<String> = try {
        requireUserId()
        Result.success(CloudinaryUploadRepository(context, auth).upload(imageUri, false, "avatar").secureUrl)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun uploadProfilePhoto(imageUri: Uri, uid: String): Result<String> = uploadAvatarSync(imageUri)

    fun uploadAndPublishPost(
        mediaUri: Uri?,
        isVideo: Boolean,
        format: PostFormat,
        title: String?,
        caption: String,
        authorHandle: String,
        authorName: String,
        authorAvatar: String,
        tags: List<String> = emptyList()
    ): Flow<MediaPipelineResult> = flow {
        try {
            val uid = requireUserId()
            var mediaUrl = ""
            var thumbnailUrl = ""
            var publicId = ""
            var bytes = 0L
            var duration: Double? = null
            if (mediaUri != null) {
                emit(MediaPipelineResult.Uploading(0))
                val uploaded = CloudinaryUploadRepository(context, auth).upload(
                    uri = mediaUri, isVideo = isVideo, purpose = "post",
                    onProgress = { percent -> Log.d("BbisoUpload", "Upload $percent%") }
                )
                mediaUrl = uploaded.secureUrl
                thumbnailUrl = uploaded.thumbnailUrl
                publicId = uploaded.publicId
                bytes = uploaded.bytes
                duration = uploaded.durationSeconds
            }
            emit(MediaPipelineResult.SavingToFirestore)
            val post = OmniPostDocument(
                uid = uid,
                authorName = authorName,
                authorAvatarUrl = authorAvatar,
                authorHandle = authorHandle,
                mediaUrl = mediaUrl,
                mediaType = if (mediaUri == null) "none" else if (isVideo) "video" else "photo",
                thumbnailUrl = thumbnailUrl,
                cloudinaryPublicId = publicId,
                mediaBytes = bytes,
                durationSeconds = duration,
                caption = caption,
                title = title ?: "",
                format = format.name,
                tags = tags
            )
            val saved = firestoreRepository.createPost(post)
            if (saved.isSuccess) emit(MediaPipelineResult.Success(saved.getOrThrow(), mediaUrl))
            else emit(MediaPipelineResult.Failed(saved.exceptionOrNull()?.localizedMessage ?: "Could not save post to Bbiso backend"))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { emit(MediaPipelineResult.Failed(e.localizedMessage ?: "Media upload failed")) }
    }

    fun uploadAndPublishStory(
        mediaUri: Uri,
        isVideo: Boolean,
        caption: String,
        authorHandle: String,
        authorName: String,
        authorAvatar: String
    ): Flow<MediaPipelineResult> = flow {
        try {
            val uid = requireUserId()
            emit(MediaPipelineResult.Uploading(0))
            val uploaded = CloudinaryUploadRepository(context, auth).upload(
                uri = mediaUri, isVideo = isVideo, purpose = "story",
                onProgress = { percent -> Log.d("BbisoUpload", "Story upload $percent%") }
            )
            val expiry = uploaded.expiresAt ?: throw IllegalStateException("Cloudinary did not return story expiry")
            emit(MediaPipelineResult.SavingToFirestore)
            val story = com.example.data.model.OmniStoryDocument(
                uid = uid,
                authorName = authorName,
                authorAvatarUrl = authorAvatar,
                authorHandle = authorHandle,
                mediaUrl = uploaded.secureUrl,
                mediaType = if (isVideo) "video" else "photo",
                thumbnailUrl = uploaded.thumbnailUrl,
                cloudinaryPublicId = uploaded.publicId,
                caption = caption,
                durationSeconds = uploaded.durationSeconds,
                expiresAt = com.google.firebase.Timestamp(java.util.Date(expiry * 1000L))
            )
            val saved = firestoreRepository.createStory(story)
            if (saved.isSuccess) emit(MediaPipelineResult.Success(saved.getOrThrow(), uploaded.secureUrl))
            else emit(MediaPipelineResult.Failed(saved.exceptionOrNull()?.localizedMessage ?: "Could not save story to Bbiso backend"))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { emit(MediaPipelineResult.Failed(e.localizedMessage ?: "Story upload failed")) }
    }
}
