package com.alejobarrios.pinflow.data.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.AppLanguage
import com.alejobarrios.pinflow.domain.model.AppPreferences
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import com.alejobarrios.pinflow.domain.model.ScaleMode
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.TargetMode
import com.alejobarrios.pinflow.domain.model.ThemeMode
import java.io.File
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class WallpaperConfigStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createDataStore(scope: TestScope, fileName: String = "pinflow_test.preferences_pb"): DataStore<Preferences> {
        val file = File(tempFolder.root, fileName)
        return PreferenceDataStoreFactory.create(
            scope = scope.backgroundScope,
            produceFile = { file },
        )
    }

    @Test
    fun defaults_emittedWhenDataStoreIsEmpty() = runTest {
        val store = WallpaperConfigStore(createDataStore(this))

        val config = store.activeConfigFlow.first()
        val prefs = store.appPreferencesFlow.first()

        assertEquals(ActiveWallpaperConfig(), config)
        assertEquals(TargetMode.BOTH, config.targetMode)
        assertEquals(ScreenSlotConfig.Unset, config.homeSlot)
        assertEquals(ScreenSlotConfig.Unset, config.lockSlot)
        assertTrue(config.playbackSettings.isMuted)
        assertEquals(ScaleMode.CENTER_CROP, config.playbackSettings.scaleMode)
        assertEquals(1.0f, config.playbackSettings.playbackSpeed, 0.0001f)

        assertEquals(AppPreferences(), prefs)
        assertEquals(ThemeMode.DARK, prefs.themeMode)
        assertTrue(prefs.dynamicColor)
        assertEquals(AppLanguage.SPANISH, prefs.language)
        assertFalse(prefs.hasSeenPickerGuide)
    }

    @Test
    fun updateActiveConfig_persistsRoundTripAndHandlesTimestamps() = runTest {
        val fileName = "roundtrip.preferences_pb"
        val ds1 = createDataStore(this, fileName)
        val store1 = WallpaperConfigStore(ds1)

        val explicitConfig = ActiveWallpaperConfig(
            targetMode = TargetMode.CUSTOM_DUAL,
            homeSlot = ScreenSlotConfig.StaticImageSlot("/data/bg.jpg"),
            lockSlot = ScreenSlotConfig.VideoSlot("vid-123"),
            playbackSettings = PlaybackSettings(
                isMuted = false,
                scaleMode = ScaleMode.FIT,
                playbackSpeed = 1.5f,
                pauseOnPowerSave = false,
                doubleTapToPause = true,
            ),
            updatedAtEpochMs = 1_700_000_000_000L,
        )
        store1.updateActiveConfig(explicitConfig)
        assertEquals(explicitConfig, store1.activeConfigFlow.first())

        val frozenConfig = explicitConfig.copy(
            targetMode = TargetMode.LOCK_ONLY,
            homeSlot = ScreenSlotConfig.FrozenFrameSlot("vid-123"),
            lockSlot = ScreenSlotConfig.SolidColorSlot(0xFF112233L),
            updatedAtEpochMs = 0L,
        )
        val before = System.currentTimeMillis()
        store1.updateActiveConfig(frozenConfig)
        val persisted = store1.activeConfigFlow.first()

        assertEquals(TargetMode.LOCK_ONLY, persisted.targetMode)
        assertEquals(ScreenSlotConfig.FrozenFrameSlot("vid-123"), persisted.homeSlot)
        assertEquals(ScreenSlotConfig.SolidColorSlot(0xFF112233L), persisted.lockSlot)
        assertTrue(persisted.updatedAtEpochMs >= before)
    }

    @Test
    fun updatePlaybackSettings_clampsSpeedToSupportedBoundsAndHandlesNaN() = runTest {
        val store = WallpaperConfigStore(createDataStore(this, "clamp_playback.preferences_pb"))

        store.updatePlaybackSettings { it.copy(playbackSpeed = 0.1f, isMuted = false) }
        var config = store.activeConfigFlow.first()
        assertEquals(PlaybackSettings.MIN_SPEED, config.playbackSettings.playbackSpeed, 0.0001f)
        assertFalse(config.playbackSettings.isMuted)

        store.updatePlaybackSettings { it.copy(playbackSpeed = 5.0f) }
        config = store.activeConfigFlow.first()
        assertEquals(PlaybackSettings.MAX_SPEED, config.playbackSettings.playbackSpeed, 0.0001f)

        store.updatePlaybackSettings { it.copy(playbackSpeed = Float.NaN) }
        config = store.activeConfigFlow.first()
        assertEquals(1.0f, config.playbackSettings.playbackSpeed, 0.0001f)

        store.updatePlaybackSettings { it.copy(playbackSpeed = Float.NEGATIVE_INFINITY) }
        config = store.activeConfigFlow.first()
        assertEquals(1.0f, config.playbackSettings.playbackSpeed, 0.0001f)

        store.updatePlaybackSettings { it.copy(playbackSpeed = Float.POSITIVE_INFINITY) }
        config = store.activeConfigFlow.first()
        assertEquals(1.0f, config.playbackSettings.playbackSpeed, 0.0001f)
    }

    @Test
    fun playbackSettings_clampedSpeedHandlesNonFiniteValues() {
        assertEquals(1.0f, PlaybackSettings(playbackSpeed = Float.NaN).clampedSpeed(), 0.0001f)
        assertEquals(1.0f, PlaybackSettings(playbackSpeed = Float.POSITIVE_INFINITY).clampedSpeed(), 0.0001f)
        assertEquals(1.0f, PlaybackSettings(playbackSpeed = Float.NEGATIVE_INFINITY).clampedSpeed(), 0.0001f)
        assertEquals(PlaybackSettings.MIN_SPEED, PlaybackSettings(playbackSpeed = -5.0f).clampedSpeed(), 0.0001f)
        assertEquals(PlaybackSettings.MAX_SPEED, PlaybackSettings(playbackSpeed = 9.0f).clampedSpeed(), 0.0001f)
    }

    @Test
    fun updateAppPreferences_updatesFieldsAndClampsDefaultSpeed() = runTest {
        val store = WallpaperConfigStore(createDataStore(this, "prefs.preferences_pb"))

        store.updateAppPreferences {
            it.copy(
                themeMode = ThemeMode.LIGHT,
                dynamicColor = false,
                language = AppLanguage.ENGLISH,
                hasSeenPickerGuide = true,
                defaultPlaybackSettings = it.defaultPlaybackSettings.copy(
                    playbackSpeed = 9.9f,
                    scaleMode = ScaleMode.FIT,
                    doubleTapToPause = true,
                ),
            )
        }

        val prefs = store.appPreferencesFlow.first()
        assertEquals(ThemeMode.LIGHT, prefs.themeMode)
        assertFalse(prefs.dynamicColor)
        assertEquals(AppLanguage.ENGLISH, prefs.language)
        assertTrue(prefs.hasSeenPickerGuide)
        assertEquals(PlaybackSettings.MAX_SPEED, prefs.defaultPlaybackSettings.playbackSpeed, 0.0001f)
        assertEquals(ScaleMode.FIT, prefs.defaultPlaybackSettings.scaleMode)
        assertTrue(prefs.defaultPlaybackSettings.doubleTapToPause)

        store.updateAppPreferences {
            it.copy(defaultPlaybackSettings = it.defaultPlaybackSettings.copy(playbackSpeed = 0.01f))
        }
        assertEquals(
            PlaybackSettings.MIN_SPEED,
            store.appPreferencesFlow.first().defaultPlaybackSettings.playbackSpeed,
            0.0001f,
        )
    }

    @Test
    fun corruptAndUnknownJson_recoversGracefullyWithoutCrashing() = runTest {
        val dataStore = createDataStore(this, "corrupt.preferences_pb")
        dataStore.edit { prefs ->
            prefs[WallpaperConfigStore.KEY_ACTIVE_CONFIG] = "{not valid json!!!"
            prefs[WallpaperConfigStore.KEY_APP_PREFERENCES] = "[\"unexpected_array\"]"
        }

        val store = WallpaperConfigStore(dataStore)
        assertEquals(ActiveWallpaperConfig(), store.activeConfigFlow.first())
        assertEquals(AppPreferences(), store.appPreferencesFlow.first())

        // Unknown fields should be ignored safely and out-of-range persisted speed clamped.
        dataStore.edit { prefs ->
            prefs[WallpaperConfigStore.KEY_ACTIVE_CONFIG] =
                """{"targetMode":"HOME_ONLY","unknownField":42,"playbackSettings":{"playbackSpeed":3.5}}"""
            prefs[WallpaperConfigStore.KEY_APP_PREFERENCES] =
                """{"language":"ENGLISH","futureFlag":true}"""
        }

        val recoveredConfig = store.activeConfigFlow.first()
        assertEquals(TargetMode.HOME_ONLY, recoveredConfig.targetMode)
        assertEquals(PlaybackSettings.MAX_SPEED, recoveredConfig.playbackSettings.playbackSpeed, 0.0001f)
        assertEquals(AppLanguage.ENGLISH, store.appPreferencesFlow.first().language)
    }

    @Test
    fun reactiveFlows_emitUpdatesAndRecoverFromIOException() = runTest(StandardTestDispatcher()) {
        val store = WallpaperConfigStore(createDataStore(this, "reactive.preferences_pb"))
        val emissions = mutableListOf<ActiveWallpaperConfig>()
        val collectJob = launch {
            store.activeConfigFlow.take(3).toList(emissions)
        }
        advanceUntilIdle()

        store.updateActiveConfig(
            ActiveWallpaperConfig(targetMode = TargetMode.HOME_ONLY, updatedAtEpochMs = 100L),
        )
        advanceUntilIdle()

        store.updateActiveConfig(
            ActiveWallpaperConfig(targetMode = TargetMode.BOTH, updatedAtEpochMs = 200L),
        )
        advanceUntilIdle()
        collectJob.join()

        assertEquals(3, emissions.size)
        assertEquals(TargetMode.BOTH, emissions[0].targetMode)
        assertEquals(TargetMode.HOME_ONLY, emissions[1].targetMode)
        assertEquals(TargetMode.BOTH, emissions[2].targetMode)

        // Verify IOException from underlying DataStore recovers cleanly with defaults.
        val failingDataStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("Disk read failure") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                emptyPreferences()
        }
        val failingStore = WallpaperConfigStore(failingDataStore)
        assertEquals(ActiveWallpaperConfig(), failingStore.activeConfigFlow.first())
        assertEquals(AppPreferences(), failingStore.appPreferencesFlow.first())
    }
}
