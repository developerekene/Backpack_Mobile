package com.example.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Lightweight bridge allowing the ongoing call notification and System PiP RemoteActions
 * to invoke active live-call controls without binding or leaking Activity instances.
 */
object LiveCallServiceBridge {
    @Volatile
    var onToggleMic: (() -> Unit)? = null

    @Volatile
    var onLeaveCall: (() -> Unit)? = null

    fun clear() {
        onToggleMic = null
        onLeaveCall = null
    }
}

/**
 * Android 14+ compliant Foreground Service (camera + microphone + mediaPlayback) that keeps:
 * 1. LiveKit microphone AND camera video capture active when the phone screen is off or locked.
 * 2. WebRTC voice/video transport alive via a partial CPU WakeLock + low-latency WifiLock
 *    while navigating inside Backpack, switching to other apps, or turning the screen off.
 * 3. An ongoing call notification with tap-to-return, Mute/Unmute, and Leave actions.
 */
class LiveCallForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var callStartTimestampMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                releaseLocks()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MIC -> {
                LiveCallServiceBridge.onToggleMic?.invoke()
                return START_NOT_STICKY
            }
            ACTION_LEAVE_CALL -> {
                LiveCallServiceBridge.onLeaveCall?.invoke()
                releaseLocks()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val roomTitle = intent?.getStringExtra(EXTRA_ROOM_TITLE)?.ifBlank { null } ?: "Backpack Live Call"
        val isMicEnabled = intent?.getBooleanExtra(EXTRA_MIC_ENABLED, true) ?: true
        val isCameraEnabled = intent?.getBooleanExtra(EXTRA_CAMERA_ENABLED, false) ?: false
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE)?.ifBlank { null }
        if (callStartTimestampMs == 0L || intent?.getBooleanExtra(EXTRA_RESET_TIMER, false) == true) {
            callStartTimestampMs = System.currentTimeMillis()
        }

        acquireLocks()
        val notification = buildNotification(
            roomTitle = roomTitle,
            isMicEnabled = isMicEnabled,
            isCameraEnabled = isCameraEnabled,
            subtitle = subtitle
        )

        startForegroundWithBestPermittedTypes(notification)
        return START_NOT_STICKY
    }

    private fun startForegroundWithBestPermittedTypes(notification: Notification) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification)
            return
        }

        val hasRecordAudio = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasCamera = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val candidateTypes = mutableListOf<Int>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var fullMask = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (hasRecordAudio) {
                fullMask = fullMask or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (hasCamera) {
                fullMask = fullMask or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            candidateTypes.add(fullMask)

            // Fallback 1: microphone + mediaPlayback if OS blocks camera FGS upgrade from background
            if (hasRecordAudio) {
                val micMask = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                if (micMask !in candidateTypes) candidateTypes.add(micMask)
            }
            // Fallback 2: camera + mediaPlayback
            if (hasCamera) {
                val camMask = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                if (camMask !in candidateTypes) candidateTypes.add(camMask)
            }
        }
        if (ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK !in candidateTypes) {
            candidateTypes.add(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        }

        for (typeMask in candidateTypes) {
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, typeMask)
                return
            } catch (se: SecurityException) {
                Log.w(TAG, "FGS type mask $typeMask denied by OS; trying fallback", se)
            }
        }
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Backpack:LiveCallWakeLock"
                )?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                // Max 6-hour safety timeout; released immediately when call ends
                wakeLock?.acquire(6L * 60L * 60L * 1000L)
            }
        }

        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockMode, "Backpack:LiveCallWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null

        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        wifiLock = null
        callStartTimestampMs = 0L
    }

    private fun buildNotification(
        roomTitle: String,
        isMicEnabled: Boolean,
        isCameraEnabled: Boolean,
        subtitle: String?
    ): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ongoing Live Calls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps your camera, microphone, and audio active during Backpack live calls, including with the screen off"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }

        val returnIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EXPAND_LIVE_CALL, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            returnIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleMicIntent = Intent(this, LiveCallForegroundService::class.java).apply {
            action = ACTION_TOGGLE_MIC
        }
        val toggleMicPendingIntent = PendingIntent.getService(
            this,
            NOTIFICATION_ID + 1,
            toggleMicIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val leaveIntent = Intent(this, LiveCallForegroundService::class.java).apply {
            action = ACTION_LEAVE_CALL
        }
        val leavePendingIntent = PendingIntent.getService(
            this,
            NOTIFICATION_ID + 2,
            leaveIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val statusLine = buildString {
            append(if (isMicEnabled) "Mic active" else "Mic muted")
            append(if (isCameraEnabled) " · Video on" else " · Video off")
            if (!subtitle.isNullOrBlank()) {
                append(" · ")
                append(subtitle)
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_backpack)
            .setContentTitle(roomTitle)
            .setContentText(statusLine)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setSilent(true)
            .setUsesChronometer(true)
            .setWhen(callStartTimestampMs)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentPendingIntent)
            .addAction(
                if (isMicEnabled) android.R.drawable.ic_lock_silent_mode else android.R.drawable.ic_btn_speak_now,
                if (isMicEnabled) "Mute" else "Unmute",
                toggleMicPendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Leave",
                leavePendingIntent
            )
            .build()
    }

    companion object {
        private const val TAG = "LiveCallFgService"
        private const val CHANNEL_ID = "backpack_live_call_ongoing"
        private const val NOTIFICATION_ID = 42090

        const val EXTRA_EXPAND_LIVE_CALL = "extra_expand_live_call"

        private const val ACTION_START_OR_UPDATE = "com.devekene.backpack.action.LIVE_CALL_START_UPDATE"
        private const val ACTION_STOP = "com.devekene.backpack.action.LIVE_CALL_STOP"
        private const val ACTION_TOGGLE_MIC = "com.devekene.backpack.action.LIVE_CALL_TOGGLE_MIC"
        private const val ACTION_LEAVE_CALL = "com.devekene.backpack.action.LIVE_CALL_LEAVE"

        private const val EXTRA_ROOM_TITLE = "extra_room_title"
        private const val EXTRA_MIC_ENABLED = "extra_mic_enabled"
        private const val EXTRA_CAMERA_ENABLED = "extra_camera_enabled"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_RESET_TIMER = "extra_reset_timer"

        fun startOrUpdate(
            context: Context,
            roomTitle: String,
            isMicEnabled: Boolean,
            isCameraEnabled: Boolean = false,
            subtitle: String? = null,
            resetTimer: Boolean = false
        ) {
            runCatching {
                val intent = Intent(context, LiveCallForegroundService::class.java).apply {
                    action = ACTION_START_OR_UPDATE
                    putExtra(EXTRA_ROOM_TITLE, roomTitle)
                    putExtra(EXTRA_MIC_ENABLED, isMicEnabled)
                    putExtra(EXTRA_CAMERA_ENABLED, isCameraEnabled)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                    putExtra(EXTRA_RESET_TIMER, resetTimer)
                }
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start/update LiveCallForegroundService", err)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, LiveCallForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.stopService(intent)
            }
        }
    }
}
