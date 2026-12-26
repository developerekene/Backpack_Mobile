package com.example

import android.app.Application
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.statusBarsPadding
import com.example.core.ads.AdMobManager
import com.example.core.deeplink.DeepLinkParser
import com.example.core.deeplink.DeepLinkTarget
import com.example.core.network.NetworkMonitor
import com.example.core.preferences.AppPreferencesStore
import com.example.core.preferences.AppUserPreferences
import com.example.core.preferences.LocalAppPreferences
import com.example.core.preferences.ThemeMode
import com.example.core.ui.BiometricLockOverlay
import com.example.core.update.PlayUpdateManager
import com.example.core.update.PlayUpdateNotificationBanner
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.AuthState
import com.example.ui.auth.AuthViewModel
import com.example.ui.auth.SuspendedAccountScreen
import com.example.ui.capture.CaptureViewModel
import com.example.ui.courses.CoursesViewModel
import com.example.ui.events.EventsViewModel
import com.example.ui.home.HomeViewModel
import com.example.ui.journal.JournalViewModel
import com.example.ui.live.LiveCallViewModel
import com.example.ui.main.MainScreen
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.polls.PollsViewModel
import com.example.ui.profile.ProfileAlertsViewModel
import com.example.ui.progress.ProgressViewModel
import com.example.ui.splash.SplashScreen
import com.example.ui.submissions.SubmissionsViewModel
import com.example.ui.accessibility.ColorFilterOverlay
import com.example.ui.accessibility.ReadingFocusRulerOverlay
import com.example.ui.theme.BackpackTheme
import com.example.data.model.IncomingCallInfo
import com.example.util.FirebaseInitHelper
import com.example.util.IncomingCallNotificationManager
import com.example.util.LiveCallForegroundService
import com.example.util.LiveCallServiceBridge
import com.example.util.NotificationHelper

class MainActivity : ComponentActivity() {
    companion object {
        private const val ACTION_PIP_CALL_CONTROL = "com.devekene.backpack.action.PIP_CALL_CONTROL"
        private const val EXTRA_PIP_CONTROL_TYPE = "extra_pip_control_type"
        private const val PIP_CONTROL_TOGGLE_MIC = 1
        private const val PIP_CONTROL_LEAVE_CALL = 2
    }

    private val pendingDestination = mutableStateOf<String?>(null)
    private val pendingDeepLink = mutableStateOf<DeepLinkTarget?>(null)
    private val pendingAcceptedCall = mutableStateOf<IncomingCallInfo?>(null)
    private val expandLiveCallTick = mutableStateOf(0)
    private val isInPipModeState = mutableStateOf(false)
    private val isAppLockedState = mutableStateOf(false)
    private var isLiveCallActive: Boolean = false
    private var isLiveCallMicEnabled: Boolean = true
    private var pipSourceRect: android.graphics.Rect? = null
    private var suppressAutoPipOnce: Boolean = false
    private var hasCompletedInitialResume: Boolean = false

