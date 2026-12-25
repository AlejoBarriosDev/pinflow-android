package com.alejobarrios.pinflow.wallpaper

import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.TargetMode

/**
 * Pure JVM resolver that deterministically selects which [ScreenSlotConfig] should be rendered
 * given the active configuration, current lock state, preview flag, and file availability.
 */
object SlotResolver {

    /**
     * Resolves the active [ScreenSlotConfig] to display right now.
     *
     * Rules:
     * - [TargetMode.BOTH]: Uses `homeSlot`; falls back to `lockSlot` if `homeSlot` is [ScreenSlotConfig.Unset]
     *   or unavailable.
     * - [TargetMode.HOME_ONLY]: Uses `homeSlot`.
     * - [TargetMode.LOCK_ONLY]: Uses `lockSlot` when [isPreview] or [isDeviceLocked], otherwise `homeSlot`.
     * - [TargetMode.CUSTOM_DUAL]: Uses `lockSlot` when [isDeviceLocked], otherwise `homeSlot`.
     *
     * If the selected slot is unavailable according to [isFileAvailable], safely falls back to
     * [ScreenSlotConfig.Unset].
     */
    fun resolve(
        config: ActiveWallpaperConfig,
        isDeviceLocked: Boolean,
        isPreview: Boolean,
        isFileAvailable: (ScreenSlotConfig) -> Boolean = { true },
    ): ScreenSlotConfig {
        val candidate = when (config.targetMode) {
            TargetMode.BOTH -> {
                if (config.homeSlot !is ScreenSlotConfig.Unset && isFileAvailable(config.homeSlot)) {
                    config.homeSlot
                } else {
                    config.lockSlot
                }
            }

            TargetMode.HOME_ONLY -> config.homeSlot

            TargetMode.LOCK_ONLY -> {
                if (isPreview || isDeviceLocked) config.lockSlot else config.homeSlot
            }

            TargetMode.CUSTOM_DUAL -> {
                if (isDeviceLocked) config.lockSlot else config.homeSlot
            }
        }

        return if (candidate is ScreenSlotConfig.Unset || isFileAvailable(candidate)) {
            candidate
        } else {
            ScreenSlotConfig.Unset
        }
    }

    /**
     * Determines whether animated/video playback should be paused.
     */
    fun shouldPausePlayback(
        isVisible: Boolean,
        isPowerSaveMode: Boolean,
        pauseOnPowerSave: Boolean,
        isPausedByDoubleTap: Boolean,
    ): Boolean = !isVisible || (isPowerSaveMode && pauseOnPowerSave) || isPausedByDoubleTap
}
