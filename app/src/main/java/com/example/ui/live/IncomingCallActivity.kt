package com.example.ui.live

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.data.model.IncomingCallInfo
import com.example.ui.theme.BackpackTheme
import com.example.util.IncomingCallNotificationManager

/**
 * Full-screen lock-screen capable Incoming Call Activity (Microsoft Teams / Google Meet style).
 * Launched automatically by Android's `CallStyle` `fullScreenIntent` when the device screen is
 * off or locked, or when the user taps the incoming call heads-up notification body.
 */
class IncomingCallActivity : ComponentActivity() {

    private val currentCallState = mutableStateOf<IncomingCallInfo?>(null)
    private val systemNotificationRingingState = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenAndWakeFlags()

        val initialCall = IncomingCallNotificationManager.readIncomingCallExtras(intent)
            ?: IncomingCallNotificationManager.activeNotifiedCall.value
        if (initialCall == null || IncomingCallNotificationManager.isCallDismissed(initialCall.callKey)) {
            finishSafely()
            return
        }
        currentCallState.value = initialCall
        systemNotificationRingingState.value = intent.getBooleanExtra(
            IncomingCallNotificationManager.EXTRA_SYSTEM_NOTIFICATION_RINGING,
            true
        )
        IncomingCallNotificationManager.setIncomingCallActivityOpen(true)

        enableEdgeToEdge()

        setContent {
            val activeNotifiedCall by IncomingCallNotificationManager.activeNotifiedCall.collectAsStateWithLifecycle()
            val dismissedKeys by IncomingCallNotificationManager.dismissedCallKeys.collectAsStateWithLifecycle()
            val call = currentCallState.value

            // Auto-close immediately if the call was cancelled, ended by host, or declined elsewhere
            LaunchedEffect(activeNotifiedCall, dismissedKeys, call?.callKey) {
                val key = call?.callKey
                if (key == null || key in dismissedKeys) {
                    finishSafely()
                } else if (activeNotifiedCall == null) {
                    finishSafely()
                }
            }

            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }

            BackpackTheme(darkTheme = true) {
                if (call != null) {
                    IncomingLiveCallContent(
                        incomingCall = call,
                        // Avoid double ringtone when Android's FLAG_INSISTENT CallStyle notification is already ringing
                        playLocalRingtone = !systemNotificationRingingState.value,
                        onMuteChanged = { muted ->
                            if (muted) {
                                systemNotificationRingingState.value = false
                                IncomingCallNotificationManager.silenceIncomingCallNotification(
                                    applicationContext,
                                    call
                                )
                            } else {
                                // Play local ringtone if user explicitly unmutes inside the full-screen call screen
                                systemNotificationRingingState.value = false
                            }
                        },
                        onAccept = { acceptedCall ->
                            acceptAndLaunchMainActivity(acceptedCall)
                        },
                        onDismiss = { declinedCall ->
                            IncomingCallNotificationManager.declineIncomingCall(
                                applicationContext,
                                declinedCall
                            )
                            finishSafely()
                        },
                        onExpired = {
                            IncomingCallNotificationManager.cancelIncomingCall(
                                applicationContext,
                                call.callKey
                            )
                            finishSafely()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val updatedCall = IncomingCallNotificationManager.readIncomingCallExtras(intent)
        if (updatedCall != null) {
            currentCallState.value = updatedCall
            systemNotificationRingingState.value = intent.getBooleanExtra(
                IncomingCallNotificationManager.EXTRA_SYSTEM_NOTIFICATION_RINGING,
                true
            )
        }
    }

    override fun onDestroy() {
        IncomingCallNotificationManager.setIncomingCallActivityOpen(false)
        super.onDestroy()
    }

    private fun configureLockScreenAndWakeFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun acceptAndLaunchMainActivity(call: IncomingCallInfo) {
        IncomingCallNotificationManager.cancelIncomingCall(applicationContext, call.callKey)
        val acceptIntent = Intent(this, MainActivity::class.java).apply {
            action = IncomingCallNotificationManager.ACTION_ACCEPT_INCOMING_CALL
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            IncomingCallNotificationManager.putIncomingCallExtras(this, call)
        }

        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && keyguardManager?.isKeyguardLocked == true) {
            runCatching {
                keyguardManager.requestDismissKeyguard(
                    this,
                    object : KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() {
                            startActivity(acceptIntent)
                            finishSafely()
                        }

                        override fun onDismissCancelled() {
                            // Still deliver intent if user cancels unlock or retries
                            startActivity(acceptIntent)
                            finishSafely()
                        }

                        override fun onDismissError() {
                            startActivity(acceptIntent)
                            finishSafely()
                        }
                    }
                )
            }.onFailure {
                startActivity(acceptIntent)
                finishSafely()
            }
        } else {
            startActivity(acceptIntent)
            finishSafely()
        }
    }

    private fun finishSafely() {
        IncomingCallNotificationManager.setIncomingCallActivityOpen(false)
        if (!isFinishing && !isDestroyed) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                finishAndRemoveTask()
            } else {
                finish()
            }
        }
    }
}
