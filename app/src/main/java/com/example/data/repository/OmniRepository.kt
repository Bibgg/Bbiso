package com.example.data.repository

import com.example.data.model.Comment
import com.example.data.model.Community
import com.example.data.model.FeedPost
import com.example.data.model.PostFormat
import com.example.data.model.StoryItem
import com.example.data.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * UI state holder only. It starts empty: real posts and stories are loaded from
 * the Bbiso API (MongoDB). No demo accounts, posts, stories, media URLs or
 * engagement counters are seeded here.
 */
class OmniRepository {

    private val guestUser = User(
        id = "",
        username = "guest",
        displayName = "Guest",
        avatarUrl = "",
        isVerified = false,
        karmaScore = 0
    )

    private val _postsFlow = MutableStateFlow<List<FeedPost>>(emptyList())
    val postsFlow: StateFlow<List<FeedPost>> = _postsFlow.asStateFlow()

    private val _storiesFlow = MutableStateFlow<List<StoryItem>>(emptyList())
    val storiesFlow: StateFlow<List<StoryItem>> = _storiesFlow.asStateFlow()

    fun getCurrentUser(): User = guestUser
    fun getCommunities(): List<Community> = emptyList()

    fun toggleLike(postId: String) {
        _postsFlow.value = _postsFlow.value.map { post ->
            if (post.id == postId) {
                val newLiked = !post.isLiked
                val newCount = if (newLiked) post.likeCount + 1 else (post.likeCount - 1).coerceAtLeast(0)
                post.copy(isLiked = newLiked, likeCount = newCount)
            } else post
        }
    }

    fun castVote(postId: String, direction: Int) {
        _postsFlow.value = _postsFlow.value.map { post ->
            if (post.id == postId) {
                val currentVote = post.userVote
                val newVote = if (currentVote == direction) 0 else direction
                val upvoteDiff = when {
                    newVote == 1 && currentVote != 1 -> 1
                    newVote != 1 && currentVote == 1 -> -1
                    else -> 0
                }
                val downvoteDiff = when {
                    newVote == -1 && currentVote != -1 -> 1
                    newVote != -1 && currentVote == -1 -> -1
                    else -> 0
                }
                post.copy(
                    userVote = newVote,
                    upvoteCount = (post.upvoteCount + upvoteDiff).coerceAtLeast(0),
                    downvoteCount = (post.downvoteCount + downvoteDiff).coerceAtLeast(0)
                )
            } else post
        }
    }

    fun toggleBookmark(postId: String) {
        _postsFlow.value = _postsFlow.value.map { post ->
            if (post.id == postId) post.copy(isBookmarked = !post.isBookmarked) else post
        }
    }

    fun toggleVideoMute(postId: String) {
        _postsFlow.value = _postsFlow.value.map { post ->
            if (post.id == postId) post.copy(isMuted = !post.isMuted) else post
        }
    }

    fun toggleVideoPlay(postId: String) {
        _postsFlow.value = _postsFlow.value.map { post ->
            if (post.id == postId) {
                post.copy(isPlaying = !post.isPlaying)
            } else {
                if (post.isPlaying) post.copy(isPlaying = false) else post
            }
        }
    }

    fun syncUserInteractions(likedIds: Set<String>, bookmarkedIds: Set<String>) {
        _postsFlow.value = _postsFlow.value.map { post ->
            post.copy(
                isLiked = likedIds.contains(post.id) || post.isLiked,
                isBookmarked = bookmarkedIds.contains(post.id) || post.isBookmarked
            )
        }
    }

    fun repost(postId: String) {
        _postsFlow.value = _postsFlow.value.map { post ->
            if (post.id == postId) post.copy(repostCount = post.repostCount + 1) else post
        }
    }

    fun addComment(postId: String, parentId: String?, content: String) {
        val newComment = Comment(
            id = "c_${UUID.randomUUID().toString().take(6)}",
            author = guestUser,
            text = content,
            timestamp = "Just now",
            upvotes = 0,
            userVote = 0,
            depth = if (parentId != null) 1 else 0
        )
        _postsFlow.value = _postsFlow.value.map { post ->
            if (post.id == postId) {
                val updatedComments = post.comments + newComment
                post.copy(comments = updatedComments, commentCount = post.commentCount + 1)
            } else post
        }
    }

    fun createPost(
        format: PostFormat,
        title: String?,
        body: String,
        mediaUrls: List<String>,
        community: Community?,
        tags: List<String>
    ): FeedPost {
        val newPost = FeedPost(
            id = "post_${format.name.lowercase()}_${UUID.randomUUID().toString().take(6)}",
            author = guestUser,
            format = format,
            community = community,
            title = title,
            body = body,
            mediaUrls = mediaUrls,
            videoDuration = null,
            tags = tags,
            likeCount = 0,
            isLiked = false,
            userVote = 0,
            upvoteCount = 0,
            isPlaying = false,
            isMuted = false,
            createdAt = "Just now"
        )
        _postsFlow.value = listOf(newPost) + _postsFlow.value
        return newPost
    }
}
