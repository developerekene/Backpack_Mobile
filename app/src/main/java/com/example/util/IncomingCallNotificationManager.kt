package com.example.util

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.IncomingCallInfo
import com.example.data.repository.LiveCallInClient
import com.example.ui.live.IncomingCallActivity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates native Teams / Google Meet style full-screen incoming call notifications
 * using Android's `NotificationCompat.CallStyle.forIncomingCall` + `setFullScreenIntent`.
 *
 * Behavior across device states:
 * - Screen locked or turned off: wakes screen and launches `IncomingCallActivity` full-screen over lock screen.
 * - Screen unlocked in another app: displays high-priority heads-up CallStyle notification with
 *   native Answer / Decline actions and loops ringtone (`FLAG_INSISTENT`); tapping body opens full-screen call screen.
 * - App in foreground: coordinates with `IncomingLiveCallModal` / `IncomingCallActivity` so ringtone
 *   never double-plays and actions stay synchronized.
 */
object IncomingCallNotificationManager {

    const val CALL_CHANNEL_ID = "backpack_incoming_calls_v1"
    private const val CALL_CHANNEL_NAME = "Incoming Live Calls"
    private const val CALL_CHANNEL_DESC = "Full-screen ringing alerts for incoming Backpack live classes, live events, and direct call-ins"
    const val INCOMING_CALL_NOTIFICATION_ID = 9411

    const val ACTION_FULL_SCREEN_INCOMING_CALL = "com.devekene.backpack.action.FULL_SCREEN_INCOMING_CALL"
    const val ACTION_ACCEPT_INCOMING_CALL = "com.devekene.backpack.action.ACCEPT_INCOMING_CALL"
    const val ACTION_DECLINE_INCOMING_CALL = "com.devekene.backpack.action.DECLINE_INCOMING_CALL"

    private const val EXTRA_CALL_KEY = "extra_inc_call_key"
    private const val EXTRA_CALL_TITLE = "extra_inc_call_title"
    private const val EXTRA_CALL_HOST = "extra_inc_call_host"
    private const val EXTRA_CALL_ORG = "extra_inc_call_org"
    private const val EXTRA_CALL_IS_EVENT = "extra_inc_call_is_event"
    private const val EXTRA_CALL_COURSE_ID = "extra_inc_call_course_id"
    private const val EXTRA_CALL_EVENT_ID = "extra_inc_call_event_id"
    private const val EXTRA_CALL_SCHEDULE_ID = "extra_inc_call_schedule_id"
    private const val EXTRA_CALL_ROOM = "extra_inc_call_room"
    private const val EXTRA_CALL_IN_ID = "extra_inc_call_in_id"
    private const val EXTRA_CALL_IN_NOTE = "extra_inc_call_in_note"
    private const val EXTRA_CALL_CALLER_ROLE = "extra_inc_call_caller_role"
    private const val EXTRA_CALL_EXPIRES_AT = "extra_inc_call_expires_at"
    private const val EXTRA_CALL_JOIN_URL = "extra_inc_call_join_url"
    const val EXTRA_SYSTEM_NOTIFICATION_RINGING = "extra_system_notification_ringing"

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeNotifiedCall = MutableStateFlow<IncomingCallInfo?>(null)
    val activeNotifiedCall: StateFlow<IncomingCallInfo?> = _activeNotifiedCall.asStateFlow()

    private val _dismissedCallKeys = MutableStateFlow<Set<String>>(emptySet())
    val dismissedCallKeys: StateFlow<Set<String>> = _dismissedCallKeys.asStateFlow()

    private val _isIncomingCallActivityOpen = MutableStateFlow(false)
    val isIncomingCallActivityOpen: StateFlow<Boolean> = _isIncomingCallActivityOpen.asStateFlow()

    private val _isMainActivityResumed = MutableStateFlow(false)
    val isMainActivityResumed: StateFlow<Boolean> = _isMainActivityResumed.asStateFlow()

    @Volatile
    private var isLifecycleRegistered = false

    fun registerLifecycleTracker(application: Application) {
        if (isLifecycleRegistered) return
        isLifecycleRegistered = true
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                when (activity) {
                    is MainActivity -> _isMainActivityResumed.value = true
                    is IncomingCallActivity -> _isIncomingCallActivityOpen.value = true
                }
            }