    private lateinit var preferencesStore: AppPreferencesStore
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var playUpdateManager: PlayUpdateManager

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CALL_CONTROL) return
            when (intent.getIntExtra(EXTRA_PIP_CONTROL_TYPE, 0)) {
                PIP_CONTROL_TOGGLE_MIC -> LiveCallServiceBridge.onToggleMic?.invoke()
                PIP_CONTROL_LEAVE_CALL -> LiveCallServiceBridge.onLeaveCall?.invoke()
            }
        }
    }

    private val playUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { /* Play Core handles download progress via InstallStateUpdatedListener */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(
            this,
            pipControlReceiver,
            IntentFilter(ACTION_PIP_CALL_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        FirebaseInitHelper.ensureInitialized(applicationContext)
        NotificationHelper.createNotificationChannel(applicationContext)
        preferencesStore = AppPreferencesStore.getInstance(applicationContext)
        networkMonitor = NetworkMonitor(applicationContext)
        playUpdateManager = PlayUpdateManager(applicationContext)
        playUpdateManager.checkForUpdates()

        pendingDestination.value = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_DESTINATION)
        pendingDeepLink.value = DeepLinkParser.parse(intent?.data)
        extractAcceptedCallFromIntent(intent)?.let { accepted ->
            IncomingCallNotificationManager.cancelIncomingCall(applicationContext, accepted.callKey)
            pendingAcceptedCall.value = accepted
        }

        if (preferencesStore.preferences.value.biometricLockEnabled && pendingAcceptedCall.value == null) {
            isAppLockedState.value = true
        }

        enableEdgeToEdge()

        setContent {
            val preferences by preferencesStore.preferences.collectAsStateWithLifecycle()
            val isOnline by networkMonitor.isOnline.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDarkMode = when (preferences.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // Sync system status/navigation bar icon contrast dynamically with active theme
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDarkMode
                controller.isAppearanceLightNavigationBars = !isDarkMode
            }

            val acceptedCall by pendingAcceptedCall
            var isSplashVisible by rememberSaveable { mutableStateOf(acceptedCall == null) }
            val destination by pendingDestination
            val deepLinkTarget by pendingDeepLink
            val playUpdateState by playUpdateManager.state.collectAsStateWithLifecycle()
            var isOnboardingCompleted by rememberSaveable {
                mutableStateOf(!destination.isNullOrBlank() || deepLinkTarget != null || acceptedCall != null)
            }
            if (acceptedCall != null) {
                isSplashVisible = false
                isOnboardingCompleted = true
            }
            val isInPipMode by isInPipModeState
            val isAppLocked by isAppLockedState

            val baseDensity = LocalDensity.current
            val effectiveFontMult = preferences.effectiveFontMultiplier()
            val scaledDensity = remember(baseDensity, effectiveFontMult) {
                Density(
                    density = baseDensity.density,
                    fontScale = baseDensity.fontScale * effectiveFontMult
                )
            }

            CompositionLocalProvider(
                LocalDensity provides scaledDensity,
                LocalAppPreferences provides preferences
            ) {
                BackpackTheme(
                    darkTheme = isDarkMode,
                    highContrast = preferences.highContrast,
                    dyslexicFont = preferences.dyslexicFont,
                    lineSpacing = preferences.lineSpacing
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            when {
                                isSplashVisible -> {
                                    SplashScreen(
                                        onSplashFinished = { isSplashVisible = false }
                                    )
                                }
                                !isOnboardingCompleted -> {
                                    OnboardingScreen(
                                        onFinished = { isOnboardingCompleted = true }
                                    )
                                }
                                else -> {
                                    BackpackApp(
                                        application = application,
                                        isDarkMode = isDarkMode,
                                        isOnline = isOnline,
                                        preferences = preferences,
                                        preferencesStore = preferencesStore,
                                        isInPipMode = isInPipMode,
                                        isAppLocked = isAppLocked,
                                        expandLiveCallTick = expandLiveCallTick.value,
                                        onUnlockApp = { isAppLockedState.value = false },
                                        onToggleTheme = { preferencesStore.toggleDarkTheme(isDarkMode) },
                                        onActiveLiveCallChanged = { active, micEnabled ->
                                            val changed = isLiveCallActive != active || isLiveCallMicEnabled != micEnabled
                                            isLiveCallActive = active
                                            isLiveCallMicEnabled = micEnabled
                                            if (!active) {
                                                pipSourceRect = null
                                                suppressAutoPipOnce = false
                                            }
                                            if (changed) {
                                                updateSystemPipParams()
                                            }
                                        },
                                        onPipSourceRectChanged = { rect ->
                                            if (rect != pipSourceRect) {
                                                pipSourceRect = rect
                                                if (isLiveCallActive) {
                                                    updateSystemPipParams()
                                                }
                                            }
                                        },
                                        onSuppressNextAutoPip = {
                                            suppressAutoPipOnce = true
                                            if (isLiveCallActive) {
                                                updateSystemPipParams()
                                            }
                                        },
                                        onEnterPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            { enterCallPipMode() }
                                        } else {
                                            null
                                        },
                                        initialDestination = destination,
                                        onDestinationHandled = { pendingDestination.value = null },
                                        pendingDeepLink = deepLinkTarget,
                                        onDeepLinkHandled = { pendingDeepLink.value = null },
                                        pendingAcceptedCall = acceptedCall,
                                        onAcceptedCallHandled = { pendingAcceptedCall.value = null }
                                    )
                                }
                            }

                            if (!isSplashVisible && !isInPipMode) {
                                ColorFilterOverlay(
                                    colorFilter = preferences.colorFilter,
                                    intensity = preferences.colorFilterIntensity
                                )
                                ReadingFocusRulerOverlay(
                                    enabled = preferences.readingRulerEnabled,
                                    heightDp = preferences.readingRulerHeightDp,
                                    dimAlpha = preferences.readingRulerDim,
                                    onChangeHeight = { h -> preferencesStore.setReadingRulerHeightDp(h) },
                                    onDisable = { preferencesStore.setReadingRulerEnabled(false) }
                                )
                                PlayUpdateNotificationBanner(
                                    state = playUpdateState,
                                    onStartUpdate = { playUpdateManager.startUpdate(playUpdateLauncher) },
                                    onCompleteUpdate = { playUpdateManager.completeUpdate() },
                                    onDismiss = { playUpdateManager.dismissBanner() },
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .statusBarsPadding()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        networkMonitor.start()
        playUpdateManager.checkForUpdates()
        if (hasCompletedInitialResume &&
            preferencesStore.preferences.value.biometricLockEnabled &&
            !isLiveCallActive &&
            pendingAcceptedCall.value == null
        ) {
            isAppLockedState.value = true
        } else if (hasCompletedInitialResume && !isLiveCallActive && !isAppLockedState.value && pendingAcceptedCall.value == null) {
            // Families-compliant App Open Ad (4-min cooldown, never interrupts cold start or live calls)
            AdMobManager.showAppOpenIfReady(this)
        }
        hasCompletedInitialResume = true
    }

    override fun onStop() {
        super.onStop()
        networkMonitor.stop()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipControlReceiver) }
        super.onDestroy()
        if (::playUpdateManager.isInitialized) {
            playUpdateManager.unregister()
        }
    }

    override fun onResume() {
        super.onResume()
        suppressAutoPipOnce = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPipModeState.value = isInPictureInPictureMode
        }
        updateSystemPipParams()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // On API 31+, setAutoEnterEnabled(true) covers swipe-to-home gestures, while
        // onUserLeaveHint() still ensures automatic PiP when leaving via Recents,
        // notifications, external intents, or OEM launchers across all API >= 26 devices.
        if (isLiveCallActive &&
            !isInPictureInPictureMode &&
            !isInPipModeState.value &&
            !suppressAutoPipOnce &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        ) {
            enterCallPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            suppressAutoPipOnce = false
            updateSystemPipParams()
        }
    }

    private fun supportsSystemPip(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildCallPipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))

        if (isLiveCallActive) {
            val micIntent = Intent(ACTION_PIP_CALL_CONTROL).apply {
                setPackage(packageName)
                putExtra(EXTRA_PIP_CONTROL_TYPE, PIP_CONTROL_TOGGLE_MIC)
            }
            val micPendingIntent = PendingIntent.getBroadcast(
                this,
                PIP_CONTROL_TOGGLE_MIC,
                micIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val micLabel = if (isLiveCallMicEnabled) "Mute" else "Unmute"
            val micIcon = Icon.createWithResource(
                this,
                if (isLiveCallMicEnabled) android.R.drawable.ic_lock_silent_mode_off
                else android.R.drawable.ic_lock_silent_mode
            )

            val leaveIntent = Intent(ACTION_PIP_CALL_CONTROL).apply {
                setPackage(packageName)
                putExtra(EXTRA_PIP_CONTROL_TYPE, PIP_CONTROL_LEAVE_CALL)
            }
            val leavePendingIntent = PendingIntent.getBroadcast(
                this,
                PIP_CONTROL_LEAVE_CALL,
                leaveIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val leaveIcon = Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel)

            builder.setActions(
                listOf(
                    RemoteAction(micIcon, micLabel, micLabel, micPendingIntent),
                    RemoteAction(leaveIcon, "Leave", "Leave live call", leavePendingIntent)
                )
            )
        } else {
            builder.setActions(emptyList())
        }

        val currentRect = pipSourceRect
        if (isLiveCallActive && currentRect != null && !currentRect.isEmpty) {
            builder.setSourceRectHint(currentRect)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter && !suppressAutoPipOnce)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updateSystemPipParams() {
        if (!supportsSystemPip()) return
        runCatching {
            setPictureInPictureParams(buildCallPipParams(autoEnter = isLiveCallActive))
        }
    }

    private fun enterCallPipMode() {
        if (!supportsSystemPip()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode) return
        runCatching {
            enterPictureInPictureMode(buildCallPipParams(autoEnter = isLiveCallActive))
        }
    }

    private fun extractAcceptedCallFromIntent(intent: Intent?): IncomingCallInfo? {
        if (intent?.action != IncomingCallNotificationManager.ACTION_ACCEPT_INCOMING_CALL) return null
        return IncomingCallNotificationManager.readIncomingCallExtras(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(LiveCallForegroundService.EXTRA_EXPAND_LIVE_CALL, false)) {
            expandLiveCallTick.value = expandLiveCallTick.value + 1
        }
        extractAcceptedCallFromIntent(intent)?.let { accepted ->
            IncomingCallNotificationManager.cancelIncomingCall(applicationContext, accepted.callKey)
            isAppLockedState.value = false
            pendingAcceptedCall.value = accepted
        }
        val dest = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_DESTINATION)
        if (!dest.isNullOrBlank()) {
            pendingDestination.value = dest
        }
        DeepLinkParser.parse(intent.data)?.let { target ->
            pendingDeepLink.value = target
        }
    }
}

