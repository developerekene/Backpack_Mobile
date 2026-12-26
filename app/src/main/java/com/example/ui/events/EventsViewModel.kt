package com.example.ui.events

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.BackpackRepository
import com.example.data.repository.BackpackSnapshotData
import com.example.data.repository.BackpackSnapshotParser
import com.example.data.repository.EventsRepository
import com.example.util.FileUploadUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

class EventsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val backpackRepository = BackpackRepository(appContext)
    private val eventsRepository = EventsRepository(appContext)

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile

    private val _visibleEvents = MutableStateFlow<List<AppEvent>>(emptyList())
    val visibleEvents: StateFlow<List<AppEvent>> = _visibleEvents

    private val _courseScheduleEvents = MutableStateFlow<List<ScheduleEvent>>(emptyList())
    val courseScheduleEvents: StateFlow<List<ScheduleEvent>> = _courseScheduleEvents

    private val _courses = MutableStateFlow<List<CourseItem>>(emptyList())
    val courses: StateFlow<List<CourseItem>> = _courses

    private val _organizations = MutableStateFlow<List<Organization>>(emptyList())
    val organizations: StateFlow<List<Organization>> = _organizations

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
                backpackRepository.observeUserProfile(),
                backpackRepository.observeBackpackSnapshot()
            ) { profile, snap -> profile to snap }
                .flowOn(Dispatchers.Default)
                .collectLatest { (profile, snap) ->
                    _userProfile.value = profile
                    recompute(profile, snap)
                    _isLoaded.value = true
                }
        }
    }

    private fun recompute(profile: UserProfile, snap: BackpackSnapshotData) {
        val uid = backpackRepository.currentUserId().ifBlank { profile.userId }
        val roleCourses = BackpackSnapshotParser.filterCoursesForRole(snap, profile, uid)
        val roleCourseIds = roleCourses.map { it.id }.toSet()
        val (memberOrgIds, _) = LiveClassHelpers.getUserAffiliatedOrgIds(
            profile = profile,
            organizations = snap.organizations,
            courses = snap.courses,
            orgMembers = snap.orgMembers,
            enrollmentRequests = snap.enrollmentRequests
        )

        _courses.value = roleCourses
        _organizations.value = snap.organizations

        _courseScheduleEvents.value = snap.scheduleEvents.filter { it.courseId in roleCourseIds }

        val acceptedOrgIds = memberOrgIds.toMutableSet()
        snap.orgJoinRequests.forEach { jr ->
            if (jr.userId == uid && jr.status == "approved" && jr.orgId.isNotBlank()) {
                acceptedOrgIds.add(jr.orgId)
                acceptedOrgIds.add(LiveClassHelpers.normalizeOrgId(jr.orgId))
                acceptedOrgIds.add("org_${LiveClassHelpers.normalizeOrgId(jr.orgId)}")
            }
        }
        val myCourseTypes = roleCourses.mapNotNull { it.qualificationType?.ifBlank { null } }.toSet()

        val filtered = snap.appEvents.filter { evt ->
            val isOrganizer = LiveClassHelpers.isEventOrganizer(evt, profile, snap.organizations)
            if (isOrganizer) {
                true
            } else if (!evt.isApproved) {
                false
            } else if (evt.isGoLive) {
                true
            } else {
                // Private event eligibility matching Web eventEligibility.ts canJoinEvent
                val directlyAdmitted = evt.attendees.any { it.userId == uid && it.status == "going" } ||
                    evt.waitingRoom.any { it.userId == uid && it.status == "admitted" } ||
                    evt.registrations.any { it.userId == uid }
                if (directlyAdmitted) return@filter true

                val audience = evt.privateAudience
                if (audience == "anyone_invited" || (audience.isNullOrBlank() && evt.courseId.isNullOrBlank() && evt.courseType.isNullOrBlank())) {
                    return@filter true
                }

                val evtOrg = evt.orgId ?: evt.storageUid ?: evt.createdBy.id
                val inOrg = evtOrg in acceptedOrgIds || LiveClassHelpers.normalizeOrgId(evtOrg) in acceptedOrgIds
                if (!inOrg) return@filter false

                if (profile.userRole == UserRole.INSTRUCTOR) return@filter true
                if (!evt.courseId.isNullOrBlank()) return@filter evt.courseId in roleCourseIds
                if (!evt.courseType.isNullOrBlank()) return@filter evt.courseType in myCourseTypes
                true
            }
        }.sortedWith(
            compareByDescending<AppEvent> { it.liveSessionActive }
                .thenByDescending { it.createdAt }
        )

        _visibleEvents.value = filtered
    }

    fun isOrganizer(event: AppEvent): Boolean =
        LiveClassHelpers.isEventOrganizer(event, _userProfile.value, _organizations.value)

    fun canCreateEvent(): Boolean = LiveClassHelpers.canUserCreateEvent(_userProfile.value)

    fun createEvent(draft: AppEvent, onSuccess: (AppEvent) -> Unit = {}) {
        val profile = _userProfile.value ?: return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.createEvent(draft, profile)
            _isSubmitting.value = false
            result.onSuccess { created ->
                _feedback.value = "Event submitted for approval."
                onSuccess(created)
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not create event."
            }
        }
    }

    fun updateEvent(updated: AppEvent, onSuccess: (AppEvent) -> Unit = {}) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.updateEvent(updated)
            _isSubmitting.value = false
            result.onSuccess { saved ->
                _feedback.value = "Event updated."
                onSuccess(saved)
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not update event."
            }
        }
    }

    fun deleteEvent(event: AppEvent, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.deleteEvent(event)
            _isSubmitting.value = false
            result.onSuccess {
                _feedback.value = "Event deleted."
                onDeleted()
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not delete event."
            }
        }
    }

    fun toggleRegistration(event: AppEvent) {
        val profile = _userProfile.value ?: return
        if (isOrganizer(event)) {
            _feedback.value = "You are the host of this event."
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.toggleRegistration(event, profile)
            _isSubmitting.value = false
            result.onSuccess { msg -> _feedback.value = msg }
                .onFailure { _feedback.value = it.message ?: "Could not update registration." }
        }
    }

    fun startEventLiveSession(event: AppEvent, onStarted: (AppEvent) -> Unit) {
        if (!isOrganizer(event)) {
            _feedback.value = "Only the event host can start a live event."
            return
        }
        if (!event.isApproved) {
            _feedback.value = "Waiting for approval before starting live event."
            return
        }
        val availability = EventScheduleHelpers.evaluateEventAvailability(event)
        if (!availability.canJoinOrStart) {
            _feedback.value = availability.lockReason.ifBlank { availability.statusLabel }
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.startEventLiveSession(event)
            _isSubmitting.value = false
            result.onSuccess { active ->
                onStarted(active)
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not start live event."
            }
        }
    }

    fun endEventLiveSession(event: AppEvent) {
        if (!isOrganizer(event)) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.endEventLiveSession(event)
            _isSubmitting.value = false
            result.onSuccess { _feedback.value = "Live event ended." }
                .onFailure { _feedback.value = it.message ?: "Could not end live event." }
        }
    }

    fun requestWaitingRoom(event: AppEvent) {
        val profile = _userProfile.value ?: return
        if (!event.liveSessionActive) {
            _feedback.value = "Waiting for the host to start this live event."
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.requestJoinWaitingRoom(event, profile)
            _isSubmitting.value = false
            result.onSuccess {
                _feedback.value = "Request sent! Waiting for organizer acceptance."
            }.onFailure {
                _feedback.value = it.message ?: "Could not request to join."
            }
        }
    }

    fun leaveWaitingRoomOrAttendance(event: AppEvent) {
        val uid = _userProfile.value?.userId.orEmpty()
        if (uid.isBlank()) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = eventsRepository.leaveWaitingRoomOrAttendance(event, uid)
            _isSubmitting.value = false
            result.onSuccess {
                _feedback.value = "Left event queue."
            }.onFailure {
                _feedback.value = it.message ?: "Unable to leave queue."
            }
        }
    }

    fun admitWaitingUser(event: AppEvent, targetUserId: String) {
        if (!isOrganizer(event)) return
        viewModelScope.launch {
            eventsRepository.admitWaitingUser(event, targetUserId)
                .onSuccess { _feedback.value = "Participant admitted." }
        }
    }

    fun admitAllWaitingUsers(event: AppEvent) {
        if (!isOrganizer(event)) return
        viewModelScope.launch {
            eventsRepository.admitAllWaitingUsers(event)
                .onSuccess { _feedback.value = "All waiting participants admitted." }
        }
    }

    fun rejectWaitingUser(event: AppEvent, targetUserId: String) {
        if (!isOrganizer(event)) return
        viewModelScope.launch {
            eventsRepository.rejectWaitingUser(event, targetUserId)
                .onSuccess { _feedback.value = "Request declined." }
        }
    }

    fun markAttending(event: AppEvent) {
        val profile = _userProfile.value ?: return
        viewModelScope.launch {
            eventsRepository.markAttending(event, profile)
        }
    }

    fun uploadBannerImage(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = FileUploadUtil.uploadUri(appContext, uri)
            _isSubmitting.value = false
            res.onSuccess { uploaded ->
                onResult(uploaded.url)
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not upload banner image."
                onResult(null)
            }
        }
    }

    fun clearFeedback() {
        _feedback.value = null
    }
}
