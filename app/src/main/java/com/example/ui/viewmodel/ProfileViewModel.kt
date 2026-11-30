package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthErrorMapper
import com.example.data.auth.AuthValidation
import com.example.data.firebase.FollowCounts
import com.example.data.firebase.OmniAuthRepository
import com.example.data.firebase.OmniBackendRepository
import com.example.data.firebase.OmniSocialRepository
import com.example.data.firebase.OmniStorageRepository
import com.example.data.model.FeedPost
import com.example.data.model.PostFormat
import com.example.data.model.UserProfile
import com.example.util.ImageCompressor
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ProfileMediaTab {
    MY_VIDEOS,
    PHOTOS,
    SAVED
}

data class ProfileUiState(
    val isSignedIn: Boolean = false,
    val isLoading: Boolean = true,
    val userProfile: UserProfile = UserProfile(),
    val selectedTab: ProfileMediaTab = ProfileMediaTab.MY_VIDEOS,
    val userVideos: List<FeedPost> = emptyList(),
    val userPhotos: List<FeedPost> = emptyList(),
    val savedPosts: List<FeedPost> = emptyList(),
    val postsCount: Int = 0,
    val followCounts: FollowCounts = FollowCounts(),
    val followListType: String? = null,
    val followUsers: List<UserProfile> = emptyList(),
    val isLoadingFollowList: Boolean = false,
    val followListError: String? = null,
    val isUploadingAvatar: Boolean = false,
    val isSaving: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
    val activePlayingVideo: FeedPost? = null,
    val isEditingProfile: Boolean = false
)

private data class TransientState(
    val isUploadingAvatar: Boolean = false,
    val isSaving: Boolean = false,
    val message: String? = null,
    val errorMessage: String? = null,
    val activePlayingVideo: FeedPost? = null,
    val isEditingProfile: Boolean = false,
    val followCounts: FollowCounts = FollowCounts(),
    val followListType: String? = null,
    val followUsers: List<UserProfile> = emptyList(),
    val isLoadingFollowList: Boolean = false,
    val followListError: String? = null
)

