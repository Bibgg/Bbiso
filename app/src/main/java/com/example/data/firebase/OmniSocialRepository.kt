package com.example.data.firebase

import android.content.Context
import com.example.data.auth.AuthValidation
import com.example.data.model.UserProfile
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject

data class FollowCounts(val followers: Long = 0, val following: Long = 0)

/** Social graph and people search backed exclusively by Render + MongoDB. */
class OmniSocialRepository(context: Context) {
    private val api = BbisoApiClient(context)
    private val auth = FirebaseAuth.getInstance()
    val currentUid: String? get() = auth.currentUser?.uid

    private fun toProfile(j: JSONObject) = UserProfile(
        uid = j.optString("uid", j.optString("id")),
        email = j.optString("email"),
        username = j.optString("username", j.optString("handle")),
        full_name = j.optString("name"),
        display_name = j.optString("name"),
        avatar_url = j.optString("avatarUrl"),
        bio = j.optString("bio"),
        dob = j.optString("dob"),
        phone_number = j.optString("phoneNumber"),
        phone_or_email = j.optString("email"),
        private_account = j.optBoolean("privateAccount", false),
        profile_views_count = j.optLong("profileViewsCount"),
        is_following = j.optBoolean("isFollowing")
    )

    fun observeProfile(uid: String, isForeground: () -> Boolean = { true }): Flow<UserProfile?> {
        if (uid.isBlank()) return flowOf(null)
        return flow {
            while (true) {
                if (isForeground()) try { emit(api.request("/api/users/$uid").optJSONObject("user")?.let(::toProfile)) }
                catch (e: CancellationException) { throw e } catch (_: Exception) { /* keep last profile */ }
                delay(25_000)
            }
        }
    }

    suspend fun uidForHandle(rawHandle: String): String? {
        val handle = AuthValidation.normalizeHandle(rawHandle)
        if (handle.isBlank()) return null
        return try {
            val items = api.request("/api/users/search?q=$handle&limit=1&exact=true").optJSONArray("items")
            items?.optJSONObject(0)?.optString("uid")?.takeIf(String::isNotBlank)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    suspend fun searchUsers(query: String, limit: Long = 20): List<UserProfile> {
        val prefix = AuthValidation.normalizeHandle(query)
        if (prefix.isBlank()) return emptyList()
        return try {
            val items = api.request("/api/users/search?q=$prefix&limit=${limit.coerceIn(1, 30)}").optJSONArray("items")
            if (items == null) emptyList() else (0 until items.length()).mapNotNull { items.optJSONObject(it)?.let(::toProfile) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }

    fun observeIsFollowing(targetUid: String): Flow<Boolean> {
        val me = currentUid
        if (me.isNullOrBlank() || targetUid.isBlank() || me == targetUid) return flowOf(false)
        return flow {
            while (true) {
                try { emit(api.request("/api/users/$targetUid/follow-status").optBoolean("following")) }
                catch (e: CancellationException) { throw e } catch (_: Exception) { emit(false) }
                delay(15_000)
            }
        }
    }

    suspend fun getFollowUsers(uid: String, type: String): List<UserProfile> {
        if (uid.isBlank() || type !in setOf("followers", "following")) return emptyList()
        return try {
            val items = api.request("/api/users/$uid/$type?limit=100").optJSONArray("items")
            if (items == null) emptyList() else (0 until items.length()).mapNotNull { items.optJSONObject(it)?.let(::toProfile) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }

    suspend fun recordProfileView(uid: String): Long? {
        if (uid.isBlank() || uid == currentUid) return null
        return try { api.request("/api/users/$uid/views", "POST").optLong("profileViewsCount") }
        catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    suspend fun getFollowCounts(uid: String): FollowCounts {
        if (uid.isBlank()) return FollowCounts()
        return try {
            val j = api.request("/api/users/$uid/follow-counts")
            FollowCounts(j.optLong("followers"), j.optLong("following"))
        } catch (e: CancellationException) { throw e } catch (_: Exception) { FollowCounts() }
    }

    suspend fun follow(targetUid: String): Result<Unit> = writeFollow(targetUid, true)
    suspend fun unfollow(targetUid: String): Result<Unit> = writeFollow(targetUid, false)

    private suspend fun writeFollow(targetUid: String, follow: Boolean): Result<Unit> {
        if (currentUid.isNullOrBlank()) return Result.failure(IllegalStateException("Log in to follow people"))
        if (targetUid.isBlank() || targetUid == currentUid) return Result.failure(IllegalArgumentException("Invalid user"))
        return try {
            api.request("/api/users/$targetUid/follow", if (follow) "POST" else "DELETE")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }
}
