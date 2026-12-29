package com.alejobarrios.pinflow.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdConfigAndNoOpManagerTest {

    @Test
    fun adConfig_defaultsToOfficialGoogleTestIds() {
        assertEquals(AdConfig.OFFICIAL_TEST_APP_ID, AdConfig.appId)
        assertEquals(AdConfig.OFFICIAL_TEST_BANNER_ID, AdConfig.bannerUnitId)
        assertEquals(AdConfig.OFFICIAL_TEST_INTERSTITIAL_VIDEO_ID, AdConfig.interstitialVideoUnitId)
        assertEquals(AdConfig.OFFICIAL_TEST_REWARDED_VIDEO_ID, AdConfig.rewardedVideoUnitId)
        assertTrue(AdConfig.adsEnabled)
        assertTrue(AdConfig.isUsingTestIds())
    }

    @Test
    fun noOpAdManager_invokesOnCompleteOnceForEveryPlacement() {
        val manager = NoOpAdManager()
        manager.initialize()
        manager.preloadAll()

        AdPlacement.entries.forEach { placement ->
            var calls = 0
            manager.showVideoAd(activity = null, placement = placement) {
                calls++
            }
            assertEquals("Expected exactly 1 callback for $placement", 1, calls)
        }
    }

    @Test
    fun adManagerState_isShowingAnyTracksBothFormats() {
        assertFalse(AdManagerState().isShowingAny)
        assertFalse(
            AdManagerState(
                interstitialState = AdLoadState.READY,
                rewardedState = AdLoadState.LOADING,
            ).isShowingAny,
        )
        assertTrue(AdManagerState(interstitialState = AdLoadState.SHOWING).isShowingAny)
        assertTrue(AdManagerState(rewardedState = AdLoadState.SHOWING).isShowingAny)
    }
}
