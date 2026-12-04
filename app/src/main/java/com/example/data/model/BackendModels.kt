package com.example.data.model

import java.util.Date

data class UserProfile(
    val uid: String = "",
    val email: String = "",
    val username: String = "",
    val full_name: String = "",
    val display_name: String = "",
    val dob: String = "",
    val avatar_url: String = "",
    val bio: String = "",
    val phone_number: String = "",
    val phone_or_email: String = "",
    val private_account: Boolean = false,
    val profile_views_count: Long = 0L,
    val is_following: Boolean = false,
    val created_at: Date? = null,
    val updated_at: Date? = null
) {
    fun getEffectiveDisplayName(): String = display_name.ifBlank { full_name.ifBlank { username.ifBlank { "Omni Creator" } } }
    fun getEffectivePhoneOrEmail(): String = phone_or_email.ifBlank { phone_number.ifBlank { email } }

    fun toAppUser(): User {
        return User(
            id = uid,
            username = if (username.startsWith("@")) username else "@$username",
            displayName = getEffectiveDisplayName(),
            avatarUrl = avatar_url,
            isVerified = true
        )
    }
}

data class UsernameReservation(
    val uid: String = "",
    val username: String = "",
    val created_at: Date? = null
)

data class UserLikeDocument(
    val postId: String = "",
    val likedAt: Date? = null
)

data class UserBookmarkDocument(
    val postId: String = "",
    val bookmarkedAt: Date? = null
)

data class OmniPostDocument(
    val postId: String = "",
    val uid: String = "",
    val authorName: String = "",
    val authorAvatarUrl: String = "",
    val authorHandle: String = "",
    val mediaUrl: String = "",
    val mediaType: String = "photo", // "video", "photo", "none"
    val thumbnailUrl: String = "",
    val cloudinaryPublicId: String = "",
    val mediaBytes: Long = 0L,
    val durationSeconds: Double? = null,
    val tags: List<String> = emptyList(),
    val caption: String = "",
    val title: String = "",
    val format: String = "SNAP", // "TUBE", "SNAP", "CHATTER", "FORUM"
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val sharesCount: Long = 0L,
    val viewsCount: Long = 0L,
    val createdAt: Date? = null,
    val updatedAt: Date? = null
) {
    fun toFeedPost(currentUserId: String? = null, likedPostIds: Set<String> = emptySet()): FeedPost {
        val parsedFormat = when (format.uppercase()) {
            "TUBE" -> PostFormat.TUBE
            "CHATTER" -> PostFormat.CHATTER
            "FORUM" -> PostFormat.FORUM
            else -> PostFormat.SNAP
        }
        val subCommunity = if (parsedFormat == PostFormat.FORUM) SubCommunities.fromTags(tags) else null

        return FeedPost(
            id = postId,
            author = User(
                id = uid,
                username = if (authorHandle.startsWith("@")) authorHandle else "@$authorHandle",
                displayName = authorName.ifBlank { authorHandle.ifBlank { "Omni User" } },
                avatarUrl = authorAvatarUrl,
                isVerified = true
            ),
            format = parsedFormat,
            community = subCommunity?.copy(iconUrl = authorAvatarUrl),
            title = title.ifBlank { null },
            body = caption,
            mediaUrls = if (mediaUrl.isNotBlank()) listOf(mediaUrl) else emptyList(),
            isVideo = mediaType.equals("video", ignoreCase = true) || parsedFormat == PostFormat.TUBE,
            thumbnailUrl = thumbnailUrl,
            videoDuration = durationSeconds?.takeIf { it > 0.0 }?.let { "${it.toInt()}s" },
            tags = if (subCommunity != null) tags - subCommunity.slug else tags,
            likeCount = likesCount.toInt(),
            commentCount = commentsCount.toInt(),
            repostCount = sharesCount.toInt(),
            shareCount = sharesCount.toInt(),
            viewCount = viewsCount,
            isLiked = likedPostIds.contains(postId),
            createdAt = "Just now"
        )
    }
}

data class OmniStoryDocument(
    val storyId: String = "",
    val uid: String = "",
    val authorName: String = "",
    val authorAvatarUrl: String = "",
    val authorHandle: String = "",
    val mediaUrl: String = "",
    val mediaType: String = "photo",
    val thumbnailUrl: String = "",
    val cloudinaryPublicId: String = "",
    val caption: String = "",
    val durationSeconds: Double? = null,
    val createdAt: Date? = null,
    val expiresAt: Date? = null
) {
    fun toStoryItem(): StoryItem {
        val created = createdAt?.time
        val timestampLabel = if (created == null) "Just now" else {
            val minutes = ((System.currentTimeMillis() - created).coerceAtLeast(0L) / 60_000L).toInt()
            if (minutes < 1) "Just now" else if (minutes < 60) "${minutes}m ago" else "${minutes / 60}h ago"
        }
        return StoryItem(
            id = storyId,
            user = User(
                id = uid,
                username = if (authorHandle.startsWith("@")) authorHandle else "@$authorHandle",
                displayName = authorName.ifBlank { authorHandle.ifBlank { "Bbiso User" } },
                avatarUrl = authorAvatarUrl
            ),
            previewImage = thumbnailUrl.ifBlank { mediaUrl },
            caption = caption,
            timestamp = timestampLabel,
            mediaUrl = mediaUrl,
            isVideo = mediaType == "video",
            durationSeconds = durationSeconds,
            expiresAt = expiresAt?.time
        )
    }
}

data class OmniChatPeer(
    val id: String = "",
    val uid: String = "",
    val name: String = "",
    val handle: String = "",
    val avatarUrl: String = ""
)

data class OmniChatDocument(
    val chatId: String = "",
    val participants: List<String> = emptyList(),
    val lastMessage: String = "",
    val updatedAt: Date? = null,
    val otherUser: OmniChatPeer? = null,
    val chatType: String = "direct",
    val groupName: String = "",
    val groupVisibility: String = "private",
    val participantCount: Int = 0
)

data class CallCredentials(
    val token: String,
    val roomId: String,
    val userId: String,
    val participantIds: List<String>,
    val kind: String
)

data class OmniChatMessageDocument(
    val messageId: String = "",
    val chatId: String = "",
    val senderUid: String = "",
    val text: String = "",
    val mediaUrl: String = "",
    val createdAt: Date? = null
)