            override fun onActivityPaused(activity: Activity) {
                when (activity) {
                    is MainActivity -> _isMainActivityResumed.value = false
                    is IncomingCallActivity -> _isIncomingCallActivityOpen.value = false
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                if (activity is IncomingCallActivity) {
                    _isIncomingCallActivityOpen.value = false
                }
            }
        })
    }

    fun setIncomingCallActivityOpen(open: Boolean) {
        _isIncomingCallActivityOpen.value = open
    }

    /**
     * Returns true when MainActivity is actively visible on an unlocked, interactive screen.
     * When false (screen off, lock screen, or user in another app), call push notifications
     * MUST fire the full-screen CallStyle notification.
     */
    fun isAppActivelyVisibleToUser(context: Context): Boolean {
        if (!_isMainActivityResumed.value) return false
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (powerManager != null && !powerManager.isInteractive) return false
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguardManager != null && keyguardManager.isKeyguardLocked) return false
        return true
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.canUseFullScreenIntent() ?: true
        } else {
            true
        }
    }

    fun openFullScreenIntentSettings(context: Context) {
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    putExtra(Settings.EXTRA_CHANNEL_ID, CALL_CHANNEL_ID)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun createCallNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val channel = NotificationChannel(
                    CALL_CHANNEL_ID,
                    CALL_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CALL_CHANNEL_DESC
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 600L, 750L, 600L, 1200L)
                    setSound(ringtoneUri, audioAttrs)
                    setBypassDnd(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun isCallDismissed(callKey: String): Boolean {
        return callKey.isNotBlank() && callKey in _dismissedCallKeys.value
    }

    fun markCallDismissed(callKey: String) {
        if (callKey.isBlank()) return
        _dismissedCallKeys.value = _dismissedCallKeys.value + callKey
    }

    fun showIncomingCallNotification(
        context: Context,
        call: IncomingCallInfo,
        silent: Boolean = false
    ) {
        if (call.callKey.isBlank() || isCallDismissed(call.callKey)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) return
        }

        createCallNotificationChannel(context)
        _activeNotifiedCall.value = call

        val fullScreenIntent = Intent(context, IncomingCallActivity::class.java).apply {
            action = ACTION_FULL_SCREEN_INCOMING_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putIncomingCallExtras(this, call)
            putExtra(EXTRA_SYSTEM_NOTIFICATION_RINGING, !silent)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            INCOMING_CALL_NOTIFICATION_ID,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val acceptIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_ACCEPT_INCOMING_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putIncomingCallExtras(this, call)
        }
        val acceptPendingIntent = PendingIntent.getActivity(
            context,
            INCOMING_CALL_NOTIFICATION_ID + 1,
            acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, IncomingCallActionReceiver::class.java).apply {
            action = ACTION_DECLINE_INCOMING_CALL
            putIncomingCallExtras(this, call)
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            context,
            INCOMING_CALL_NOTIFICATION_ID + 2,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerName = call.hostName.ifBlank { "Backpack" }
        val callerPerson = Person.Builder()
            .setName(callerName)
            .setImportant(true)
            .build()

        val callSubtitle = buildString {
            val label = when {
                !call.callInId.isNullOrBlank() -> "Direct call-in"
                call.isEventCall -> "Live Event"
                else -> "Live Class"
            }
            append(label)
            if (call.title.isNotBlank()) {
                append(" · ")
                append(call.title)
            }
        }

        val timeoutMs = call.expiresAtMs?.let { exp ->
            (exp - System.currentTimeMillis()).coerceIn(10_000L, 60_000L)
        } ?: 55_000L

        val callStyle = NotificationCompat.CallStyle
            .forIncomingCall(callerPerson, declinePendingIntent, acceptPendingIntent)
            .setIsVideo(true)

        val builder = NotificationCompat.Builder(context, CALL_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_backpack)
            .setContentTitle(callerName)
            .setContentText(callSubtitle)
            .setStyle(callStyle)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(silent)
            .setSilent(silent)
            .setTimeoutAfter(timeoutMs)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)

        if (!silent) {
            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            builder.setSound(ringtoneUri)
            builder.setVibrate(longArrayOf(0L, 600L, 750L, 600L, 1200L))
        }

        val notification = builder.build().apply {
            if (!silent) {
                flags = flags or Notification.FLAG_INSISTENT
            }
        }

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(INCOMING_CALL_NOTIFICATION_ID, notification)
        }
    }

    /**
     * Silences the active ringing system call notification without dismissing the incoming call.
     */
    fun silenceIncomingCallNotification(context: Context, call: IncomingCallInfo) {
        if (_activeNotifiedCall.value?.callKey != call.callKey) return
        showIncomingCallNotification(context = context, call = call, silent = true)
    }

    /**
     * Cancels the incoming call notification and signals any open `IncomingCallActivity` to close.
     */
    fun cancelIncomingCall(context: Context, callKey: String? = null) {
        val current = _activeNotifiedCall.value
        if (callKey == null || current == null || current.callKey == callKey) {
            _activeNotifiedCall.value = null
            runCatching {
                NotificationManagerCompat.from(context).cancel(INCOMING_CALL_NOTIFICATION_ID)
            }
        }
    }

    /**
     * Declines an incoming call from either the notification pill or `IncomingCallActivity`:
     * cancels the notification, records dismissal so it won't re-ring, and sends `"declined"`
     * to the KeySafe/Firestore call-in backend if applicable.
     */
    fun declineIncomingCall(
        context: Context,
        call: IncomingCallInfo,
        onComplete: (() -> Unit)? = null
    ) {
        markCallDismissed(call.callKey)
        call.callInId?.takeIf { it.isNotBlank() }?.let { markCallDismissed(it) }
        cancelIncomingCall(context, call.callKey)

        val directCallInId = call.callInId
        if (!directCallInId.isNullOrBlank()) {
            backgroundScope.launch {
                runCatching {
                    val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
                    LiveCallInClient.respondToLiveCallIn(
                        callInId = directCallInId,
                        roomName = call.roomName,
                        status = "declined",
                        courseId = call.courseId,
                        eventId = call.eventId,
                        senderId = uid
                    )
                }
                onComplete?.invoke()
            }
        } else {
            onComplete?.invoke()
        }
    }

    fun putIncomingCallExtras(intent: Intent, call: IncomingCallInfo) {
        intent.putExtra(EXTRA_CALL_KEY, call.callKey)
        intent.putExtra(EXTRA_CALL_TITLE, call.title)
        intent.putExtra(EXTRA_CALL_HOST, call.hostName)
        intent.putExtra(EXTRA_CALL_ORG, call.orgName)
        intent.putExtra(EXTRA_CALL_IS_EVENT, call.isEventCall)
        intent.putExtra(EXTRA_CALL_COURSE_ID, call.courseId)
        intent.putExtra(EXTRA_CALL_EVENT_ID, call.eventId)
        intent.putExtra(EXTRA_CALL_SCHEDULE_ID, call.scheduleEventId)
        intent.putExtra(EXTRA_CALL_ROOM, call.roomName)
        intent.putExtra(EXTRA_CALL_IN_ID, call.callInId)
        intent.putExtra(EXTRA_CALL_IN_NOTE, call.callInNote)
        intent.putExtra(EXTRA_CALL_CALLER_ROLE, call.callerRole)
        call.expiresAtMs?.let { intent.putExtra(EXTRA_CALL_EXPIRES_AT, it) }
        intent.putExtra(EXTRA_CALL_JOIN_URL, call.joinUrl)
    }

    fun readIncomingCallExtras(intent: Intent?): IncomingCallInfo? {
        if (intent == null) return null
        val callKey = intent.getStringExtra(EXTRA_CALL_KEY)?.trim().orEmpty()
        val roomName = intent.getStringExtra(EXTRA_CALL_ROOM)?.trim().orEmpty()
        if (callKey.isBlank() && roomName.isBlank()) return null

        val expiresAt = if (intent.hasExtra(EXTRA_CALL_EXPIRES_AT)) {
            intent.getLongExtra(EXTRA_CALL_EXPIRES_AT, 0L).takeIf { it > 0L }
        } else {
            null
        }
        return IncomingCallInfo(
            callKey = callKey.ifBlank { "call_$roomName" },
            title = intent.getStringExtra(EXTRA_CALL_TITLE)?.ifBlank { null } ?: "Live Session",
            hostName = intent.getStringExtra(EXTRA_CALL_HOST)?.ifBlank { null } ?: "Backpack Host",
            orgName = intent.getStringExtra(EXTRA_CALL_ORG)?.ifBlank { null },
            isEventCall = intent.getBooleanExtra(EXTRA_CALL_IS_EVENT, false),
            courseId = intent.getStringExtra(EXTRA_CALL_COURSE_ID)?.ifBlank { null },
            eventId = intent.getStringExtra(EXTRA_CALL_EVENT_ID)?.ifBlank { null },
            scheduleEventId = intent.getStringExtra(EXTRA_CALL_SCHEDULE_ID)?.ifBlank { null },
            roomName = roomName.ifBlank { "backpack-live" },
            callInId = intent.getStringExtra(EXTRA_CALL_IN_ID)?.ifBlank { null },
            callInNote = intent.getStringExtra(EXTRA_CALL_IN_NOTE)?.ifBlank { null },
            callerRole = intent.getStringExtra(EXTRA_CALL_CALLER_ROLE)?.ifBlank { null },
            expiresAtMs = expiresAt,
            joinUrl = intent.getStringExtra(EXTRA_CALL_JOIN_URL)?.ifBlank { null }
        )
    }
}

/**
 * Handles the red "Decline" action directly from the system `CallStyle` notification pill
 * without opening `MainActivity` over the user's current screen or lock screen.
 */
class IncomingCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != IncomingCallNotificationManager.ACTION_DECLINE_INCOMING_CALL) return
        val call = IncomingCallNotificationManager.readIncomingCallExtras(intent)
        if (call == null) {
            IncomingCallNotificationManager.cancelIncomingCall(context)
            return
        }
        val pendingResult = goAsync()
        IncomingCallNotificationManager.declineIncomingCall(context.applicationContext, call) {
            runCatching { pendingResult.finish() }
        }
    }
}
