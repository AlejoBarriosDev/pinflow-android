package com.alejobarrios.pinflow.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdDisplayPolicyTest {

    private val policy = AdDisplayPolicy(
        defaultCooldownMs = 0L,
        pasteUrlCooldownMs = 30_000L,
    )

    private val bothReady = AdManagerState(
        initialized = true,
        interstitialState = AdLoadState.READY,
        rewardedState = AdLoadState.READY,
    )

    @Test
    fun decideFormat_whenAdsDisabled_proceedsWithoutAd() {
        val decision = policy.decideFormat(
            state = bothReady,
            placement = AdPlacement.APPLY_WALLPAPER,
            adsEnabled = false,
            isOnline = true,
            nowEpochMs = 100_000L,
        )
        assertEquals(AdFormatDecision.PROCEED_WITHOUT_AD, decision)
    }

    @Test
    fun decideFormat_whenOffline_proceedsWithoutAd() {
        val decision = policy.decideFormat(
            state = bothReady,
            placement = AdPlacement.EXTRACT_URL,
            adsEnabled = true,
            isOnline = false,
            nowEpochMs = 100_000L,
        )
        assertEquals(AdFormatDecision.PROCEED_WITHOUT_AD, decision)
    }

    @Test
    fun decideFormat_whenAlreadyShowingInterstitial_rejectsDoubleTap() {
        val showing = bothReady.copy(interstitialState = AdLoadState.SHOWING)
        val decision = policy.decideFormat(
            state = showing,
            placement = AdPlacement.APPLY_WALLPAPER,
            adsEnabled = true,
            isOnline = true,
            nowEpochMs = 100_000L,
        )
        assertEquals(AdFormatDecision.PROCEED_WITHOUT_AD, decision)
    }

    @Test
    fun decideFormat_whenAlreadyShowingRewarded_rejectsDoubleTap() {
        val showing = bothReady.copy(rewardedState = AdLoadState.SHOWING)
        val decision = policy.decideFormat(
            state = showing,
            placement = AdPlacement.EXTRACT_URL,
            adsEnabled = true,
            isOnline = true,
            nowEpochMs = 100_000L,
        )
        assertEquals(AdFormatDecision.PROCEED_WITHOUT_AD, decision)
    }

    @Test
    fun decideFormat_applyAndImportPreferRewardedWithInterstitialFallback() {
        assertEquals(
            AdFormatDecision.SHOW_REWARDED,
            policy.decideFormat(bothReady, AdPlacement.APPLY_WALLPAPER, true, true, 1_000L),
        )
        assertEquals(
            AdFormatDecision.SHOW_REWARDED,
            policy.decideFormat(bothReady, AdPlacement.IMPORT_LOCAL, true, true, 1_000L),
        )

        val onlyInterstitial = bothReady.copy(rewardedState = AdLoadState.FAILED)
        assertEquals(
            AdFormatDecision.SHOW_INTERSTITIAL,
            policy.decideFormat(onlyInterstitial, AdPlacement.APPLY_WALLPAPER, true, true, 1_000L),
        )
        assertEquals(
            AdFormatDecision.SHOW_INTERSTITIAL,
            policy.decideFormat(onlyInterstitial, AdPlacement.IMPORT_LOCAL, true, true, 1_000L),
        )
    }

    @Test
    fun decideFormat_pasteAndExtractPreferInterstitialWithRewardedFallback() {
        assertEquals(
            AdFormatDecision.SHOW_INTERSTITIAL,
            policy.decideFormat(bothReady, AdPlacement.EXTRACT_URL, true, true, 1_000L),
        )
        assertEquals(
            AdFormatDecision.SHOW_INTERSTITIAL,
            policy.decideFormat(bothReady, AdPlacement.PASTE_URL, true, true, 1_000L),
        )

        val onlyRewarded = bothReady.copy(interstitialState = AdLoadState.LOADING)
        assertEquals(
            AdFormatDecision.SHOW_REWARDED,
            policy.decideFormat(onlyRewarded, AdPlacement.EXTRACT_URL, true, true, 1_000L),
        )
        assertEquals(
            AdFormatDecision.SHOW_REWARDED,
            policy.decideFormat(onlyRewarded, AdPlacement.PASTE_URL, true, true, 1_000L),
        )
    }

    @Test
    fun decideFormat_whenNeitherAdReady_proceedsImmediately() {
        val loadingState = AdManagerState(
            initialized = true,
            interstitialState = AdLoadState.LOADING,
            rewardedState = AdLoadState.FAILED,
        )
        assertEquals(
            AdFormatDecision.PROCEED_WITHOUT_AD,
            policy.decideFormat(loadingState, AdPlacement.APPLY_WALLPAPER, true, true, 1_000L),
        )
    }

    @Test
    fun canShowVideoAd_pasteUrlRespectsCooldownWindow() {
        val lastShow = 10_000L
        assertFalse(policy.canShowVideoAd(nowEpochMs = 10_000L, lastShowEpochMs = lastShow, AdPlacement.PASTE_URL))
        assertFalse(policy.canShowVideoAd(nowEpochMs = 39_999L, lastShowEpochMs = lastShow, AdPlacement.PASTE_URL))
        assertTrue(policy.canShowVideoAd(nowEpochMs = 40_000L, lastShowEpochMs = lastShow, AdPlacement.PASTE_URL))
    }

    @Test
    fun decideFormat_pasteUrlDuringCooldown_proceedsWithoutAd() {
        val recentlyShown = bothReady.copy(lastShowEpochMs = 50_000L)
        val duringCooldown = policy.decideFormat(
            state = recentlyShown,
            placement = AdPlacement.PASTE_URL,
            adsEnabled = true,
            isOnline = true,
            nowEpochMs = 60_000L,
        )
        assertEquals(AdFormatDecision.PROCEED_WITHOUT_AD, duringCooldown)

        val afterCooldown = policy.decideFormat(
            state = recentlyShown,
            placement = AdPlacement.PASTE_URL,
            adsEnabled = true,
            isOnline = true,
            nowEpochMs = 80_000L,
        )
        assertEquals(AdFormatDecision.SHOW_INTERSTITIAL, afterCooldown)
    }

    @Test
    fun canShowVideoAd_handlesFirstShowAndClockSkew() {
        assertTrue(policy.canShowVideoAd(nowEpochMs = 1_000L, lastShowEpochMs = 0L, AdPlacement.PASTE_URL))
        assertTrue(policy.canShowVideoAd(nowEpochMs = 5_000L, lastShowEpochMs = 10_000L, AdPlacement.PASTE_URL))
    }
}
