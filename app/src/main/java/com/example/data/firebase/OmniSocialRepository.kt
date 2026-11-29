package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.auth.AuthValidation
import com.example.data.model.UserProfile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class FollowCounts(val followers: Long = 0, val following: Long = 0)

/**
 * Profile visits and follows.
 *
 * Data layout (see firestore.rules):
 *  users/{uid}/followers/{followerUid}  -> written by the follower
 *  users/{uid}/following/{targetUid}    -> written by the owner
 */
class OmniSocialRepository(
    context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    ),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    val currentUid: String? get() = auth.currentUser?.uid

    fun observeProfile(uid: String): Flow<UserProfile?> {
        if (uid.isBlank()) return flowOf(null)
        return db.collection("users").document(uid).snapshots()
            .map { if (it.exists()) it.toObject(UserProfile::class.java) else null }
            .catch { emit(null) }
            .flowOn(Dispatchers.IO)
    }

    /** Resolves "@handle" to a uid through the username reservation table. */
    suspend fun uidForHandle(rawHandle: String): String? {
        val handle = AuthValidation.normalizeHandle(rawHandle)
        if (handle.isBlank()) return null
        return try {
            db.collection("usernames").document(handle).get().await().getString("uid")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Prefix search on usernames, e.g. "bi" -> bibek, bishal ... */
    suspend fun searchUsers(query: String, limit: Long = 20): List<UserProfile> {
        val prefix = AuthValidation.normalizeHandle(query)
        if (prefix.isBlank()) return emptyList()
        return try {
            db.collection("users")
                .orderBy("username")
                .startAt(prefix)
                .endAt(prefix + "\uf8ff")
                .limit(limit)
                .get().await()
                .documents.mapNotNull { it.toObject(UserProfile::class.java) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun observeIsFollowing(targetUid: String): Flow<Boolean> {
        val me = currentUid
        if (me.isNullOrBlank() || targetUid.isBlank() || me == targetUid) return flowOf(false)
        return db.collection("users").document(targetUid).collection("followers").document(me)
            .snapshots()
            .map { it.exists() }
            .catch { emit(false) }
            .flowOn(Dispatchers.IO)
    }

    suspend fun getFollowCounts(uid: String): FollowCounts {
        if (uid.isBlank()) return FollowCounts()
        return try {
            val userRef = db.collection("users").document(uid)
            val followers = userRef.collection("followers").count().get(AggregateSource.SERVER).await().count
            val following = userRef.collection("following").count().get(AggregateSource.SERVER).await().count
            FollowCounts(followers, following)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            FollowCounts()
        }
    }

    suspend fun follow(targetUid: String): Result<Unit> = writeFollow(targetUid, follow = true)

    suspend fun unfollow(targetUid: String): Result<Unit> = writeFollow(targetUid, follow = false)

    private suspend fun writeFollow(targetUid: String, follow: Boolean): Result<Unit> {
        val me = currentUid ?: return Result.failure(IllegalStateException("Log in to follow people"))
        if (me == targetUid) return Result.failure(IllegalArgumentException("You can't follow yourself"))
        val followerRef = db.collection("users").document(targetUid).collection("followers").document(me)
        val followingRef = db.collection("users").document(me).collection("following").document(targetUid)
        return try {
            val batch = db.batch()
            if (follow) {
                batch.set(followerRef, mapOf("uid" to me, "created_at" to FieldValue.serverTimestamp()))
                batch.set(followingRef, mapOf("uid" to targetUid, "created_at" to FieldValue.serverTimestamp()))
            } else {
                batch.delete(followerRef)
                batch.delete(followingRef)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
