package com.example.data.firebase

import android.content.Context
import com.example.data.model.OmniChatDocument
import com.example.data.model.OmniChatMessageDocument
import com.example.data.model.OmniPostDocument
import com.example.data.model.OmniStoryDocument
import com.example.data.model.UserProfile
import com.example.data.model.Comment
import com.example.data.model.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale

data class ChatSearchUser(val id: String, val uid: String, val name: String, val handle: String, val avatarUrl: String)
data class GroupChatResult(val id: String, val name: String, val visibility: String, val participantCount: Int, val inviteCode: String = "")
data class UserInteractionSets(val likedPostIds: Set<String>, val bookmarkedPostIds: Set<String>)

data class SfuTrackPublication(
    val mid: String,
    val sessionId: String,
    val trackName: String,
    val errorCode: Int? = null,
    val errorDescription: String = ""
)
data class SfuCallParticipant(
    val userId: String,
    val name: String,
    val avatarUrl: String,
    val sessionId: String,
    val isHost: Boolean,
    val publishedTracks: List<SfuTrackPublication>
)
data class GroupCallSession(
    val chatId: String,
    val roomId: String,
    val sessionId: String,
    val userId: String,
    val hostId: String,
    val kind: String,
    val iceServers: List<String>,
    val participants: List<SfuCallParticipant>
)
data class GroupCallRoster(
    val roomId: String,
    val kind: String,
    val hostId: String,
    val participants: List<SfuCallParticipant>
)
data class SfuNegotiationResult(
    val sdpType: String,
    val sdp: String,
    val tracks: List<SfuTrackPublication>,
    val partial: Boolean = false
)

data class UserRestoreData(
    val profile: UserProfile?,
    val posts: List<OmniPostDocument>,
    val likedPostIds: Set<String>,
    val bookmarkedPostIds: Set<String>
)

/**
 * Compatibility facade for the UI while all persistence is handled by Cloudflare + MongoDB.
 * There are no Firestore SDK calls in this repository.
 */
class OmniBackendRepository(private val context: Context) {
    companion object {
        @Volatile private var processForeground = true
        fun setAppForegrounded(foreground: Boolean) { processForeground = foreground }
    }

    private val api = BbisoApiClient(context)

    private fun date(value: JSONObject, key: String): Date? {
        val raw = value.optString(key)
        if (raw.isBlank() || raw == "null") return null
        val parsed = try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSX", Locale.US).parse(raw)
        } catch (_: Exception) {
            try { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssX", Locale.US).parse(raw) } catch (_: Exception) { null }
        }
        return parsed?.let { it }
    }

    private fun profile(json: JSONObject): UserProfile = UserProfile(
        uid = json.optString("uid", json.optString("id")),
        email = json.optString("email"),
        username = json.optString("username", json.optString("handle")),
        full_name = json.optString("name"),
        display_name = json.optString("name"),
        dob = json.optString("dob"),
        avatar_url = json.optString("avatarUrl"),
        bio = json.optString("bio"),
        phone_number = json.optString("phoneNumber"),
        phone_or_email = json.optString("email"),
        private_account = json.optBoolean("privateAccount", false),
        profile_views_count = json.optLong("profileViewsCount")
    )

    private fun post(json: JSONObject): OmniPostDocument = OmniPostDocument(
        postId = json.optString("postId", json.optString("id", json.optString("_id"))),
        uid = json.optString("uid", json.optString("authorUid")),
        authorName = json.optString("authorName"),
        authorAvatarUrl = json.optString("authorAvatarUrl"),
        authorHandle = json.optString("authorHandle"),
        mediaUrl = json.optString("mediaUrl"),
        mediaType = json.optString("mediaType", "none"),
        thumbnailUrl = json.optString("thumbnailUrl"),
        cloudinaryPublicId = json.optString("cloudinaryPublicId"),
        mediaBytes = json.optLong("mediaBytes"),
        durationSeconds = if (json.isNull("durationSeconds")) null else json.optDouble("durationSeconds"),
        tags = json.optJSONArray("tags").strings(),
        caption = json.optString("caption"),
        title = json.optString("title"),
        format = json.optString("format", "SNAP"),
        likesCount = json.optLong("likesCount"),
        commentsCount = json.optLong("commentsCount"),
        sharesCount = json.optLong("sharesCount"),
        viewsCount = json.optLong("viewsCount"),
        createdAt = date(json, "createdAt"),
        updatedAt = date(json, "updatedAt")
    )

