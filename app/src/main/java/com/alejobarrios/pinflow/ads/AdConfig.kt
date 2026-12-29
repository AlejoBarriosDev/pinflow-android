package com.alejobarrios.pinflow.ads

import com.alejobarrios.pinflow.BuildConfig

/**
 * Centralized Google AdMob configuration backed by BuildConfig fields.
 * Defaults to Google's official test ad unit IDs unless overridden via
 * Gradle properties, environment variables, or CI secrets.
 */
object AdConfig {
    const val OFFICIAL_TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val OFFICIAL_TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    const val OFFICIAL_TEST_INTERSTITIAL_VIDEO_ID = "ca-app-pub-3940256099942544/8691691433"
    const val OFFICIAL_TEST_REWARDED_VIDEO_ID = "ca-app-pub-3940256099942544/5224354917"

    val appId: String
        get() = BuildConfig.ADMOB_APP_ID

    val bannerUnitId: String
        get() = BuildConfig.ADMOB_BANNER_ID

    val interstitialVideoUnitId: String
        get() = BuildConfig.ADMOB_INTERSTITIAL_VIDEO_ID

    val rewardedVideoUnitId: String
        get() = BuildConfig.ADMOB_REWARDED_VIDEO_ID

    val adsEnabled: Boolean
        get() = BuildConfig.ADMOB_ENABLED

    fun isUsingTestIds(): Boolean =
        appId == OFFICIAL_TEST_APP_ID &&
            bannerUnitId == OFFICIAL_TEST_BANNER_ID &&
            interstitialVideoUnitId == OFFICIAL_TEST_INTERSTITIAL_VIDEO_ID &&
            rewardedVideoUnitId == OFFICIAL_TEST_REWARDED_VIDEO_ID
}
