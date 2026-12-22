package com.example.ui.profile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.CourseItem
import com.example.data.model.EnrollmentRequest
import com.example.data.model.NotificationItem
import com.example.data.model.OrgMember
import com.example.data.model.Organization
import com.example.data.repository.BackpackRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ProfileAlertsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BackpackRepository(application)

    private val _notifications = MutableStateFlow<List<NotificationItem>>(emptyList())
    val notifications: StateFlow<List<NotificationItem>> = _notifications

    private val _organizations = MutableStateFlow<List<Organization>>(emptyList())
    val organizations: StateFlow<List<Organization>> = _organizations

    private val _courses = MutableStateFlow<List<CourseItem>>(emptyList())
    val courses: StateFlow<List<CourseItem>> = _courses

    private val _orgMembers = MutableStateFlow<List<OrgMember>>(emptyList())
    val orgMembers: StateFlow<List<OrgMember>> = _orgMembers

    private val _enrollmentRequests = MutableStateFlow<List<EnrollmentRequest>>(emptyList())
    val enrollmentRequests: StateFlow<List<EnrollmentRequest>> = _enrollmentRequests

    private val _selectedFilter = MutableStateFlow("All")
    val selectedFilter: StateFlow<String> = _selectedFilter

    val unreadCount = MutableStateFlow(0)

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile

    private val _profileSaveMessage = MutableStateFlow<String?>(null)
    val profileSaveMessage: StateFlow<String?> = _profileSaveMessage

    init {
        loadNotifications()
        loadOrganizations()
    }

    private fun loadNotifications() {
        val prefs = getApplication<Application>().getSharedPreferences(
            "backpack_notified_alerts",
            android.content.Context.MODE_PRIVATE
        )
        viewModelScope.launch {
            repository.observeNotifications().collectLatest { list ->
                val previousList = _notifications.value
                val alreadyNotified = prefs.getStringSet("notified_ids", emptySet()) ?: emptySet()
                val newUnreadItems = list.filter { item ->
                    !item.read &&
                        item.id.isNotBlank() &&
                        item.id !in alreadyNotified &&
                        previousList.none { prev -> prev.id == item.id }
                }
                _notifications.value = list
                unreadCount.value = list.count { !it.read }

                if (newUnreadItems.isNotEmpty()) {
                    newUnreadItems.take(3).forEach { item ->
                        com.example.util.NotificationHelper.showPushNotification(getApplication(), item)
                    }
                    val updated = (alreadyNotified + newUnreadItems.map { it.id }).toSet()
                    prefs.edit().putStringSet("notified_ids", updated).apply()
                }
            }
        }
    }

    private fun loadOrganizations() {
        viewModelScope.launch {
            repository.observeBackpackSnapshot().collectLatest { snap ->
                _organizations.value = snap.organizations
                _courses.value = snap.courses
                _orgMembers.value = snap.orgMembers
                _enrollmentRequests.value = snap.enrollmentRequests
            }
        }
    }

    fun setFilter(filter: String) {
        _selectedFilter.value = filter
    }

    fun clearProfileSaveMessage() {
        _profileSaveMessage.value = null
    }

    fun saveUserProfile(
        draft: ProfileEditDraft,
        isOrganization: Boolean,
        isStudent: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSavingProfile.value) return
        viewModelScope.launch {
            _isSavingProfile.value = true
            val res = repository.updateUserProfile(
                fullName = draft.fullName,
                headline = draft.headline,
                bio = draft.bio,
                phone = draft.phone,
                location = draft.location,
                country = draft.country,
                address = draft.address,
                website = draft.website,
                cvUrl = draft.cvUrl,
                description = draft.description,
                motto = draft.motto,
                baseCurrency = draft.baseCurrency,
                registrationId = draft.registrationId,
                accreditingBody = draft.accreditingBody,
                isOrganization = isOrganization,
                isStudent = isStudent,
                parentGuardian = draft.parentGuardian
            )
            _isSavingProfile.value = false
            res.onSuccess { msg ->
                _profileSaveMessage.value = msg
                onSuccess()
            }.onFailure { err ->
                _profileSaveMessage.value = err.message ?: "Failed to update profile."
            }
        }
    }

    fun markAsRead(notification: NotificationItem) {
        viewModelScope.launch {
            repository.markNotificationAsRead(notification.id)
            _notifications.value = _notifications.value.map {
                if (it.id == notification.id) it.copy(read = true) else it
            }
            unreadCount.value = _notifications.value.count { !it.read }
        }
    }

    fun markAllAsRead() {
        viewModelScope.launch {
            _notifications.value.forEach {
                if (!it.read) markAsRead(it)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        _notifications.value = emptyList()
        _organizations.value = emptyList()
        _selectedFilter.value = "All"
        unreadCount.value = 0
    }
}
