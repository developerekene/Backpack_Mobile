package com.example.ui.journal

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.BackpackRepository
import com.example.data.repository.BackpackSnapshotData
import com.example.data.repository.JournalRepository
import com.example.util.FileUploadUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

class JournalViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val backpackRepository = BackpackRepository(appContext)
    private val journalRepository = JournalRepository(appContext)

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile

    private val _visiblePosts = MutableStateFlow<List<JournalPost>>(emptyList())
    val visiblePosts: StateFlow<List<JournalPost>> = _visiblePosts

    private val _manageableOrgs = MutableStateFlow<List<Organization>>(emptyList())
    val manageableOrgs: StateFlow<List<Organization>> = _manageableOrgs

    private val _affiliatedOrgs = MutableStateFlow<List<Organization>>(emptyList())
    val affiliatedOrgs: StateFlow<List<Organization>> = _affiliatedOrgs

    private val _manageableOrgIds = MutableStateFlow<Set<String>>(emptySet())

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded

    init {
        observeData()
    }

    private fun observeData() {
        viewModelScope.launch {
            combine(
                journalRepository.observeJournalPosts(),
                backpackRepository.observeUserProfile(),
                backpackRepository.observeBackpackSnapshot()
            ) { posts, profile, snap -> Triple(posts, profile, snap) }
                .flowOn(Dispatchers.Default)
                .collectLatest { (posts, profile, snap) ->
                    _userProfile.value = profile
                    recompute(posts, profile, snap)
                    _isLoaded.value = true
                }
        }
    }

    private fun recompute(posts: List<JournalPost>, profile: UserProfile, snap: BackpackSnapshotData) {
        val (memberOrgIds, manageableIds) = LiveClassHelpers.getUserAffiliatedOrgIds(
            profile = profile,
            organizations = snap.organizations,
            courses = snap.courses,
            orgMembers = snap.orgMembers,
            enrollmentRequests = snap.enrollmentRequests,
            orgJoinRequests = snap.orgJoinRequests
        )
        _manageableOrgIds.value = manageableIds

        _manageableOrgs.value = snap.organizations.filter { o ->
            o.id in manageableIds || o.ownerId in manageableIds ||
                LiveClassHelpers.normalizeOrgId(o.id) in manageableIds
        }
        _affiliatedOrgs.value = snap.organizations.filter { o ->
            o.id in memberOrgIds || o.ownerId in memberOrgIds ||
                LiveClassHelpers.normalizeOrgId(o.id) in memberOrgIds
        }

        _visiblePosts.value = posts.filter { post ->
            LiveClassHelpers.canUserViewJournalPost(
                post = post,
                profile = profile,
                memberOrgIds = memberOrgIds,
                manageableOrgIds = manageableIds
            )
        }
    }

    fun canManagePost(post: JournalPost): Boolean =
        LiveClassHelpers.canUserManageJournalPost(post, _userProfile.value, _manageableOrgIds.value)

    fun createPost(draft: JournalPost, onSuccess: (JournalPost) -> Unit = {}) {
        val profile = _userProfile.value ?: return
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = journalRepository.createPost(draft, profile)
            _isSubmitting.value = false
            res.onSuccess { created ->
                _feedback.value = if (created.approvalStatus == "approved") {
                    "Journal entry published!"
                } else {
                    "Journal entry submitted for editorial approval."
                }
                onSuccess(created)
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not publish journal entry."
            }
        }
    }

    fun updatePost(post: JournalPost, onSuccess: (JournalPost) -> Unit = {}) {
        val profile = _userProfile.value ?: return
        if (!canManagePost(post)) {
            _feedback.value = "You do not have permission to edit this journal entry."
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = journalRepository.updatePost(post, profile)
            _isSubmitting.value = false
            res.onSuccess { updated ->
                _feedback.value = "Changes saved and submitted for editorial review."
                onSuccess(updated)
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not update journal entry."
            }
        }
    }

    fun deletePost(postId: String, onDeleted: () -> Unit = {}) {
        val existing = _visiblePosts.value.firstOrNull { it.id == postId }
        if (existing != null && !canManagePost(existing)) {
            _feedback.value = "You do not have permission to delete this journal entry."
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = journalRepository.deletePost(postId)
            _isSubmitting.value = false
            res.onSuccess {
                _feedback.value = "Journal entry deleted."
                onDeleted()
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not delete journal entry."
            }
        }
    }

    fun toggleLike(post: JournalPost) {
        val uid = _userProfile.value?.userId?.ifBlank { null } ?: return
        viewModelScope.launch {
            journalRepository.toggleLike(post, uid)
        }
    }

    fun addComment(postId: String, text: String, onSent: () -> Unit = {}) {
        val profile = _userProfile.value ?: return
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = journalRepository.addComment(postId, text, profile)
            _isSubmitting.value = false
            res.onSuccess {
                onSent()
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not post comment."
            }
        }
    }

    fun deleteComment(post: JournalPost, commentId: String) {
        val uid = _userProfile.value?.userId.orEmpty()
        val target = post.comments.firstOrNull { it.id == commentId } ?: return
        if (target.authorId != uid && !canManagePost(post)) return
        viewModelScope.launch {
            journalRepository.deleteComment(post, commentId)
                .onSuccess { _feedback.value = "Comment removed." }
        }
    }

    fun recordShare(postId: String) {
        viewModelScope.launch {
            journalRepository.recordShare(postId)
        }
    }

    fun uploadCoverImage(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = FileUploadUtil.uploadUri(appContext, uri)
            _isSubmitting.value = false
            res.onSuccess { uploaded -> onResult(uploaded.url) }
                .onFailure { err ->
                    _feedback.value = err.message ?: "Could not process image."
                    onResult(null)
                }
        }
    }

    fun clearFeedback() {
        _feedback.value = null
    }
}
