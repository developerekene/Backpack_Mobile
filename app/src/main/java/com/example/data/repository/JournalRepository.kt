package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.*
import com.example.util.FirebaseInitHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Real-time Firestore repository for Journal (Web Blog) stored at:
 * `backpack/platform_blog/posts/{postId}`
 */
class JournalRepository(context: Context) {

    private val appContext = context.applicationContext ?: context

    private val db: FirebaseFirestore by lazy {
        FirebaseInitHelper.ensureInitialized(appContext)
        val dbId = runCatching {
            appContext.getString(R.string.firestore_database_id).trim()
        }.getOrDefault("(default)")
        if (dbId.isBlank() || dbId == "(default)") {
            FirebaseFirestore.getInstance()
        } else {
            FirebaseFirestore.getInstance(dbId)
        }
    }

    private val auth: FirebaseAuth by lazy {
        FirebaseInitHelper.ensureInitialized(appContext)
        Firebase.auth
    }

    private fun postsCollection() = db
        .collection("backpack")
        .document("platform_blog")
        .collection("posts")

    private fun currentIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun currentUid(): String = runCatching { auth.currentUser?.uid }.getOrNull().orEmpty()

    fun observeJournalPosts(): Flow<List<JournalPost>> = flow {
        postsCollection().snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val raw = doc.data ?: return@mapNotNull null
                    parsePost(raw, doc.id)
                }.sortedByDescending { it.createdAt }
            }
            .flowOn(Dispatchers.Default)
            .catch { err ->
                Log.e("JournalRepository", "Error observing journal posts", err)
                emit(emptyList())
            }
            .collect { emit(it) }
    }

    private fun parsePost(raw: Map<String, Any?>, docId: String): JournalPost {
        fun str(key: String) = (raw[key] as? String)?.trim().orEmpty()
        fun strOrNull(key: String) = (raw[key] as? String)?.trim()?.ifBlank { null }

        val id = str("id").ifBlank { docId }
        val rawStatus = str("approvalStatus")
        val approvalStatus = when (rawStatus) {
            "approved", "rejected", "pending" -> rawStatus
            else -> if (id == "post_welcome_journal") "approved" else "pending"
        }

        val media = (raw["media"] as? List<*>)?.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val url = (m["url"] as? String)?.trim().orEmpty()
            if (url.isBlank()) return@mapNotNull null
            JournalMediaItem(
                id = (m["id"] as? String).orEmpty(),
                type = (m["type"] as? String) ?: "image",
                url = url,
                caption = (m["caption"] as? String)?.ifBlank { null },
                name = (m["name"] as? String)?.ifBlank { null }
            )
        } ?: emptyList()

        val comments = (raw["comments"] as? List<*>)?.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val text = (m["text"] as? String)?.trim().orEmpty()
            if (text.isBlank()) return@mapNotNull null
            JournalComment(
                id = (m["id"] as? String).orEmpty(),
                postId = (m["postId"] as? String) ?: id,
                authorId = (m["authorId"] as? String).orEmpty(),
                authorName = (m["authorName"] as? String)?.ifBlank { null } ?: "Backpack Member",
                authorRole = (m["authorRole"] as? String) ?: "student",
                text = text,
                createdAt = (m["createdAt"] as? String).orEmpty()
            )
        } ?: emptyList()

        val attachments = (raw["attachments"] as? List<*>)?.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val url = (m["url"] as? String)?.trim().orEmpty()
            if (url.isBlank()) return@mapNotNull null
            JournalAttachmentItem(
                id = (m["id"] as? String).orEmpty(),
                name = (m["name"] as? String)?.ifBlank { null } ?: "Attachment",
                url = url,
                size = (m["size"] as? Number)?.toLong(),
                mimeType = (m["mimeType"] as? String)?.ifBlank { null }
            )
        } ?: emptyList()

        val likes = (raw["likes"] as? List<*>)?.mapNotNull { it?.toString()?.ifBlank { null } } ?: emptyList()
        val tags = (raw["tags"] as? List<*>)?.mapNotNull { it?.toString()?.trim()?.ifBlank { null } } ?: emptyList()
        val allowed = (raw["allowedUserIds"] as? List<*>)?.mapNotNull { it?.toString()?.ifBlank { null } } ?: emptyList()
        val excluded = (raw["excludedUserIds"] as? List<*>)?.mapNotNull { it?.toString()?.ifBlank { null } } ?: emptyList()

        return JournalPost(
            id = id,
            postKind = strOrNull("postKind") ?: "personal",
            title = strOrNull("title"),
            subtitle = strOrNull("subtitle"),
            coverImage = strOrNull("coverImage"),
            isFeatured = (raw["isFeatured"] as? Boolean) ?: false,
            content = (raw["content"] as? String).orEmpty(),
            category = strOrNull("category") ?: "General",
            tags = tags,
            authorId = str("authorId"),
            authorName = str("authorName").ifBlank { "Backpack Member" },
            authorRole = strOrNull("authorRole") ?: "student",
            orgId = strOrNull("orgId"),
            orgName = strOrNull("orgName"),
            mediaLayout = strOrNull("mediaLayout") ?: if (media.isNotEmpty()) media.first().type else "none",
            media = media,
            attachments = attachments,
            visibility = strOrNull("visibility") ?: "public",
            allowedUserIds = allowed,
            excludedUserIds = excluded,
            likes = likes,
            comments = comments,
            sharesCount = (raw["sharesCount"] as? Number)?.toInt() ?: 0,
            approvalStatus = approvalStatus,
            submittedAt = strOrNull("submittedAt"),
            approvedAt = strOrNull("approvedAt"),
            approvedBy = strOrNull("approvedBy"),
            rejectedAt = strOrNull("rejectedAt"),
            rejectionReason = strOrNull("rejectionReason"),
            createdAt = str("createdAt"),
            updatedAt = strOrNull("updatedAt")
        )
    }

    private fun postToMap(post: JournalPost): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "id" to post.id,
            "postKind" to post.postKind,
            "isFeatured" to post.isFeatured,
            "content" to post.content,
            "category" to (post.category ?: "General"),
            "tags" to post.tags,
            "authorId" to post.authorId,
            "authorName" to post.authorName,
            "authorRole" to post.authorRole,
            "mediaLayout" to post.mediaLayout,
            "media" to post.media.map { m ->
                mapOf(
                    "id" to m.id,
                    "type" to m.type,
                    "url" to m.url,
                    "caption" to m.caption,
                    "name" to m.name
                ).filterValues { it != null }
            },
            "attachments" to post.attachments.map { a ->
                mapOf(
                    "id" to a.id,
                    "name" to a.name,
                    "url" to a.url,
                    "size" to a.size,
                    "mimeType" to a.mimeType
                ).filterValues { it != null }
            },
            "visibility" to post.visibility,
            "allowedUserIds" to post.allowedUserIds,
            "excludedUserIds" to post.excludedUserIds,
            "likes" to post.likes,
            "comments" to post.comments.map { c ->
                mapOf(
                    "id" to c.id,
                    "postId" to c.postId,
                    "authorId" to c.authorId,
                    "authorName" to c.authorName,
                    "authorRole" to c.authorRole,
                    "text" to c.text,
                    "createdAt" to c.createdAt
                )
            },
            "sharesCount" to post.sharesCount,
            "approvalStatus" to post.approvalStatus,
            "createdAt" to post.createdAt
        )
        post.title?.ifBlank { null }?.let { map["title"] = it }
        post.subtitle?.ifBlank { null }?.let { map["subtitle"] = it }
        post.coverImage?.ifBlank { null }?.let { map["coverImage"] = it }
        post.orgId?.ifBlank { null }?.let { map["orgId"] = it }
        post.orgName?.ifBlank { null }?.let { map["orgName"] = it }
        post.submittedAt?.ifBlank { null }?.let { map["submittedAt"] = it }
        post.approvedAt?.ifBlank { null }?.let { map["approvedAt"] = it }
        post.approvedBy?.ifBlank { null }?.let { map["approvedBy"] = it }
        post.rejectedAt?.ifBlank { null }?.let { map["rejectedAt"] = it }
        post.rejectionReason?.ifBlank { null }?.let { map["rejectionReason"] = it }
        post.updatedAt?.ifBlank { null }?.let { map["updatedAt"] = it }
        return map
    }

    suspend fun createPost(
        draft: JournalPost,
        profile: UserProfile
    ): Result<JournalPost> = try {
        val uid = currentUid().ifBlank { profile.userId }
        if (uid.isBlank()) {
            Result.failure(IllegalStateException("Please sign in to publish a journal entry."))
        } else {
            val now = currentIso()
            val id = "post_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val post = draft.copy(
                id = id,
                isFeatured = false,
                authorId = uid,
                authorName = profile.name.ifBlank { profile.displayName.ifBlank { "Backpack Member" } },
                authorRole = profile.userRole.technicalRole,
                approvalStatus = "pending",
                submittedAt = now,
                approvedAt = null,
                approvedBy = null,
                rejectedAt = null,
                rejectionReason = null,
                createdAt = now,
                updatedAt = now
            )
            postsCollection().document(id).set(postToMap(post)).await()
            Result.success(post)
        }
    } catch (e: Exception) {
        Log.e("JournalRepository", "createPost failed", e)
        Result.failure(e)
    }

    suspend fun updatePost(post: JournalPost, actorProfile: UserProfile): Result<JournalPost> = try {
        val now = currentIso()
        val updated = post.copy(
            isFeatured = false,
            approvalStatus = "pending",
            submittedAt = now,
            approvedAt = null,
            approvedBy = null,
            rejectedAt = null,
            rejectionReason = null,
            updatedAt = now
        )
        postsCollection().document(updated.id).set(postToMap(updated)).await()
        Result.success(updated)
    } catch (e: Exception) {
        Log.e("JournalRepository", "updatePost failed", e)
        Result.failure(e)
    }

    suspend fun deletePost(postId: String): Result<Unit> = try {
        postsCollection().document(postId).delete().await()
        Result.success(Unit)
    } catch (e: Exception) {
        Log.e("JournalRepository", "deletePost failed", e)
        Result.failure(e)
    }

    suspend fun toggleLike(post: JournalPost, userId: String): Result<Unit> = try {
        val hasLiked = userId in post.likes
        val op = if (hasLiked) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        postsCollection().document(post.id).set(mapOf("likes" to op), SetOptions.merge()).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Log.e("JournalRepository", "toggleLike failed", e)
        Result.failure(e)
    }

    suspend fun addComment(postId: String, text: String, profile: UserProfile): Result<JournalComment> = try {
        val clean = text.trim()
        val uid = currentUid().ifBlank { profile.userId }
        if (clean.isBlank() || uid.isBlank()) {
            Result.failure(IllegalArgumentException("Comment cannot be empty."))
        } else {
            val comment = JournalComment(
                id = "cmt_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}",
                postId = postId,
                authorId = uid,
                authorName = profile.name.ifBlank { profile.displayName.ifBlank { "Backpack Member" } },
                authorRole = profile.userRole.technicalRole,
                text = clean,
                createdAt = currentIso()
            )
            val commentMap = mapOf(
                "id" to comment.id,
                "postId" to comment.postId,
                "authorId" to comment.authorId,
                "authorName" to comment.authorName,
                "authorRole" to comment.authorRole,
                "text" to comment.text,
                "createdAt" to comment.createdAt
            )
            postsCollection().document(postId)
                .set(mapOf("comments" to FieldValue.arrayUnion(commentMap)), SetOptions.merge())
                .await()
            Result.success(comment)
        }
    } catch (e: Exception) {
        Log.e("JournalRepository", "addComment failed", e)
        Result.failure(e)
    }

    suspend fun deleteComment(post: JournalPost, commentId: String): Result<Unit> = try {
        val remaining = post.comments.filter { it.id != commentId }.map { c ->
            mapOf(
                "id" to c.id,
                "postId" to c.postId,
                "authorId" to c.authorId,
                "authorName" to c.authorName,
                "authorRole" to c.authorRole,
                "text" to c.text,
                "createdAt" to c.createdAt
            )
        }
        postsCollection().document(post.id)
            .set(mapOf("comments" to remaining), SetOptions.merge())
            .await()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun recordShare(postId: String): Result<Unit> = try {
        postsCollection().document(postId)
            .set(mapOf("sharesCount" to FieldValue.increment(1)), SetOptions.merge())
            .await()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }
}
