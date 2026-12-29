package com.alejobarrios.pinflow.ads

/**
 * Main user actions that can display a preloaded fullscreen video ad.
 */
enum class AdPlacement {
    PASTE_URL,
    EXTRACT_URL,
    IMPORT_LOCAL,
    APPLY_WALLPAPER,
}

/**
 * Screens that render a non-obstructive banner ad placement.
 */
enum class BannerPlacement {
    HOME,
    LIBRARY,
    SETTINGS,
}

/**
 * Loading and presentation lifecycle state for an ad unit.
 */
enum class AdLoadState {
    IDLE,
    LOADING,
    READY,
    FAILED,
    SHOWING,
}

/**
 * Pure decision produced by [AdDisplayPolicy] before invoking a fullscreen ad.
 */
enum class AdFormatDecision {
    SHOW_REWARDED,
    SHOW_INTERSTITIAL,
    PROCEED_WITHOUT_AD,
}

/**
 * Observable snapshot of the ad manager state.
 */
data class AdManagerState(
    val initialized: Boolean = false,
    val interstitialState: AdLoadState = AdLoadState.IDLE,
    val rewardedState: AdLoadState = AdLoadState.IDLE,
    val lastShowEpochMs: Long = 0L,
    val lastError: String? = null,
) {
    val isShowingAny: Boolean
        get() = interstitialState == AdLoadState.SHOWING || rewardedState == AdLoadState.SHOWING
}
