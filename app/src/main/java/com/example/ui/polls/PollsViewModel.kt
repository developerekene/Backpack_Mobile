package com.example.ui.polls

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.LiveClassHelpers
import com.example.data.model.Organization
import com.example.data.model.PlatformPoll
import com.example.data.model.PollHelpers
import com.example.data.model.PollVoteRecord
import com.example.data.model.UserProfile
import com.example.data.repository.BackpackRepository
import com.example.data.repository.PollsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PollsViewModel(application: Application) : AndroidViewModel(application) {

    private val backpackRepo = BackpackRepository(application.applicationContext)
    private val pollsRepo = PollsRepository(application.applicationContext)

    private val _allPolls = MutableStateFlow<List<PlatformPoll>>(emptyList())
    val allPolls: StateFlow<List<PlatformPoll>> = _allPolls

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded

    private val _myVotes = MutableStateFlow<Map<String, PollVoteRecord>>(emptyMap())
    val myVotes: StateFlow<Map<String, PollVoteRecord>> = _myVotes

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile

    private val _organizations = MutableStateFlow<List<Organization>>(emptyList())
    private val _manageableOrgIds = MutableStateFlow<Set<String>>(emptySet())
    private val _memberOrgIds = MutableStateFlow<Set<String>>(emptySet())
    private val _enrolledCourseIds = MutableStateFlow<Set<String>>(emptySet())

    val manageableOrgIds: StateFlow<Set<String>> = _manageableOrgIds

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting

    private val _pollVoters = MutableStateFlow<List<PollVoteRecord>>(emptyList())
    val pollVoters: StateFlow<List<PollVoteRecord>> = _pollVoters

    private val _isLoadingVoters = MutableStateFlow(false)
    val isLoadingVoters: StateFlow<Boolean> = _isLoadingVoters

    val visiblePolls: StateFlow<List<PlatformPoll>> = combine(
        _allPolls,
        _userProfile,
        _memberOrgIds,
        _manageableOrgIds,
        _enrolledCourseIds
    ) { polls, profile, memberOrgs, manageableOrgs, courseIds ->
        polls.filter { poll ->
            PollHelpers.canUserViewPoll(
                poll = poll,
                profile = profile,
                memberOrgIds = memberOrgs,
                manageableOrgIds = manageableOrgs,
                enrolledCourseIds = courseIds
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            pollsRepo.observePolls().collect { polls ->
                _allPolls.value = polls
                _isLoaded.value = true
                val uid = _userProfile.value?.userId.orEmpty()
                if (uid.isNotBlank() && polls.isNotEmpty()) {
                    val fetched = pollsRepo.fetchUserVotesForPolls(polls.map { it.id }, uid)
                    if (fetched.isNotEmpty()) {
                        _myVotes.value = _myVotes.value + fetched
                    }
                }
            }
        }
        viewModelScope.launch {
            backpackRepo.observeUserProfile().collect { profile ->
                _userProfile.value = profile
                val uid = profile.userId
                val polls = _allPolls.value
                if (uid.isNotBlank() && polls.isNotEmpty()) {
                    val fetched = pollsRepo.fetchUserVotesForPolls(polls.map { it.id }, uid)
                    if (fetched.isNotEmpty()) {
                        _myVotes.value = _myVotes.value + fetched
                    }
                }
            }
        }
        viewModelScope.launch {
            backpackRepo.observeBackpackSnapshot().collect { snap ->
                val profile = _userProfile.value
                _organizations.value = snap.organizations
                val (memberOrgs, manageableOrgs) = LiveClassHelpers.getUserAffiliatedOrgIds(
                    profile = profile,
                    organizations = snap.organizations,
                    courses = snap.courses,
                    orgMembers = snap.orgMembers,
                    enrollmentRequests = snap.enrollmentRequests,
                    orgJoinRequests = snap.orgJoinRequests
                )
                _memberOrgIds.value = memberOrgs
                _manageableOrgIds.value = manageableOrgs

                val uid = profile?.userId.orEmpty()
                val email = profile?.email?.trim()?.lowercase().orEmpty()
                val courseIds = mutableSetOf<String>()
                if (uid.isNotBlank()) {
                    snap.enrollmentRequests.forEach { req ->
                        if (req.userId == uid && req.status == "approved") courseIds.add(req.courseId)
                    }
                    snap.orgMembers.forEach { m ->
                        val isMe = m.userId == uid || m.id == uid || (email.isNotBlank() && m.email.trim().lowercase() == email)
                        if (isMe && m.status != "invited") courseIds.addAll(m.courseIds)
                    }
                    snap.courses.forEach { c ->
                        if (c.instructorId == uid || c.createdBy == uid || uid in c.instructors || c.orgId in manageableOrgs) {
                            courseIds.add(c.id)
                        }
                    }
                }
                _enrolledCourseIds.value = courseIds
            }
        }
    }

    fun getLiveRoomPolls(roomName: String, eventId: String?, courseId: String?): List<PlatformPoll> {
        return _allPolls.value.filter { poll ->
            poll.liveRoomName == roomName ||
                (!eventId.isNullOrBlank() && poll.eventId == eventId) ||
                (!courseId.isNullOrBlank() && poll.courseId == courseId && poll.visibility == "course")
        }
    }

    fun getAttachablePolls(roomName: String, eventId: String?, courseId: String?): List<PlatformPoll> {
        val profile = _userProfile.value ?: return emptyList()
        val existingIds = getLiveRoomPolls(roomName, eventId, courseId).map { it.id }.toSet()
        return _allPolls.value.filter { poll ->
            poll.id !in existingIds &&
                !PollHelpers.isPollClosed(poll) &&
                (poll.authorId == profile.userId ||
                    (poll.visibility == "public" && poll.approvalStatus == "approved"))
        }
    }

    fun castVote(poll: PlatformPoll, optionIds: List<String>, ratingValue: Int? = null) {
        val profile = _userProfile.value
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = pollsRepo.castVote(poll, optionIds, profile, ratingValue)
            _isSubmitting.value = false
            res.onSuccess { record ->
                _myVotes.value = _myVotes.value + (poll.id to record)
                _actionMessage.value = "Vote recorded."
            }.onFailure { err ->
                _actionMessage.value = err.message ?: "Unable to submit vote."
            }
        }
    }

    fun createPoll(draft: PlatformPoll, onCreated: ((PlatformPoll) -> Unit)? = null) {
        val profile = _userProfile.value ?: return
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = pollsRepo.createPoll(draft, profile)
            _isSubmitting.value = false
            res.onSuccess { created ->
                _actionMessage.value = if (created.approvalStatus == "pending") {
                    "Public poll submitted for approval."
                } else {
                    "Poll published!"
                }
                onCreated?.invoke(created)
            }.onFailure { err ->
                _actionMessage.value = err.message ?: "Could not publish poll."
            }
        }
    }

    fun toggleClosePoll(poll: PlatformPoll) {
        viewModelScope.launch {
            val nextClosed = !poll.isClosed
            val res = pollsRepo.toggleClosePoll(poll.id, nextClosed)
            res.onSuccess {
                _actionMessage.value = if (nextClosed) "Poll closed." else "Poll reopened."
            }.onFailure { err ->
                _actionMessage.value = err.message ?: "Could not update poll status."
            }
        }
    }

    fun attachPollToLiveRoom(pollId: String, roomName: String) {
        viewModelScope.launch {
            val res = pollsRepo.attachPollToLiveRoom(pollId, roomName)
            res.onSuccess { _actionMessage.value = "Poll attached to live room." }
                .onFailure { _actionMessage.value = it.message ?: "Unable to attach poll." }
        }
    }

    fun deletePoll(pollId: String) {
        viewModelScope.launch {
            val res = pollsRepo.deletePoll(pollId)
            res.onSuccess { _actionMessage.value = "Poll deleted." }
                .onFailure { _actionMessage.value = it.message ?: "Unable to delete poll." }
        }
    }

    fun recordShare(pollId: String) {
        viewModelScope.launch {
            pollsRepo.recordShare(pollId)
        }
    }

    fun loadPollVoters(pollId: String) {
        viewModelScope.launch {
            _isLoadingVoters.value = true
            _pollVoters.value = pollsRepo.fetchAllVotesForPoll(pollId)
            _isLoadingVoters.value = false
        }
    }

    fun clearPollVoters() {
        _pollVoters.value = emptyList()
        _isLoadingVoters.value = false
    }

    fun clearMessage() {
        _actionMessage.value = null
    }
}
