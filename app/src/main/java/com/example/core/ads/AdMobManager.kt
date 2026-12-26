package com.example.core.ads

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.BuildConfig
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Centralized Google Mobile Ads (AdMob) manager configured for Google Play Families Policy
 * compliance (Families Self-Certified SDK, G-rated max content, child-directed treatment,
 * non-personalized ads, and strict cooldowns to prevent accidental taps or disruptive ads).
 */
object AdMobManager {

    private const val TAG = "AdMobManager"

    // Exact Backpack AdMob Ad Unit IDs
    const val APP_ID = "ca-app-pub-5528750606185925~8037096943"
    const val AD_UNIT_APP_OPEN = "ca-app-pub-5528750606185925/5420515777"
    const val AD_UNIT_BANNER = "ca-app-pub-5528750606185925/7870410130"
    const val AD_UNIT_INTERSTITIAL = "ca-app-pub-5528750606185925/5829057380"
    const val AD_UNIT_NATIVE_ADVANCED = "ca-app-pub-5528750606185925/7104123372"
    const val AD_UNIT_REWARDED = "ca-app-pub-5528750606185925/7114218895"

    private const val APP_OPEN_MAX_AGE_MS = 4L * 60L * 60L * 1000L // 4 hours per Google Mobile Ads guide
    private const val APP_OPEN_COOLDOWN_MS = 4L * 60L * 1000L      // 4 minutes minimum between app open ads
    private const val INTERSTITIAL_COOLDOWN_MS = 3L * 60L * 1000L  // 3 minutes minimum between interstitials

    private val initStarted = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized

    @Volatile
    private var appOpenAd: AppOpenAd? = null
    @Volatile
    private var appOpenLoadedAtMs: Long = 0L
    @Volatile
    private var isLoadingAppOpen: Boolean = false
    @Volatile
    private var lastAppOpenShownAtMs: Long = 0L

    @Volatile
    private var interstitialAd: InterstitialAd? = null
    @Volatile
    private var isLoadingInterstitial: Boolean = false
    @Volatile
    private var lastInterstitialShownAtMs: Long = 0L

    @Volatile
    private var rewardedAd: RewardedAd? = null
    @Volatile
    private var isLoadingRewarded: Boolean = false

    @Volatile
    private var isShowingFullScreenAd: Boolean = false

    private val _isRewardedReady = MutableStateFlow(false)
    val isRewardedReady: StateFlow<Boolean> = _isRewardedReady

    private val _isRewardedLoading = MutableStateFlow(false)
    val isRewardedLoading: StateFlow<Boolean> = _isRewardedLoading

    /**
     * Builds a Families-compliant non-personalized AdRequest (`npa=1`)
     * for use across Banner, Native Advanced, App Open, Interstitial, and Rewarded units.
     */
    fun buildFamiliesCompliantAdRequest(): AdRequest {
        val extras = Bundle().apply {
            putString("npa", "1")
        }
        return AdRequest.Builder()
            .addNetworkExtrasBundle(AdMobAdapter::class.java, extras)
            .build()
    }