    private fun story(json: JSONObject): OmniStoryDocument = OmniStoryDocument(
        storyId = json.optString("storyId", json.optString("id", json.optString("_id"))),
        uid = json.optString("uid", json.optString("authorUid")),
        authorName = json.optString("authorName"),
        authorAvatarUrl = json.optString("authorAvatarUrl"),
        authorHandle = json.optString("authorHandle"),
        mediaUrl = json.optString("mediaUrl"),
        mediaType = json.optString("mediaType", "photo"),
        thumbnailUrl = json.optString("thumbnailUrl"),
        cloudinaryPublicId = json.optString("cloudinaryPublicId"),
        caption = json.optString("caption"),
        durationSeconds = if (json.isNull("durationSeconds")) null else json.optDouble("durationSeconds"),
        createdAt = date(json, "createdAt"),
        expiresAt = date(json, "expiresAt")
    )

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }

    private fun parseComment(item: JSONObject): Comment {
        val handle = item.optString("authorHandle")
        return Comment(
            id = item.optString("id", item.optString("_id")),
            author = User(
                id = item.optString("authorUid"),
                username = if (handle.startsWith("@")) handle else "@$handle",
                displayName = item.optString("authorName", "Bbiso User"),
                avatarUrl = item.optString("authorAvatarUrl")
            ),
            text = item.optString("body"),
            timestamp = date(item, "createdAt")?.let { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(it) } ?: "Just now"
        )
    }

    private suspend fun list(path: String): List<JSONObject> {
        val items = api.publicRequest(path).optJSONArray("items") ?: JSONArray()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }
    }

    fun observeUserProfile(userId: String, isForeground: () -> Boolean = { processForeground }): Flow<UserProfile?> = flow {
        while (true) {
            if (isForeground()) try {
                val json = api.request("/api/users/$userId").optJSONObject("user")
                emit(if (json == null) null else profile(json))
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last profile */ }
            delay(25_000)
        }
    }

    suspend fun getUserProfile(userId: String): UserProfile? = try {
        api.request("/api/users/$userId").optJSONObject("user")?.let(::profile)
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    fun observePosts(formatFilter: String? = null, isForeground: () -> Boolean = { processForeground }): Flow<List<OmniPostDocument>> = flow {
        while (true) {
            if (isForeground()) try {
                val path = if (formatFilter.isNullOrBlank()) "/api/posts" else "/api/posts?format=$formatFilter"
                emit(list(path).map(::post))
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last successful feed */ }
            delay(25_000)
        }
    }

    fun observeUserPosts(userId: String, isForeground: () -> Boolean = { processForeground }): Flow<List<OmniPostDocument>> = flow {
        while (true) {
            if (isForeground()) try { emit(list("/api/posts?uid=$userId").map(::post)) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last posts */ }
            delay(25_000)
        }
    }

    fun observeStories(isForeground: () -> Boolean = { processForeground }): Flow<List<OmniStoryDocument>> = flow {
        while (true) {
            if (isForeground()) try { emit(list("/api/stories").map(::story).filter { (it.expiresAt?.time ?: 0L) > System.currentTimeMillis() }) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last stories */ }
            delay(25_000)
        }
    }

    suspend fun createStory(story: OmniStoryDocument): Result<String> = try {
        val body = JSONObject()
            .put("mediaUrl", story.mediaUrl)
            .put("mediaType", story.mediaType)
            .put("thumbnailUrl", story.thumbnailUrl)
            .put("cloudinaryPublicId", story.cloudinaryPublicId)
            .put("caption", story.caption)
            .put("durationSeconds", story.durationSeconds ?: JSONObject.NULL)
            .put("expiresAt", (story.expiresAt?.time ?: (System.currentTimeMillis() + 86_400_000L)) / 1000L)
        val item = api.request("/api/stories", "POST", body).optJSONObject("item")
        Result.success(item?.optString("id").orEmpty().ifBlank { item?.optString("storyId").orEmpty() })
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun restoreUserData(userId: String): UserRestoreData {
        val data = api.request("/api/users/me/interactions")
        val likes = data.optJSONArray("likedPostIds").strings().toSet()
        val bookmarks = data.optJSONArray("bookmarkedPostIds").strings().toSet()
        val posts = try { list("/api/posts?uid=$userId").map(::post) } catch (_: Exception) { emptyList() }
        return UserRestoreData(getUserProfile(userId), posts, likes, bookmarks)
    }

    suspend fun createPost(post: OmniPostDocument): Result<String> = try {
        val body = JSONObject()
            .put("mediaUrl", post.mediaUrl)
            .put("mediaType", post.mediaType)
            .put("thumbnailUrl", post.thumbnailUrl)
            .put("cloudinaryPublicId", post.cloudinaryPublicId)
            .put("mediaBytes", post.mediaBytes)
            .put("durationSeconds", post.durationSeconds ?: JSONObject.NULL)
            .put("caption", post.caption)
            .put("title", post.title)
            .put("format", post.format)
            .put("tags", JSONArray(post.tags))
        val item = api.request("/api/posts", "POST", body).optJSONObject("item")
        Result.success(item?.optString("id").orEmpty().ifBlank { item?.optString("postId").orEmpty() })
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun toggleLike(postId: String, isLikedNow: Boolean): Result<Unit> = try {
        api.request("/api/posts/$postId/like", if (isLikedNow) "POST" else "DELETE")
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun toggleBookmark(postId: String, isBookmarkedNow: Boolean): Result<Unit> = try {
        api.request("/api/posts/$postId/bookmark", if (isBookmarkedNow) "POST" else "DELETE")
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun getComments(postId: String): Result<List<Comment>> = try {
        val items = api.publicRequest("/api/posts/$postId/comments").optJSONArray("items") ?: JSONArray()
        Result.success((0 until items.length()).mapNotNull { items.optJSONObject(it)?.let(::parseComment) })
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun createComment(postId: String, parentId: String?, text: String): Result<Comment> = try {
        val body = JSONObject().put("body", text).put("parentId", parentId ?: JSONObject.NULL)
        val response = api.request("/api/posts/$postId/comments", "POST", body)
        val item = response.optJSONObject("item") ?: throw IllegalStateException("Comment response is missing the saved item")
        Result.success(parseComment(item))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun recordShare(postId: String): Result<Int> = try {
        val response = api.request("/api/posts/$postId/share", "POST")
        Result.success(response.optInt("sharesCount"))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun markPostViewed(postId: String): Result<Long> = try {
        val response = api.request("/api/posts/$postId/views", "POST")
        Result.success(response.optLong("viewsCount"))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun markStoryViewed(storyId: String): Result<Unit> = try {
        api.request("/api/stories/$storyId/views", "POST")
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    fun observeUserInteractions(isForeground: () -> Boolean = { processForeground }): Flow<UserInteractionSets> = flow {
        while (true) {
            if (isForeground()) try {
                val data = api.request("/api/users/me/interactions")
                emit(UserInteractionSets(
                    data.optJSONArray("likedPostIds").strings().toSet(),
                    data.optJSONArray("bookmarkedPostIds").strings().toSet()
                ))
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* preserve the last known set */ }
            delay(25_000)
        }
    }

    fun observeUserLikes(userId: String, isForeground: () -> Boolean = { processForeground }): Flow<Set<String>> = flow {
        while (true) {
            if (isForeground()) try { emit(api.request("/api/users/me/interactions").optJSONArray("likedPostIds").strings().toSet()) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last interactions */ }
            delay(25_000)
        }
    }

    fun observeUserBookmarks(userId: String, isForeground: () -> Boolean = { processForeground }): Flow<Set<String>> = flow {
        while (true) {
            if (isForeground()) try { emit(api.request("/api/users/me/interactions").optJSONArray("bookmarkedPostIds").strings().toSet()) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last interactions */ }
            delay(25_000)
        }
    }

    suspend fun searchChatUsers(query: String): Result<List<ChatSearchUser>> = try {
        val clean = query.trim().removePrefix("@")
        if (clean.isBlank()) Result.success(emptyList()) else {
        val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
        val response = api.request("/api/users/search?q=$encoded&limit=20")
        val items = response.optJSONArray("items") ?: JSONArray()
        Result.success((0 until items.length()).mapNotNull { index ->
            items.optJSONObject(index)?.let { user ->
                val id = user.optString("id")
                val uid = user.optString("uid").ifBlank { id }
                if (id.isBlank() || uid.isBlank()) null else ChatSearchUser(
                    id = id,
                    uid = uid,
                    name = user.optString("name").ifBlank { user.optString("username").ifBlank { "Bbiso user" } },
                    handle = user.optString("username"),
                    avatarUrl = user.optString("avatarUrl")
                )
            }
        })
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun createOrGetChat(userUid: String): Result<String> = try {
        require(userUid.isNotBlank()) { "This user does not have a valid account ID" }
        val response = api.request("/api/chats", "POST", JSONObject().put("userUid", userUid))
        val item = response.optJSONObject("item") ?: throw IllegalStateException("Chat server did not return a chat")
        val chatId = item.optString("chatId").ifBlank { item.optString("id") }
        if (!chatId.matches(Regex("^[a-fA-F0-9]{24}$"))) throw IllegalStateException("Chat server returned an invalid chat ID")
        Result.success(chatId)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun createGroup(name: String, visibility: String, memberUids: List<String>): Result<GroupChatResult> = try {
        require(name.trim().length in 2..60) { "Group name must be 2–60 characters" }
        require(visibility == "public" || visibility == "private") { "Choose Public or Private" }
        require(memberUids.size <= 7) { "A group can have up to 8 people including you" }
        val body = JSONObject()
            .put("name", name.trim())
            .put("visibility", visibility)
            .put("memberUids", JSONArray(memberUids.distinct()))
        val item = api.request("/api/groups", "POST", body).optJSONObject("item")
            ?: throw IllegalStateException("Group server did not return the created group")
        val id = item.optString("chatId").ifBlank { item.optString("id") }
        if (!id.matches(Regex("^[a-fA-F0-9]{24}$"))) throw IllegalStateException("Group server returned an invalid ID")
        Result.success(GroupChatResult(id, item.optString("name"), item.optString("visibility"), item.optInt("participantCount"), item.optString("inviteCode")))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun convertChatToGroup(chatId: String, name: String, visibility: String, memberUids: List<String>): Result<GroupChatResult> = try {
        require(chatId.matches(Regex("^[a-fA-F0-9]{24}$"))) { "Invalid chat ID" }
        require(name.trim().length in 2..60) { "Group name must be 2–60 characters" }
        require(visibility == "public" || visibility == "private") { "Choose Public or Private" }
        val body = JSONObject().put("name", name.trim()).put("visibility", visibility).put("memberUids", JSONArray(memberUids.distinct()))
        val item = api.request("/api/chats/$chatId/convert-to-group", "POST", body).optJSONObject("item")
            ?: throw IllegalStateException("Server did not convert the conversation to a group")
        Result.success(GroupChatResult(item.optString("chatId"), item.optString("name"), item.optString("visibility"), item.optInt("participantCount"), item.optString("inviteCode")))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun addGroupMembers(groupId: String, memberUids: List<String>): Result<GroupChatResult> = try {
        require(groupId.matches(Regex("^[a-fA-F0-9]{24}$"))) { "Invalid group ID" }
        require(memberUids.isNotEmpty() && memberUids.size <= 7) { "Select 1–7 people to add" }
        val item = api.request("/api/groups/$groupId/members", "POST", JSONObject().put("memberUids", JSONArray(memberUids.distinct()))).optJSONObject("item")
            ?: throw IllegalStateException("Server did not add the group members")
        Result.success(GroupChatResult(item.optString("chatId"), item.optString("name"), item.optString("visibility"), item.optInt("participantCount")))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun discoverPublicGroups(query: String = ""): Result<List<GroupChatResult>> = try {
        val encoded = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        val response = api.request("/api/groups/public?q=$encoded")
        val items = response.optJSONArray("items") ?: JSONArray()
        Result.success((0 until items.length()).mapNotNull { index ->
            items.optJSONObject(index)?.let { item ->
                val id = item.optString("chatId").ifBlank { item.optString("id") }
                if (id.isBlank()) null else GroupChatResult(id, item.optString("name"), "public", item.optInt("participantCount"))
            }
        })
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun joinPublicGroup(groupId: String): Result<GroupChatResult> = try {
        require(groupId.matches(Regex("^[a-fA-F0-9]{24}$"))) { "Invalid public group ID" }
        val item = api.request("/api/groups/$groupId/join", "POST").optJSONObject("item")
            ?: throw IllegalStateException("Group server did not confirm membership")
        Result.success(GroupChatResult(item.optString("chatId").ifBlank { item.optString("id") }, item.optString("name"), item.optString("visibility", "public"), item.optInt("participantCount")))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun joinPrivateGroup(inviteCode: String): Result<GroupChatResult> = try {
        require(inviteCode.trim().length in 12..64) { "Enter a valid private group invite code" }
        val item = api.request("/api/groups/join-by-invite", "POST", JSONObject().put("inviteCode", inviteCode.trim())).optJSONObject("item")
            ?: throw IllegalStateException("Group server did not confirm membership")
        Result.success(GroupChatResult(item.optString("chatId").ifBlank { item.optString("id") }, item.optString("name"), item.optString("visibility", "private"), item.optInt("participantCount")))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    fun observeUserChats(isForeground: () -> Boolean = { processForeground }): Flow<List<OmniChatDocument>> = flow {
        while (true) {
            if (isForeground()) try {
                val items = api.request("/api/chats").optJSONArray("items") ?: JSONArray()
                emit((0 until items.length()).mapNotNull { i ->
                    items.optJSONObject(i)?.let { item ->
                        val peer = item.optJSONObject("otherUser")?.let { user ->
                            com.example.data.model.OmniChatPeer(
                                id = user.optString("id"),
                                uid = user.optString("uid"),
                                name = user.optString("name"),
                                handle = user.optString("handle"),
                                avatarUrl = user.optString("avatarUrl")
                            )
                        }
                        OmniChatDocument(
                            chatId = item.optString("chatId"),
                            participants = item.optJSONArray("participants").strings(),
                            lastMessage = item.optString("lastMessage"),
                            updatedAt = date(item, "updatedAt"),
                            otherUser = peer,
                            chatType = item.optString("chatType", "direct"),
                            groupName = item.optString("groupName"),
                            groupVisibility = item.optString("groupVisibility", "private"),
                            participantCount = item.optInt("participantCount", item.optJSONArray("participants")?.length() ?: 0)
                        )
                    }
                })
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last chats */ }
            delay(5_000)
        }
    }

    fun observeMessages(chatId: String, isForeground: () -> Boolean = { processForeground }): Flow<List<OmniChatMessageDocument>> = flow {
        while (true) {
            if (isForeground()) try {
                val items = api.request("/api/chats/$chatId/messages").optJSONArray("items") ?: JSONArray()
                emit((0 until items.length()).mapNotNull { i ->
                    items.optJSONObject(i)?.let { OmniChatMessageDocument(it.optString("messageId"), chatId, it.optString("senderUid"), it.optString("text"), it.optString("mediaUrl"), date(it, "createdAt")) }
                })
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last messages */ }
            delay(5_000)
        }
    }

    suspend fun registerFcmToken(token: String): Result<Unit> = try {
        require(token.isNotBlank() && token.length <= 4096) { "Invalid Firebase notification token" }
        api.request("/api/devices/fcm-token", "POST", JSONObject().put("token", token).put("platform", "android"))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun notifyIncomingCall(chatId: String, kind: String, callerName: String): Result<Unit> = try {
        api.request("/api/calls/notify", "POST", JSONObject().put("chatId", chatId).put("kind", kind).put("callerName", callerName.take(60)))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun createCallCredentials(chatId: String, kind: String): Result<com.example.data.model.CallCredentials> = try {
        require(chatId.matches(Regex("^[a-fA-F0-9]{24}$"))) { "This chat has no valid server chat ID" }
        require(kind in setOf("voice", "video", "group")) { "Unsupported call type" }
        val response = api.request(
            "/api/calls/token",
            "POST",
            JSONObject().put("chatId", chatId).put("kind", kind)
        )
        val participants = response.optJSONArray("participantIds").strings()
        val credentials = com.example.data.model.CallCredentials(
            token = response.optString("token"),
            roomId = response.optString("roomId"),
            userId = response.optString("userId"),
            participantIds = participants,
            kind = response.optString("kind")
        )
        val expectedRoomId = "bbiso_${chatId.lowercase()}"
        if (credentials.token.isBlank() ||
            !credentials.roomId.matches(Regex("^[A-Za-z0-9_-]{8,80}$")) ||
            credentials.roomId != expectedRoomId ||
            credentials.userId.isBlank() || credentials.participantIds.size < 2 ||
            credentials.userId !in credentials.participantIds) {
            throw IllegalStateException("Call server returned incomplete or mismatched participant credentials")
        }
        Result.success(credentials)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }


    private fun parseSfuParticipants(array: JSONArray?): List<SfuCallParticipant> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val publications = item.optJSONArray("publishedTracks")
            val tracks = if (publications == null) emptyList() else (0 until publications.length()).mapNotNull { trackIndex ->
                publications.optJSONObject(trackIndex)?.let { track ->
                    SfuTrackPublication(track.optString("mid"), item.optString("sessionId"), track.optString("trackName"))
                }
            }
            SfuCallParticipant(
                userId = item.optString("userId"),
                name = item.optString("name", "Bbiso member"),
                avatarUrl = item.optString("avatarUrl"),
                sessionId = item.optString("sessionId"),
                isHost = item.optBoolean("isHost"),
                publishedTracks = tracks
            ).takeIf { it.userId.isNotBlank() && it.sessionId.isNotBlank() }
        }

    private fun parseSfuTrackResults(array: JSONArray?): List<SfuTrackPublication> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { item ->
                SfuTrackPublication(
                    mid = item.optString("mid"),
                    sessionId = item.optString("sessionId"),
                    trackName = item.optString("trackName"),
                    errorCode = if (item.has("errorCode") && !item.isNull("errorCode")) item.optInt("errorCode") else null,
                    errorDescription = item.optString("errorDescription")
                )
            }
        }

    suspend fun createGroupCallSession(chatId: String, kind: String): Result<GroupCallSession> = try {
        require(chatId.matches(Regex("^[a-fA-F0-9]{24}$"))) { "Invalid group chat ID" }
        require(kind == "voice" || kind == "video") { "Unsupported group call type" }
        val response = api.request(
            "/api/calls/sfu/session",
            "POST",
            JSONObject().put("chatId", chatId).put("kind", kind)
        )
        val sessionId = response.optString("sessionId")
        val roomId = response.optString("roomId")
        val userId = response.optString("userId")
        if (!sessionId.matches(Regex("^[A-Za-z0-9_-]{8,128}$")) ||
            !roomId.matches(Regex("^[A-Za-z0-9_-]{8,80}$")) || userId.isBlank()) {
            throw IllegalStateException("Group call server returned incomplete session credentials")
        }
        val ice = response.optJSONArray("iceServers")
        val iceServers = if (ice == null) emptyList() else (0 until ice.length()).mapNotNull { ice.optJSONObject(it)?.optString("urls")?.takeIf(String::isNotBlank) }
        Result.success(GroupCallSession(
            chatId = chatId,
            roomId = roomId,
            sessionId = sessionId,
            userId = userId,
            hostId = response.optString("hostId"),
            kind = response.optString("kind", kind),
            iceServers = iceServers,
            participants = parseSfuParticipants(response.optJSONArray("participants"))
        ))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun getGroupCallRoster(chatId: String): Result<GroupCallRoster> = try {
        require(chatId.matches(Regex("^[a-fA-F0-9]{24}$"))) { "Invalid group chat ID" }
        val response = api.request("/api/calls/sfu/participants?chatId=$chatId")
        Result.success(GroupCallRoster(
            roomId = response.optString("roomId"),
            kind = response.optString("kind"),
            hostId = response.optString("hostId"),
            participants = parseSfuParticipants(response.optJSONArray("participants"))
        ))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun publishGroupCallTracks(
        chatId: String,
        sessionId: String,
        sdp: String,
        tracks: List<Pair<String, String>>
    ): Result<SfuNegotiationResult> = try {
        require(sdp.isNotBlank() && sdp.length <= 120000) { "Invalid local SDP offer" }
        require(tracks.isNotEmpty() && tracks.size <= 2) { "No local media tracks to publish" }
        val trackArray = JSONArray()
        tracks.forEach { (mid, name) ->
            require(name == "audio" || name == "camera") { "Unsupported media track" }
            trackArray.put(JSONObject().put("location", "local").put("mid", mid).put("trackName", name))
        }
        val response = api.request("/api/calls/sfu/publish", "POST", JSONObject()
            .put("chatId", chatId)
            .put("sessionId", sessionId)
            .put("sessionDescription", JSONObject().put("type", "offer").put("sdp", sdp))
            .put("tracks", trackArray))
        val description = response.optJSONObject("sessionDescription")
            ?: throw IllegalStateException("Media server did not return an SDP answer")
        val answer = description.optString("sdp")
        if (description.optString("type") != "answer" || answer.isBlank()) throw IllegalStateException("Media server returned an invalid SDP answer")
        Result.success(SfuNegotiationResult("answer", answer, parseSfuTrackResults(response.optJSONArray("tracks")), response.optBoolean("partial")))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun subscribeGroupCallTracks(
        chatId: String,
        sessionId: String,
        publications: List<SfuTrackPublication>
    ): Result<SfuNegotiationResult> = try {
        require(publications.isNotEmpty() && publications.size <= 14) { "No remote media publications to subscribe" }
        val trackArray = JSONArray()
        publications.forEach { publication ->
            require(publication.sessionId.matches(Regex("^[A-Za-z0-9_-]{8,128}$"))) { "Invalid publisher session" }
            require(publication.trackName == "audio" || publication.trackName == "camera") { "Unsupported remote media track" }
            trackArray.put(JSONObject().put("sessionId", publication.sessionId).put("trackName", publication.trackName))
        }
        val response = api.request("/api/calls/sfu/subscribe", "POST", JSONObject()
            .put("chatId", chatId).put("sessionId", sessionId).put("publications", trackArray))
        val description = response.optJSONObject("sessionDescription")
            ?: throw IllegalStateException("Media server did not return a subscription offer")
        val offer = description.optString("sdp")
        if (description.optString("type") != "offer" || offer.isBlank()) throw IllegalStateException("Media server returned an invalid subscription offer")
        Result.success(SfuNegotiationResult("offer", offer, parseSfuTrackResults(response.optJSONArray("tracks")), response.optBoolean("partial")))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun renegotiateGroupCall(chatId: String, sessionId: String, sdp: String): Result<Unit> = try {
        require(sdp.isNotBlank() && sdp.length <= 120000) { "Invalid local SDP answer" }
        api.request("/api/calls/sfu/renegotiate", "PUT", JSONObject()
            .put("chatId", chatId)
            .put("sessionId", sessionId)
            .put("sessionDescription", JSONObject().put("type", "answer").put("sdp", sdp)))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun leaveGroupCall(chatId: String): Result<Unit> = try {
        api.request("/api/calls/sfu/leave", "POST", JSONObject().put("chatId", chatId))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun endGroupCallForEveryone(chatId: String): Result<Unit> = try {
        api.request("/api/calls/sfu/end", "POST", JSONObject().put("chatId", chatId))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

    suspend fun sendMessage(chatId: String, text: String, mediaUrl: String = ""): Result<Unit> = try {
        api.request("/api/chats/$chatId/messages", "POST", JSONObject().put("text", text).put("mediaUrl", mediaUrl))
        Result.success(Unit)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
}