/** The signed-in user's own profile: data, posts, photo upload and edits. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(application: Application) : AndroidViewModel(application) {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val backendRepo = OmniBackendRepository(application)
    private val storageRepo = OmniStorageRepository(application)
    private val authRepo = OmniAuthRepository(application)
    private val socialRepo = OmniSocialRepository(application)

    private val selectedTab = MutableStateFlow(ProfileMediaTab.MY_VIDEOS)
    private val appForeground = MutableStateFlow(true)
    private val transient = MutableStateFlow(TransientState())

    /** Follows sign-in / sign-out, so the screen never shows a previous user's data. */
    private val uidFlow = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid.orEmpty()) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    private val profileFlow = uidFlow.flatMapLatest { uid ->
        if (uid.isBlank()) flowOf(null) else socialRepo.observeProfile(uid) { appForeground.value }
    }

    private val postsFlow = uidFlow.flatMapLatest { uid ->
        if (uid.isBlank()) flowOf(emptyList()) else backendRepo.observeUserPosts(uid) { appForeground.value }
    }

    val uiState: StateFlow<ProfileUiState> = combine(
        uidFlow,
        profileFlow,
        postsFlow,
        selectedTab,
        transient
    ) { uid, profile, postDocs, tab, t ->
        val posts = postDocs
            .sortedByDescending { it.createdAt?.time ?: 0L }
            .map { it.toFeedPost(currentUserId = uid) }
        val videos = posts.filter { post ->
            post.format == PostFormat.TUBE || post.videoDuration != null ||
                post.mediaUrls.any { it.endsWith(".mp4", ignoreCase = true) || it.contains("/video/") }
        }
        val photos = posts.filter { it.format == PostFormat.SNAP && it !in videos }
        ProfileUiState(
            isSignedIn = uid.isNotBlank(),
            isLoading = uid.isNotBlank() && profile == null,
            userProfile = profile ?: UserProfile(uid = uid),
            selectedTab = tab,
            userVideos = videos,
            userPhotos = photos,
            savedPosts = emptyList(),
            postsCount = posts.size,
            followCounts = t.followCounts,
            followListType = t.followListType,
            followUsers = t.followUsers,
            isLoadingFollowList = t.isLoadingFollowList,
            followListError = t.followListError,
            isUploadingAvatar = t.isUploadingAvatar,
            isSaving = t.isSaving,
            message = t.message,
            errorMessage = t.errorMessage,
            activePlayingVideo = t.activePlayingVideo,
            isEditingProfile = t.isEditingProfile
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProfileUiState())

    init {
        viewModelScope.launch {
            uidFlow.collect { uid -> refreshCounts(uid) }
        }
    }

    private suspend fun refreshCounts(uid: String = auth.currentUser?.uid.orEmpty()) {
        val counts = socialRepo.getFollowCounts(uid)
        transient.value = transient.value.copy(followCounts = counts)
    }

    fun onAppForegrounded(foreground: Boolean) { appForeground.value = foreground }

    fun openFollowList(type: String) {
        if (type != "followers" && type != "following") return
        val uid = auth.currentUser?.uid.orEmpty()
        if (uid.isBlank()) return
        transient.value = transient.value.copy(
            followListType = type,
            followUsers = emptyList(),
            isLoadingFollowList = true,
            followListError = null
        )
        viewModelScope.launch {
            val users = socialRepo.getFollowUsers(uid, type)
            transient.value = transient.value.copy(
                followUsers = users,
                isLoadingFollowList = false,
                followListError = if (users.isEmpty()) {
                    if (type == "followers") "No followers yet" else "You are not following anyone yet"
                } else null
            )
        }
    }

    fun closeFollowList() {
        transient.value = transient.value.copy(
            followListType = null,
            followUsers = emptyList(),
            isLoadingFollowList = false,
            followListError = null
        )
    }

    fun toggleFollowFromList(person: UserProfile) {
        if (person.uid.isBlank() || person.uid == auth.currentUser?.uid) return
        viewModelScope.launch {
            val result = if (person.is_following) socialRepo.unfollow(person.uid) else socialRepo.follow(person.uid)
            if (result.isSuccess) {
                refreshCounts()
                transient.value.followListType?.let(::openFollowList)
            } else {
                transient.value = transient.value.copy(
                    followListError = result.exceptionOrNull()?.localizedMessage ?: "Follow action failed"
                )
            }
        }
    }

    fun refresh() {
        viewModelScope.launch { refreshCounts() }
    }

    fun onTabSelected(tab: ProfileMediaTab) {
        selectedTab.value = tab
    }

    fun openVideoPlayer(post: FeedPost) {
        transient.value = transient.value.copy(activePlayingVideo = post)
        viewModelScope.launch {
            backendRepo.markPostViewed(post.id).onSuccess { count ->
                transient.value = transient.value.copy(activePlayingVideo = post.copy(viewCount = count))
            }
        }
    }

    fun closeVideoPlayer() {
        transient.value = transient.value.copy(activePlayingVideo = null)
    }

    fun toggleEditProfile(show: Boolean) {
        transient.value = transient.value.copy(isEditingProfile = show, errorMessage = null)
    }

    fun clearMessages() {
        transient.value = transient.value.copy(message = null, errorMessage = null)
    }

    /** Compresses the picked photo, uploads it to Cloudinary and saves the new URL on the profile. */
    fun uploadProfilePhoto(uri: Uri) {
        val uid = auth.currentUser?.uid ?: run {
            transient.value = transient.value.copy(errorMessage = "Log in to change your photo")
            return
        }
        viewModelScope.launch {
            transient.value = transient.value.copy(isUploadingAvatar = true, errorMessage = null, message = null)
            val result = ImageCompressor.compressForAvatar(getApplication(), uri)
                .mapCatching { compressed -> storageRepo.uploadProfilePhoto(compressed, uid).getOrThrow() }
                .mapCatching { url ->
                    // Cache-bust: the Cloudinary public ID is fixed for the profile image, so add a version to the URL.
                    val versioned = if (url.contains("?")) "$url&v=${System.currentTimeMillis()}" else "$url?v=${System.currentTimeMillis()}"
                    authRepo.updateUserProfile(avatarUrl = versioned).getOrThrow()
                }
            transient.value = transient.value.copy(
                isUploadingAvatar = false,
                message = if (result.isSuccess) "Profile photo updated" else null,
                errorMessage = result.exceptionOrNull()?.let { AuthErrorMapper.messageFor(it) }
            )
        }
    }

    fun removeProfilePhoto() {
        viewModelScope.launch {
            val result = authRepo.removeAvatar()
            transient.value = transient.value.copy(
                message = if (result.isSuccess) "Profile photo removed" else null,
                errorMessage = result.exceptionOrNull()?.let { AuthErrorMapper.messageFor(it) }
            )
        }
    }

    /** Saves the edit-profile form. Username changes go through the reservation transaction. */
    fun saveProfile(name: String, username: String, bio: String, privateAccount: Boolean, onDone: () -> Unit = {}) {
        val nameError = AuthValidation.nameError(name)
        val handleError = AuthValidation.handleError(username)
        val bioError = AuthValidation.bioError(bio)
        val firstError = nameError ?: handleError ?: bioError
        if (firstError != null) {
            transient.value = transient.value.copy(errorMessage = firstError)
            return
        }
        viewModelScope.launch {
            transient.value = transient.value.copy(isSaving = true, errorMessage = null, message = null)
            val current = uiState.value.userProfile
            val newHandle = AuthValidation.normalizeHandle(username)
            val result = runCatching {
                if (newHandle != current.username) authRepo.changeUsername(newHandle).getOrThrow()
                authRepo.updateUserProfile(
                    fullName = name.trim(),
                    bio = bio.trim(),
                    privateAccount = privateAccount
                ).getOrThrow()
            }
            transient.value = transient.value.copy(
                isSaving = false,
                isEditingProfile = if (result.isSuccess) false else transient.value.isEditingProfile,
                message = if (result.isSuccess) "Profile saved" else null,
                errorMessage = result.exceptionOrNull()?.let { AuthErrorMapper.messageFor(it) }
            )
            if (result.isSuccess) onDone()
        }
    }

    /** Kept for older callers. */
    fun updateProfileDetails(displayName: String, bio: String) {
        val p = uiState.value.userProfile
        saveProfile(displayName, p.username, bio, p.private_account)
    }

    fun validateHandle(raw: String) = authRepo.validateHandleInRealTime(raw)
}