    /**
     * Applies Google Play Families Policy RequestConfiguration (child-directed + G-rated max)
     * BEFORE initializing the Google Mobile Ads SDK, then preloads ad units cleanly.
     */
    fun initialize(context: Context) {
        val appContext = context.applicationContext
        if (!initStarted.compareAndSet(false, true)) return

        runCatching {
            val builder = RequestConfiguration.Builder()
                .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE)
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G)
            if (BuildConfig.DEBUG) {
                builder.setTestDeviceIds(listOf(AdRequest.DEVICE_ID_EMULATOR))
            }
            MobileAds.setRequestConfiguration(builder.build())
        }.onFailure { err ->
            Log.w(TAG, "Failed to apply Families RequestConfiguration: ${err.message}")
        }

        initScope.launch {
            runCatching {
                MobileAds.initialize(appContext) {
                    mainHandler.post {
                        _isInitialized.value = true
                        preloadAppOpen(appContext)
                        preloadInterstitial(appContext)
                        preloadRewarded(appContext)
                    }
                }
            }.onFailure { err ->
                initStarted.set(false)
                Log.w(TAG, "MobileAds.initialize failed: ${err.message}")
            }
        }
    }

    // =========================================================================
    // 1. App Open Ad (ca-app-pub-5528750606185925/5420515777)
    // =========================================================================

    fun preloadAppOpen(context: Context) {
        if (!_isInitialized.value) return
        val appContext = context.applicationContext
        if (isLoadingAppOpen || isAppOpenAvailable()) return
        isLoadingAppOpen = true
        mainHandler.post {
            runCatching {
                AppOpenAd.load(
                    appContext,
                    AD_UNIT_APP_OPEN,
                    buildFamiliesCompliantAdRequest(),
                    object : AppOpenAd.AppOpenAdLoadCallback() {
                        override fun onAdLoaded(ad: AppOpenAd) {
                            appOpenAd = ad
                            appOpenLoadedAtMs = System.currentTimeMillis()
                            isLoadingAppOpen = false
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            appOpenAd = null
                            isLoadingAppOpen = false
                            Log.d(TAG, "App Open ad failed to load: ${error.message}")
                        }
                    }
                )
            }.onFailure {
                isLoadingAppOpen = false
            }
        }
    }

    private fun isAppOpenAvailable(): Boolean {
        val ad = appOpenAd ?: return false
        val ageMs = System.currentTimeMillis() - appOpenLoadedAtMs
        return ad != null && ageMs < APP_OPEN_MAX_AGE_MS
    }

    fun showAppOpenIfReady(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (isShowingFullScreenAd) return
        val now = System.currentTimeMillis()
        if (now - lastAppOpenShownAtMs < APP_OPEN_COOLDOWN_MS) return

        if (!isAppOpenAvailable()) {
            preloadAppOpen(activity.applicationContext)
            return
        }

        val ad = appOpenAd ?: return
        appOpenAd = null
        isShowingFullScreenAd = true
        lastAppOpenShownAtMs = now

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadAppOpen(activity.applicationContext)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                isShowingFullScreenAd = false
                preloadAppOpen(activity.applicationContext)
            }
        }
        runCatching {
            ad.show(activity)
        }.onFailure {
            isShowingFullScreenAd = false
        }
    }

    // =========================================================================
    // 2. Interstitial Ad (ca-app-pub-5528750606185925/5829057380)
    // =========================================================================

    fun preloadInterstitial(context: Context) {
        if (!_isInitialized.value) return
        val appContext = context.applicationContext
        if (isLoadingInterstitial || interstitialAd != null) return
        isLoadingInterstitial = true
        mainHandler.post {
            runCatching {
                InterstitialAd.load(
                    appContext,
                    AD_UNIT_INTERSTITIAL,
                    buildFamiliesCompliantAdRequest(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            interstitialAd = ad
                            isLoadingInterstitial = false
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            interstitialAd = null
                            isLoadingInterstitial = false
                            Log.d(TAG, "Interstitial failed to load: ${error.message}")
                        }
                    }
                )
            }.onFailure {
                isLoadingInterstitial = false
            }
        }
    }

    /**
     * Shows a preloaded Interstitial only at natural transition breaks with a 3-minute cooldown.
     * Always invokes [onComplete] so navigation is never blocked.
     */
    fun showInterstitialIfReady(activity: Activity?, onComplete: () -> Unit) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onComplete()
            return
        }
        val now = System.currentTimeMillis()
        if (isShowingFullScreenAd || now - lastInterstitialShownAtMs < INTERSTITIAL_COOLDOWN_MS) {
            if (interstitialAd == null) preloadInterstitial(activity.applicationContext)
            onComplete()
            return
        }
        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitial(activity.applicationContext)
            onComplete()
            return
        }

        interstitialAd = null
        isShowingFullScreenAd = true
        lastInterstitialShownAtMs = now

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadInterstitial(activity.applicationContext)
                onComplete()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                isShowingFullScreenAd = false
                preloadInterstitial(activity.applicationContext)
                onComplete()
            }
        }
        runCatching {
            ad.show(activity)
        }.onFailure {
            isShowingFullScreenAd = false
            onComplete()
        }
    }

    // =========================================================================
    // 3. Rewarded Ad for Lunch Box (ca-app-pub-5528750606185925/7114218895)
    // =========================================================================

    fun preloadRewarded(context: Context) {
        if (!_isInitialized.value) return
        val appContext = context.applicationContext
        if (isLoadingRewarded || rewardedAd != null) {
            _isRewardedReady.value = rewardedAd != null
            return
        }
        isLoadingRewarded = true
        _isRewardedLoading.value = true
        mainHandler.post {
            runCatching {
                RewardedAd.load(
                    appContext,
                    AD_UNIT_REWARDED,
                    buildFamiliesCompliantAdRequest(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            rewardedAd = ad
                            isLoadingRewarded = false
                            _isRewardedLoading.value = false
                            _isRewardedReady.value = true
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            rewardedAd = null
                            isLoadingRewarded = false
                            _isRewardedLoading.value = false
                            _isRewardedReady.value = false
                            Log.d(TAG, "Rewarded ad failed to load: ${error.message}")
                        }
                    }
                )
            }.onFailure {
                isLoadingRewarded = false
                _isRewardedLoading.value = false
                _isRewardedReady.value = false
            }
        }
    }

    /**
     * Plays an opt-in Families-safe Rewarded Ad for Lunch Box.
     * Awards Lunch Points strictly inside [onRewardEarned] once the ad finishes.
     */
    fun showRewardedAd(
        activity: Activity?,
        onRewardEarned: (Int) -> Unit,
        onClosedWithoutReward: () -> Unit = {},
        onUnavailable: (String) -> Unit
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onUnavailable("Unable to display ad right now. Please try again.")
            return
        }
        if (isShowingFullScreenAd) {
            onUnavailable("Another ad is currently open.")
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            preloadRewarded(activity.applicationContext)
            onUnavailable("Loading a sponsored video ad. Please tap again in a moment.")
            return
        }

        rewardedAd = null
        _isRewardedReady.value = false
        isShowingFullScreenAd = true
        var earned = false

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isShowingFullScreenAd = false
                preloadRewarded(activity.applicationContext)
                if (!earned) {
                    onClosedWithoutReward()
                }
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                isShowingFullScreenAd = false
                preloadRewarded(activity.applicationContext)
                onUnavailable("Ad could not be played (${error.message}). Try again shortly.")
            }
        }

        runCatching {
            ad.show(activity) { rewardItem ->
                earned = true
                val rewardPoints = rewardItem.amount.takeIf { it > 0 } ?: 50
                onRewardEarned(rewardPoints)
            }
        }.onFailure { err ->
            isShowingFullScreenAd = false
            preloadRewarded(activity.applicationContext)
            onUnavailable("Ad unavailable right now: ${err.message ?: "Please retry"}")
        }
    }
}
