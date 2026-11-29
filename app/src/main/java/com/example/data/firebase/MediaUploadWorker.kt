package com.example.data.firebase

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.auth.FirebaseAuth
import java.util.UUID

/** Background uploads use Cloudinary; post records are written to MongoDB through the Cloudflare API. */
class MediaUploadWorker(
    private val context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        const val KEY_MEDIA_URI = "media_uri"
        const val KEY_IS_VIDEO = "is_video"
        const val KEY_FORMAT = "format"
        const val KEY_TITLE = "title"
        const val KEY_CAPTION = "caption"
        const val KEY_AUTHOR_HANDLE = "author_handle"
        const val KEY_AUTHOR_NAME = "author_name"
        const val KEY_AUTHOR_AVATAR = "author_avatar"
        const val KEY_UID = "uid"
        const val PROGRESS_KEY = "progress"
        const val STATUS_KEY = "status"
        const val RESULT_POST_ID = "post_id"
        const val RESULT_DOWNLOAD_URL = "download_url"

        fun enqueueUpload(
            context: Context, mediaUri: Uri, isVideo: Boolean, format: String,
            title: String?, caption: String, authorHandle: String, authorName: String,
            authorAvatar: String, uid: String
        ): UUID {
            val data = Data.Builder()
                .putString(KEY_MEDIA_URI, mediaUri.toString())
                .putBoolean(KEY_IS_VIDEO, isVideo)
                .putString(KEY_FORMAT, format)
                .putString(KEY_TITLE, title ?: "")
                .putString(KEY_CAPTION, caption)
                .putString(KEY_AUTHOR_HANDLE, authorHandle)
                .putString(KEY_AUTHOR_NAME, authorName)
                .putString(KEY_AUTHOR_AVATAR, authorAvatar)
                .putString(KEY_UID, uid)
                .build()
            val request = OneTimeWorkRequestBuilder<MediaUploadWorker>()
                .setInputData(data)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .addTag("bbiso_cloudinary_upload")
                .build()
            WorkManager.getInstance(context).enqueue(request)
            return request.id
        }
    }

    override suspend fun doWork(): Result {
        val mediaUri = inputData.getString(KEY_MEDIA_URI)?.let(Uri::parse) ?: return Result.failure()
        val isVideo = inputData.getBoolean(KEY_IS_VIDEO, true)
        val format = inputData.getString(KEY_FORMAT) ?: if (isVideo) "TUBE" else "SNAP"
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.failure()
        val caption = inputData.getString(KEY_CAPTION).orEmpty()
        return try {
            setProgress(workDataOf(PROGRESS_KEY to 0, STATUS_KEY to "Preparing secure Cloudinary upload"))
            val upload = CloudinaryUploadRepository(context).upload(
                uri = mediaUri,
                isVideo = isVideo,
                purpose = "post",
                onProgress = { percent ->
                    // Cloudinary progress callback is synchronous; best-effort WorkManager progress.
                    Log.d("BbisoUploadWorker", "Upload $percent%")
                }
            )
            setProgress(workDataOf(PROGRESS_KEY to 95, STATUS_KEY to "Saving post to Bbiso backend"))
            val post = com.example.data.model.OmniPostDocument(
                uid = uid,
                authorName = inputData.getString(KEY_AUTHOR_NAME) ?: "Bbiso Creator",
                authorAvatarUrl = inputData.getString(KEY_AUTHOR_AVATAR).orEmpty(),
                authorHandle = inputData.getString(KEY_AUTHOR_HANDLE) ?: "creator",
                mediaUrl = upload.secureUrl,
                mediaType = if (isVideo) "video" else "photo",
                thumbnailUrl = upload.thumbnailUrl,
                cloudinaryPublicId = upload.publicId,
                mediaBytes = upload.bytes,
                durationSeconds = upload.durationSeconds,
                caption = caption,
                title = inputData.getString(KEY_TITLE).orEmpty(),
                format = format
            )
            val saved = OmniBackendRepository(context).createPost(post).getOrThrow()
            setProgress(workDataOf(PROGRESS_KEY to 100, STATUS_KEY to "Published to Bbiso feed"))
            Result.success(workDataOf(RESULT_POST_ID to saved, RESULT_DOWNLOAD_URL to upload.secureUrl))
        } catch (e: Exception) {
            Log.e("BbisoUploadWorker", "Cloudinary upload failed: ${e.message}", e)
            Result.failure(workDataOf("error" to (e.localizedMessage ?: "Upload failed")))
        }
    }
}
