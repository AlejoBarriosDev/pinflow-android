package com.alejobarrios.pinflow.ads

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.alejobarrios.pinflow.diagnostics.DiagnosticsLogStore
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Google Mobile Ads SDK implementation of [AdManager].
 * Preloads both Interstitial Video and Rewarded Video units and guarantees non-blocking
 * exactly-once completion callbacks on every path.
 */
class AdMobManager(
    context: Context,
    private val diagnosticsLogStore: DiagnosticsLogStore? = null,
    private val policy: AdDisplayPolicy = AdDisplayPolicy(),
    private val clock: () -> Long = System::currentTimeMillis,
) : AdManager {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initializeStarted = AtomicBoolean(false)

    private val _state = MutableStateFlow(AdManagerState())
    override val state: StateFlow<AdManagerState> = _state.asStateFlow()

    @Volatile
    private var interstitialAd: InterstitialAd? = null

    @Volatile
    private var rewardedAd: RewardedAd? = null

    private var interstitialRetryAttempt = 0
    private var rewardedRetryAttempt = 0

    override fun initialize() {
        if (!AdConfig.adsEnabled) {
            log("INFO", "AdMob disabled via BuildConfig.ADMOB_ENABLED")
            return
        }
        if (!initializeStarted.compareAndSet(false, true)) return

        runCatching {
            MobileAds.initialize(appContext) {
                log("INFO", "MobileAds initialized (testIds=${AdConfig.isUsingTestIds()})")
                _state.update { it.copy(initialized = true) }
                preloadAll()
            }
        }.onFailure { error ->
            initializeStarted.set(false)
            val msg = "${error::class.simpleName}: ${error.message}"
            log("WARN", "MobileAds init failed: $msg")
            _state.update { it.copy(lastError = msg) }
        }
    }

    override fun preloadAll() {
        if (!AdConfig.adsEnabled) return
        mainHandler.post {
            loadInterstitialIfNeeded()
            loadRewardedIfNeeded()
        }
    }

    override fun showVideoAd(
        activity: Activity?,
        placement: AdPlacement,
        onComplete: () -> Unit,
    ) {
        val completed = AtomicBoolean(false)
        fun completeOnce() {
            if (completed.compareAndSet(false, true)) {
                mainHandler.post { onComplete() }
            }
        }

        if (!AdConfig.adsEnabled) {
            completeOnce()
            return
        }

        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            log("WARN", "Skip video ad for $placement: unavailable activity")
            completeOnce()
            return
        }

        val currentState = _state.value
        val nowMs = clock()
        val decision = policy.decideFormat(
            state = currentState,
            placement = placement,
            adsEnabled = AdConfig.adsEnabled,
            isOnline = isNetworkAvailable(),
            nowEpochMs = nowMs,
        )

        when (decision) {
            AdFormatDecision.SHOW_REWARDED -> {
                val ad = rewardedAd
                if (ad == null) {
                    _state.update { it.copy(rewardedState = AdLoadState.IDLE) }
                    preloadAll()
                    completeOnce()
                    return
                }
                showRewarded(activity, ad, placement, nowMs, ::completeOnce)
            }
            AdFormatDecision.SHOW_INTERSTITIAL -> {
                val ad = interstitialAd
                if (ad == null) {
                    _state.update { it.copy(interstitialState = AdLoadState.IDLE) }
                    preloadAll()
                    completeOnce()
                    return
                }
                showInterstitial(activity, ad, placement, nowMs, ::completeOnce)
            }
            AdFormatDecision.PROCEED_WITHOUT_AD -> {
                if (currentState.rewardedState != AdLoadState.READY &&
                    currentState.rewardedState != AdLoadState.LOADING
                ) {
                    preloadAll()
                }
                log("INFO", "Proceed without ad for $placement (interstitial=${currentState.interstitialState}, rewarded=${currentState.rewardedState})")
                completeOnce()
            }
        }
    }

    private fun showInterstitial(
        activity: Activity,
        ad: InterstitialAd,
        placement: AdPlacement,
        nowMs: Long,
        completeOnce: () -> Unit,
    ) {
        interstitialAd = null
        _state.update {
            it.copy(
                interstitialState = AdLoadState.SHOWING,
                lastShowEpochMs = nowMs,
            )
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                log("INFO", "Interstitial video shown for $placement")
            }

            override fun onAdDismissedFullScreenContent() {
                log("INFO", "Interstitial video dismissed for $placement")
                _state.update { it.copy(interstitialState = AdLoadState.IDLE) }
                preloadAll()
                completeOnce()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                log("WARN", "Interstitial failed to show for $placement: ${adError.code} ${adError.message}")
                _state.update {
                    it.copy(
                        interstitialState = AdLoadState.FAILED,
                        lastError = "interstitial_show_${adError.code}: ${adError.message}",
                    )
                }
                preloadAll()
                completeOnce()
            }
        }

        runCatching {
            ad.show(activity)
        }.onFailure { error ->
            log("WARN", "Exception showing interstitial for $placement: ${error.message}")
            _state.update {
                it.copy(
                    interstitialState = AdLoadState.FAILED,
                    lastError = "interstitial_show_exception: ${error.message}",
                )
            }
            preloadAll()
            completeOnce()
        }
    }

    private fun showRewarded(
        activity: Activity,
        ad: RewardedAd,
        placement: AdPlacement,
        nowMs: Long,
        completeOnce: () -> Unit,
    ) {
        rewardedAd = null
        _state.update {
            it.copy(
                rewardedState = AdLoadState.SHOWING,
                lastShowEpochMs = nowMs,
            )
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                log("INFO", "Rewarded video shown for $placement")
            }

            override fun onAdDismissedFullScreenContent() {
                log("INFO", "Rewarded video dismissed for $placement")
                _state.update { it.copy(rewardedState = AdLoadState.IDLE) }
                preloadAll()
                completeOnce()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                log("WARN", "Rewarded failed to show for $placement: ${adError.code} ${adError.message}")
                _state.update {
                    it.copy(
                        rewardedState = AdLoadState.FAILED,
                        lastError = "rewarded_show_${adError.code}: ${adError.message}",
                    )
                }
                preloadAll()
                completeOnce()
            }
        }

        runCatching {
            ad.show(activity) { rewardItem ->
                log("INFO", "Rewarded earned for $placement: ${rewardItem.amount} ${rewardItem.type}")
            }
        }.onFailure { error ->
            log("WARN", "Exception showing rewarded for $placement: ${error.message}")
            _state.update {
                it.copy(
                    rewardedState = AdLoadState.FAILED,
                    lastError = "rewarded_show_exception: ${error.message}",
                )
            }
            preloadAll()
            completeOnce()
        }
    }

    private fun loadInterstitialIfNeeded() {
        val current = _state.value.interstitialState
        if (interstitialAd != null || current == AdLoadState.LOADING || current == AdLoadState.SHOWING) {
            return
        }
        _state.update { it.copy(interstitialState = AdLoadState.LOADING) }
        val request = AdRequest.Builder().build()
        InterstitialAd.load(
            appContext,
            AdConfig.interstitialVideoUnitId,
            request,
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialRetryAttempt = 0
                    interstitialAd = ad
                    _state.update { it.copy(interstitialState = AdLoadState.READY) }
                    log("INFO", "Interstitial video preloaded")
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    interstitialAd = null
                    _state.update {
                        it.copy(
                            interstitialState = AdLoadState.FAILED,
                            lastError = "interstitial_load_${loadAdError.code}: ${loadAdError.message}",
                        )
                    }
                    log("WARN", "Interstitial preload failed: ${loadAdError.code} ${loadAdError.message}")
                    scheduleRetry(isRewarded = false)
                }
            },
        )
    }

    private fun loadRewardedIfNeeded() {
        val current = _state.value.rewardedState
        if (rewardedAd != null || current == AdLoadState.LOADING || current == AdLoadState.SHOWING) {
            return
        }
        _state.update { it.copy(rewardedState = AdLoadState.LOADING) }
        val request = AdRequest.Builder().build()
        RewardedAd.load(
            appContext,
            AdConfig.rewardedVideoUnitId,
            request,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedRetryAttempt = 0
                    rewardedAd = ad
                    _state.update { it.copy(rewardedState = AdLoadState.READY) }
                    log("INFO", "Rewarded video preloaded")
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    rewardedAd = null
                    _state.update {
                        it.copy(
                            rewardedState = AdLoadState.FAILED,
                            lastError = "rewarded_load_${loadAdError.code}: ${loadAdError.message}",
                        )
                    }
                    log("WARN", "Rewarded preload failed: ${loadAdError.code} ${loadAdError.message}")
                    scheduleRetry(isRewarded = true)
                }
            },
        )
    }

    private fun scheduleRetry(isRewarded: Boolean) {
        val attempt = if (isRewarded) ++rewardedRetryAttempt else ++interstitialRetryAttempt
        if (attempt > MAX_RETRY_ATTEMPTS) return
        val delayMs = (RETRY_BASE_DELAY_MS * attempt).coerceAtMost(RETRY_MAX_DELAY_MS)
        mainHandler.postDelayed(
            {
                if (isRewarded) loadRewardedIfNeeded() else loadInterstitialIfNeeded()
            },
            delayMs,
        )
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun log(level: String, message: String) {
        diagnosticsLogStore?.log(level, TAG, message)
    }

    private companion object {
        const val TAG = "AdMob"
        const val MAX_RETRY_ATTEMPTS = 3
        const val RETRY_BASE_DELAY_MS = 10_000L
        const val RETRY_MAX_DELAY_MS = 60_000L
    }
}
