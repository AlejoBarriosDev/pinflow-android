package com.alejobarrios.pinflow.ads

/**
 * Pure Kotlin policy governing fullscreen video ad cooldowns, double-tap prevention,
 * and format fallback so user actions are never blocked.
 */
class AdDisplayPolicy(
    private val defaultCooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val pasteUrlCooldownMs: Long = PASTE_URL_COOLDOWN_MS,
) {
    fun cooldownFor(placement: AdPlacement): Long =
        when (placement) {
            AdPlacement.PASTE_URL -> pasteUrlCooldownMs
            AdPlacement.EXTRACT_URL,
            AdPlacement.IMPORT_LOCAL,
            AdPlacement.APPLY_WALLPAPER,
            -> defaultCooldownMs
        }

    fun canShowVideoAd(
        nowEpochMs: Long,
        lastShowEpochMs: Long,
        placement: AdPlacement,
    ): Boolean {
        if (lastShowEpochMs <= 0L) return true
        val elapsed = nowEpochMs - lastShowEpochMs
        if (elapsed < 0L) return true
        return elapsed >= cooldownFor(placement)
    }

    fun decideFormat(
        state: AdManagerState,
        placement: AdPlacement,
        adsEnabled: Boolean,
        isOnline: Boolean,
        nowEpochMs: Long,
    ): AdFormatDecision {
        if (!adsEnabled || !isOnline) {
            return AdFormatDecision.PROCEED_WITHOUT_AD
        }
        if (state.isShowingAny) {
            return AdFormatDecision.PROCEED_WITHOUT_AD
        }
        if (!canShowVideoAd(nowEpochMs, state.lastShowEpochMs, placement)) {
            return AdFormatDecision.PROCEED_WITHOUT_AD
        }

        val preferRewardedFirst = when (placement) {
            AdPlacement.APPLY_WALLPAPER,
            AdPlacement.IMPORT_LOCAL,
            -> true
            AdPlacement.PASTE_URL,
            AdPlacement.EXTRACT_URL,
            -> false
        }

        val rewardedReady = state.rewardedState == AdLoadState.READY
        val interstitialReady = state.interstitialState == AdLoadState.READY

        return when {
            preferRewardedFirst && rewardedReady -> AdFormatDecision.SHOW_REWARDED
            preferRewardedFirst && interstitialReady -> AdFormatDecision.SHOW_INTERSTITIAL
            !preferRewardedFirst && interstitialReady -> AdFormatDecision.SHOW_INTERSTITIAL
            !preferRewardedFirst && rewardedReady -> AdFormatDecision.SHOW_REWARDED
            else -> AdFormatDecision.PROCEED_WITHOUT_AD
        }
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS: Long = 0L
        const val PASTE_URL_COOLDOWN_MS: Long = 30_000L
    }
}
