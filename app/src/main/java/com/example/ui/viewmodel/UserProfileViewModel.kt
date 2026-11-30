package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthErrorMapper
import com.example.data.firebase.FollowCounts
import com.example.data.firebase.OmniBackendRepository
import com.example.data.firebase.OmniSocialRepository
import com.example.data.model.FeedPost
import com.example.data.model.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UserProfileUiState(
    val isLoading: Boolean = true,
    val notFound: Boolean = false,
    val profile: UserProfile? = null,
    val isMe: Boolean = false,
    val isSignedIn: Boolean = false,
    val isFollowing: Boolean = false,
    val followBusy: Boolean = false,
    val counts: FollowCounts = FollowCounts(),
    val posts: List<FeedPost> = emptyList(),
    val canSeePosts: Boolean = true,
    val error: String? = null
)

private data class FollowUi(
    val isFollowing: Boolean = false,
    val busy: Boolean = false,
    val counts: FollowCounts = FollowCounts(),
    val error: String? = null,
    val loaded: Boolean = false
)

/** Someone else's profile, opened from a post, a story or people search. */
class UserProfileViewModel(application: Application, private val uid: String) : AndroidViewModel(application) {
    private val social = OmniSocialRepository(application)
    private val backend = OmniBackendRepository(application)
    private val follow = MutableStateFlow(FollowUi())
    private val profileLoaded = MutableStateFlow(false)

    private val profileFlow = social.observeProfile(uid).onEach { profileLoaded.value = true }
    private val postsFlow = if (uid.isBlank()) kotlinx.coroutines.flow.flowOf(emptyList()) else
        backend.observeUserPosts(uid).map { docs ->
            docs.sortedByDescending { it.createdAt?.time ?: 0L }.map { it.toFeedPost(currentUserId = social.currentUid) }
        }

    val uiState: StateFlow<UserProfileUiState> = combine(profileFlow, postsFlow, follow, profileLoaded) { profile, posts, f, loaded ->
        val me = social.currentUid
        val isMe = me != null && me == uid
        val private = profile?.private_account == true
        UserProfileUiState(
            isLoading = !loaded,
            notFound = loaded && profile == null,
            profile = profile,
            isMe = isMe,
            isSignedIn = me != null,
            isFollowing = f.isFollowing,
            followBusy = f.busy,
            counts = f.counts,
            posts = posts,
            canSeePosts = !private || isMe || f.isFollowing,
            error = f.error
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserProfileUiState())

    init {
        if (social.currentUid != null && social.currentUid != uid) {
            viewModelScope.launch { social.recordProfileView(uid) }
        }
        viewModelScope.launch {
            social.observeIsFollowing(uid).collect { following ->
                follow.value = follow.value.copy(isFollowing = following)
            }
        }
        viewModelScope.launch { refreshCounts() }
    }

    private suspend fun refreshCounts() {
        follow.value = follow.value.copy(counts = social.getFollowCounts(uid), loaded = true)
    }

    /** Optimistic follow / unfollow: the button flips instantly and rolls back if the write fails. */
    fun toggleFollow() {
        val current = follow.value
        if (current.busy) return
        val target = !current.isFollowing
        val delta = if (target) 1 else -1
        follow.value = current.copy(
            isFollowing = target,
            busy = true,
            error = null,
            counts = current.counts.copy(followers = (current.counts.followers + delta).coerceAtLeast(0))
        )
        viewModelScope.launch {
            val result = if (target) social.follow(uid) else social.unfollow(uid)
            if (result.isFailure) {
                follow.value = current.copy(busy = false, error = AuthErrorMapper.messageFor(result.exceptionOrNull()))
            } else {
                follow.value = follow.value.copy(busy = false)
                refreshCounts()
            }
        }
    }

    fun clearError() {
        follow.value = follow.value.copy(error = null)
    }
}