@Composable
fun BackpackApp(
    application: Application,
    isDarkMode: Boolean,
    isOnline: Boolean,
    preferences: AppUserPreferences,
    preferencesStore: AppPreferencesStore,
    isInPipMode: Boolean,
    isAppLocked: Boolean,
    expandLiveCallTick: Int,
    onUnlockApp: () -> Unit,
    onToggleTheme: () -> Unit,
    onActiveLiveCallChanged: (active: Boolean, micEnabled: Boolean) -> Unit,
    onPipSourceRectChanged: (android.graphics.Rect?) -> Unit = {},
    onSuppressNextAutoPip: () -> Unit = {},
    onEnterPip: (() -> Unit)?,
    initialDestination: String? = null,
    onDestinationHandled: () -> Unit = {},
    pendingDeepLink: DeepLinkTarget? = null,
    onDeepLinkHandled: () -> Unit = {},
    pendingAcceptedCall: IncomingCallInfo? = null,
    onAcceptedCallHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val factory = remember(application) {
        ViewModelProvider.AndroidViewModelFactory.getInstance(application)
    }
    val authViewModel: AuthViewModel = viewModel(factory = factory)
    val authState by authViewModel.authState.collectAsStateWithLifecycle()
    val sessionToken by authViewModel.sessionToken.collectAsStateWithLifecycle()

    when (val state = authState) {
        is AuthState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        is AuthState.Authenticated -> {
            if (isAppLocked && preferences.biometricLockEnabled) {
                BiometricLockOverlay(
                    userName = state.user.name.ifBlank { state.user.displayName },
                    onUnlocked = onUnlockApp,
                    onSignOut = {
                        onUnlockApp()
                        preferencesStore.setBiometricLockEnabled(false)
                        NotificationHelper.clearAllNotifications(context)
                        authViewModel.signOut()
                    }
                )
                return
            }

            key(state.user.userId, sessionToken) {
                val sessionStoreOwner = remember(state.user.userId, sessionToken) {
                    object : ViewModelStoreOwner {
                        override val viewModelStore = ViewModelStore()
                    }
                }

                DisposableEffect(sessionStoreOwner) {
                    onDispose {
                        sessionStoreOwner.viewModelStore.clear()
                    }
                }

                CompositionLocalProvider(LocalViewModelStoreOwner provides sessionStoreOwner) {
                    val homeViewModel: HomeViewModel = viewModel(factory = factory)
                    val coursesViewModel: CoursesViewModel = viewModel(factory = factory)
                    val captureViewModel: CaptureViewModel = viewModel(factory = factory)
                    val profileAlertsViewModel: ProfileAlertsViewModel = viewModel(factory = factory)
                    val progressViewModel: ProgressViewModel = viewModel(factory = factory)
                    val submissionsViewModel: SubmissionsViewModel = viewModel(factory = factory)
                    val eventsViewModel: EventsViewModel = viewModel(factory = factory)
                    val journalViewModel: JournalViewModel = viewModel(factory = factory)
                    val pollsViewModel: PollsViewModel = viewModel(factory = factory)
                    val liveCallViewModel: LiveCallViewModel = viewModel(factory = factory)

                    val liveProfile by homeViewModel.userProfile.collectAsStateWithLifecycle()
                    val effectiveProfile = if (liveProfile != null && liveProfile?.userId == state.user.userId) {
                        liveProfile!!
                    } else {
                        state.user
                    }

                    if (effectiveProfile.isSuspended) {
                        SuspendedAccountScreen(
                            userProfile = effectiveProfile,
                            onSignOut = {
                                onActiveLiveCallChanged(false, false)
                                liveCallViewModel.resetState()
                                NotificationHelper.clearAllNotifications(context)
                                sessionStoreOwner.viewModelStore.clear()
                                authViewModel.signOut()
                            }
                        )
                        return@CompositionLocalProvider
                    }

                    MainScreen(
                        homeViewModel = homeViewModel,
                        coursesViewModel = coursesViewModel,
                        captureViewModel = captureViewModel,
                        profileAlertsViewModel = profileAlertsViewModel,
                        progressViewModel = progressViewModel,
                        submissionsViewModel = submissionsViewModel,
                        eventsViewModel = eventsViewModel,
                        journalViewModel = journalViewModel,
                        pollsViewModel = pollsViewModel,
                        liveCallViewModel = liveCallViewModel,
                        userProfile = effectiveProfile,
                        isDarkMode = isDarkMode,
                        isOnline = isOnline,
                        preferences = preferences,
                        preferencesStore = preferencesStore,
                        isInPipMode = isInPipMode,
                        expandLiveCallTick = expandLiveCallTick,
                        onToggleTheme = onToggleTheme,
                        onActiveLiveCallChanged = onActiveLiveCallChanged,
                        onPipSourceRectChanged = onPipSourceRectChanged,
                        onSuppressNextAutoPip = onSuppressNextAutoPip,
                        onEnterPip = onEnterPip,
                        initialDestination = initialDestination,
                        onDestinationHandled = onDestinationHandled,
                        pendingDeepLink = pendingDeepLink,
                        onDeepLinkHandled = onDeepLinkHandled,
                        pendingAcceptedCall = pendingAcceptedCall,
                        onAcceptedCallHandled = onAcceptedCallHandled,
                        onSignOut = {
                            onActiveLiveCallChanged(false, false)
                            liveCallViewModel.resetState()
                            NotificationHelper.clearAllNotifications(context)
                            sessionStoreOwner.viewModelStore.clear()
                            authViewModel.signOut()
                        }
                    )
                }
            }
        }
        else -> {
            AuthScreen(
                authViewModel = authViewModel,
                onAuthSuccess = {
                    if (authViewModel.authState.value !is AuthState.Authenticated) {
                        authViewModel.checkCurrentUser()
                    }
                }
            )
        }
    }
}
