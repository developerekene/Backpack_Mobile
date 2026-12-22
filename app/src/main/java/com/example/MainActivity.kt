package com.example

import android.app.Application
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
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
import com.example.ui.theme.BackpackTheme
import com.example.util.FirebaseInitHelper
import com.example.util.NotificationHelper

class MainActivity : ComponentActivity() {
    private val pendingDestination = mutableStateOf<String?>(null)
    private val pendingDeepLink = mutableStateOf<DeepLinkTarget?>(null)
    private val isInPipModeState = mutableStateOf(false)
    private val isAppLockedState = mutableStateOf(false)
    private var isLiveCallActive: Boolean = false
    private var hasCompletedInitialResume: Boolean = false

    private lateinit var preferencesStore: AppPreferencesStore
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var playUpdateManager: PlayUpdateManager

    private val playUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { /* Play Core handles download progress via InstallStateUpdatedListener */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseInitHelper.ensureInitialized(applicationContext)
        NotificationHelper.createNotificationChannel(applicationContext)
        preferencesStore = AppPreferencesStore.getInstance(applicationContext)
        networkMonitor = NetworkMonitor(applicationContext)
        playUpdateManager = PlayUpdateManager(applicationContext)
        playUpdateManager.checkForUpdates()

        pendingDestination.value = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_DESTINATION)
        pendingDeepLink.value = DeepLinkParser.parse(intent?.data)

        if (preferencesStore.preferences.value.biometricLockEnabled) {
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

            var isSplashVisible by rememberSaveable { mutableStateOf(true) }
            val destination by pendingDestination
            val deepLinkTarget by pendingDeepLink
            val playUpdateState by playUpdateManager.state.collectAsStateWithLifecycle()
            var isOnboardingCompleted by rememberSaveable {
                mutableStateOf(!destination.isNullOrBlank() || deepLinkTarget != null)
            }
            val isInPipMode by isInPipModeState
            val isAppLocked by isAppLockedState

            val baseDensity = LocalDensity.current
            val scaledDensity = remember(baseDensity, preferences.fontScale) {
                Density(
                    density = baseDensity.density,
                    fontScale = baseDensity.fontScale * preferences.fontScale.multiplier
                )
            }

            CompositionLocalProvider(
                LocalDensity provides scaledDensity,
                LocalAppPreferences provides preferences
            ) {
                BackpackTheme(darkTheme = isDarkMode) {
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
                                        onUnlockApp = { isAppLockedState.value = false },
                                        onToggleTheme = { preferencesStore.toggleDarkTheme(isDarkMode) },
                                        onActiveLiveCallChanged = { active -> isLiveCallActive = active },
                                        onEnterPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            { enterCallPipMode() }
                                        } else {
                                            null
                                        },
                                        initialDestination = destination,
                                        onDestinationHandled = { pendingDestination.value = null },
                                        pendingDeepLink = deepLinkTarget,
                                        onDeepLinkHandled = { pendingDeepLink.value = null }
                                    )
                                }
                            }

                            if (!isSplashVisible && !isInPipMode) {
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
            !isLiveCallActive
        ) {
            isAppLockedState.value = true
        }
        hasCompletedInitialResume = true
    }

    override fun onStop() {
        super.onStop()
        networkMonitor.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::playUpdateManager.isInitialized) {
            playUpdateManager.unregister()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isLiveCallActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterCallPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
    }

    private fun enterCallPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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
    onUnlockApp: () -> Unit,
    onToggleTheme: () -> Unit,
    onActiveLiveCallChanged: (Boolean) -> Unit,
    onEnterPip: (() -> Unit)?,
    initialDestination: String? = null,
    onDestinationHandled: () -> Unit = {},
    pendingDeepLink: DeepLinkTarget? = null,
    onDeepLinkHandled: () -> Unit = {}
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
                                onActiveLiveCallChanged(false)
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
                        onToggleTheme = onToggleTheme,
                        onActiveLiveCallChanged = onActiveLiveCallChanged,
                        onEnterPip = onEnterPip,
                        initialDestination = initialDestination,
                        onDestinationHandled = onDestinationHandled,
                        pendingDeepLink = pendingDeepLink,
                        onDeepLinkHandled = onDeepLinkHandled,
                        onSignOut = {
                            onActiveLiveCallChanged(false)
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
