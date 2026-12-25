package com.alejobarrios.pinflow.wallpaper

import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.TargetMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotResolverTest {

    private val homeVideo = ScreenSlotConfig.VideoSlot("home-vid")
    private val lockVideo = ScreenSlotConfig.VideoSlot("lock-vid")
    private val homeImage = ScreenSlotConfig.StaticImageSlot("/files/home.jpg")
    private val solidBlack = ScreenSlotConfig.SolidColorSlot(0xFF000000L)

    @Test
    fun bothModeUsesHomeSlotWhenAvailableRegardlessOfLockOrPreview() {
        val config = ActiveWallpaperConfig(
            targetMode = TargetMode.BOTH,
            homeSlot = homeVideo,
            lockSlot = lockVideo,
        )

        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = false))
        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = false))
        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = true))
        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = true))
    }

    @Test
    fun bothModeFallsBackToLockSlotWhenHomeIsUnsetOrUnavailable() {
        val unsetHomeConfig = ActiveWallpaperConfig(
            targetMode = TargetMode.BOTH,
            homeSlot = ScreenSlotConfig.Unset,
            lockSlot = lockVideo,
        )
        assertEquals(
            lockVideo,
            SlotResolver.resolve(unsetHomeConfig, isDeviceLocked = false, isPreview = false),
        )

        val missingHomeConfig = ActiveWallpaperConfig(
            targetMode = TargetMode.BOTH,
            homeSlot = homeVideo,
            lockSlot = lockVideo,
        )
        assertEquals(
            lockVideo,
            SlotResolver.resolve(
                config = missingHomeConfig,
                isDeviceLocked = false,
                isPreview = false,
                isFileAvailable = { it == lockVideo },
            ),
        )
        assertEquals(
            ScreenSlotConfig.Unset,
            SlotResolver.resolve(
                config = missingHomeConfig,
                isDeviceLocked = false,
                isPreview = false,
                isFileAvailable = { false },
            ),
        )
    }

    @Test
    fun homeOnlyModeAlwaysUsesHomeSlot() {
        val config = ActiveWallpaperConfig(
            targetMode = TargetMode.HOME_ONLY,
            homeSlot = homeVideo,
            lockSlot = lockVideo,
        )

        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = false))
        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = false))
        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = true))
        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = true))
    }

    @Test
    fun homeOnlyModeReturnsUnsetWhenHomeSlotFileIsMissing() {
        val config = ActiveWallpaperConfig(
            targetMode = TargetMode.HOME_ONLY,
            homeSlot = homeVideo,
            lockSlot = lockVideo,
        )

        assertEquals(
            ScreenSlotConfig.Unset,
            SlotResolver.resolve(
                config = config,
                isDeviceLocked = false,
                isPreview = false,
                isFileAvailable = { it != homeVideo },
            ),
        )
    }

    @Test
    fun lockOnlyModeShowsLockSlotWhenPreviewOrLockedAndHomeSlotWhenUnlocked() {
        val config = ActiveWallpaperConfig(
            targetMode = TargetMode.LOCK_ONLY,
            homeSlot = homeImage,
            lockSlot = lockVideo,
        )

        assertEquals(homeImage, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = false))
        assertEquals(lockVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = false))
        assertEquals(lockVideo, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = true))
        assertEquals(lockVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = true))
    }

    @Test
    fun lockOnlyModeFallsBackToUnsetWhenSelectedSlotIsUnavailable() {
        val config = ActiveWallpaperConfig(
            targetMode = TargetMode.LOCK_ONLY,
            homeSlot = homeImage,
            lockSlot = lockVideo,
        )

        assertEquals(
            ScreenSlotConfig.Unset,
            SlotResolver.resolve(
                config = config,
                isDeviceLocked = true,
                isPreview = false,
                isFileAvailable = { it == homeImage },
            ),
        )
        assertEquals(
            ScreenSlotConfig.Unset,
            SlotResolver.resolve(
                config = config,
                isDeviceLocked = false,
                isPreview = false,
                isFileAvailable = { it == lockVideo },
            ),
        )
    }

    @Test
    fun customDualModeSwitchesStrictlyOnLockStateRegardlessOfPreview() {
        val config = ActiveWallpaperConfig(
            targetMode = TargetMode.CUSTOM_DUAL,
            homeSlot = homeVideo,
            lockSlot = lockVideo,
        )

        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = false))
        assertEquals(homeVideo, SlotResolver.resolve(config, isDeviceLocked = false, isPreview = true))
        assertEquals(lockVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = false))
        assertEquals(lockVideo, SlotResolver.resolve(config, isDeviceLocked = true, isPreview = true))
    }

    @Test
    fun customDualModeFallsBackToUnsetWhenActiveSlotMissing() {
        val config = ActiveWallpaperConfig(
            targetMode = TargetMode.CUSTOM_DUAL,
            homeSlot = solidBlack,
            lockSlot = lockVideo,
        )

        assertEquals(
            ScreenSlotConfig.Unset,
            SlotResolver.resolve(
                config = config,
                isDeviceLocked = true,
                isPreview = false,
                isFileAvailable = { it == solidBlack },
            ),
        )
        assertEquals(
            solidBlack,
            SlotResolver.resolve(
                config = config,
                isDeviceLocked = false,
                isPreview = false,
                isFileAvailable = { it == solidBlack },
            ),
        )
    }

    @Test
    fun shouldPausePlaybackRespectsVisibilityPowerSaveAndDoubleTap() {
        assertFalse(
            SlotResolver.shouldPausePlayback(
                isVisible = true,
                isPowerSaveMode = false,
                pauseOnPowerSave = true,
                isPausedByDoubleTap = false,
            ),
        )
        assertTrue(
            SlotResolver.shouldPausePlayback(
                isVisible = false,
                isPowerSaveMode = false,
                pauseOnPowerSave = false,
                isPausedByDoubleTap = false,
            ),
        )
        assertTrue(
            SlotResolver.shouldPausePlayback(
                isVisible = true,
                isPowerSaveMode = true,
                pauseOnPowerSave = true,
                isPausedByDoubleTap = false,
            ),
        )
        assertFalse(
            SlotResolver.shouldPausePlayback(
                isVisible = true,
                isPowerSaveMode = true,
                pauseOnPowerSave = false,
                isPausedByDoubleTap = false,
            ),
        )
        assertTrue(
            SlotResolver.shouldPausePlayback(
                isVisible = true,
                isPowerSaveMode = false,
                pauseOnPowerSave = false,
                isPausedByDoubleTap = true,
            ),
        )
    }
}
