package com.alejobarrios.pinflow.ads

import android.app.Activity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Abstraction for ad SDK initialization, preloading, and non-blocking video ad presentation.
 */
interface AdManager {
    val state: StateFlow<AdManagerState>

    fun initialize()

    fun preloadAll()

    /**
     * Attempts to show a preloaded fullscreen video ad for [placement].
     * Guarantees [onComplete] is invoked exactly once on every outcome
     * (dismissed, reward earned, not ready, offline, failed, null activity, or ads disabled).
     */
    fun showVideoAd(
        activity: Activity?,
        placement: AdPlacement,
        onComplete: () -> Unit,
    )
}

/**
 * Safe no-op implementation used in Compose Previews, unit tests, and builds with ads disabled.
 */
class NoOpAdManager : AdManager {
    private val _state = MutableStateFlow(AdManagerState())
    override val state: StateFlow<AdManagerState> = _state.asStateFlow()

    override fun initialize() = Unit

    override fun preloadAll() = Unit

    override fun showVideoAd(
        activity: Activity?,
        placement: AdPlacement,
        onComplete: () -> Unit,
    ) {
        onComplete()
    }
}
