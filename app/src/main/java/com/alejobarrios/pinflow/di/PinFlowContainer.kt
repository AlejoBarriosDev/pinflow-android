package com.alejobarrios.pinflow.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.alejobarrios.pinflow.ads.AdManager
import com.alejobarrios.pinflow.ads.AdMobManager
import com.alejobarrios.pinflow.data.download.MediaCacheHolder
import com.alejobarrios.pinflow.data.download.MediaDownloadManager
import com.alejobarrios.pinflow.data.extractor.MediaUrlExtractor
import com.alejobarrios.pinflow.data.storage.WallpaperConfigStore
import com.alejobarrios.pinflow.data.storage.WallpaperLibraryRepository
import com.alejobarrios.pinflow.diagnostics.DiagnosticsLogStore
import com.alejobarrios.pinflow.domain.contract.HlsCacheProvider
import com.alejobarrios.pinflow.domain.contract.MediaDownloader
import com.alejobarrios.pinflow.domain.contract.MediaExtractor
import com.alejobarrios.pinflow.domain.contract.WallpaperConfigRepository
import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityManager
import okhttp3.OkHttpClient

/**
 * Manual dependency injection container for PinFlow.
 */
class PinFlowContainer(
    context: Context,
    sharedDiagnosticsLogStore: DiagnosticsLogStore? = null,
) {

    val appContext: Context = context.applicationContext

    val diagnosticsLogStore: DiagnosticsLogStore by lazy {
        sharedDiagnosticsLogStore ?: DiagnosticsLogStore(appContext.filesDir)
    }

    val compatibilityManager: LiveWallpaperCompatibilityManager by lazy {
        LiveWallpaperCompatibilityManager(
            appContext = appContext,
            onAttemptLog = { attempts ->
                val summary = if (attempts.isEmpty()) {
                    "Picker launch blocked before attempting candidates"
                } else {
                    attempts.joinToString(separator = " | ") { attempt ->
                        val status = if (attempt.launched) "OK" else "FAIL"
                        val err = attempt.errorClass?.let { "($it: ${attempt.errorMessage.orEmpty()})" }.orEmpty()
                        "$status ${attempt.candidate.description}$err"
                    }
                }
                diagnosticsLogStore.log("INFO", "WallpaperPicker", summary)
            },
            onWarningLog = { message ->
                diagnosticsLogStore.log("WARN", "WallpaperCompat", message)
            },
        )
    }

    private val preferencesDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            produceFile = {
                appContext.preferencesDataStoreFile(WallpaperConfigStore.DATASTORE_NAME)
            },
        )
    }

    val okHttpClient: OkHttpClient by lazy {
        MediaUrlExtractor.defaultOkHttpClient()
    }

    val configRepository: WallpaperConfigRepository by lazy {
        WallpaperConfigStore(dataStore = preferencesDataStore)
    }

    val libraryRepository: WallpaperLibraryDataSource by lazy {
        WallpaperLibraryRepository(
            baseDir = appContext.filesDir,
            onItemDeleted = { deletedId -> clearDeletedItemsFromActiveSlots(setOf(deletedId)) },
            onItemsCleared = { clearedIds -> clearDeletedItemsFromActiveSlots(clearedIds.toSet()) },
        )
    }

    val hlsCacheProvider: HlsCacheProvider by lazy {
        MediaCacheHolder.getInstance(appContext, okHttpClient)
    }

    val mediaExtractor: MediaExtractor by lazy {
        MediaUrlExtractor(okHttpClient = okHttpClient)
    }

    val mediaDownloader: MediaDownloader by lazy {
        MediaDownloadManager(
            context = appContext,
            okHttpClient = okHttpClient,
            libraryRepository = libraryRepository,
            hlsCacheProvider = hlsCacheProvider,
        )
    }

    val adManager: AdManager by lazy {
        AdMobManager(
            context = appContext,
            diagnosticsLogStore = diagnosticsLogStore,
        )
    }

    private suspend fun clearDeletedItemsFromActiveSlots(deletedWallpaperIds: Set<String>) {
        if (deletedWallpaperIds.isEmpty()) return
        configRepository.updateActiveConfigAtomically { current ->
            val updatedHome = if (referencesAnyWallpaper(current.homeSlot, deletedWallpaperIds)) {
                ScreenSlotConfig.Unset
            } else {
                current.homeSlot
            }
            val updatedLock = if (referencesAnyWallpaper(current.lockSlot, deletedWallpaperIds)) {
                ScreenSlotConfig.Unset
            } else {
                current.lockSlot
            }
            if (updatedHome != current.homeSlot || updatedLock != current.lockSlot) {
                current.copy(
                    homeSlot = updatedHome,
                    lockSlot = updatedLock,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            } else {
                current
            }
        }
    }

    private fun referencesAnyWallpaper(slot: ScreenSlotConfig, wallpaperIds: Set<String>): Boolean =
        when (slot) {
            is ScreenSlotConfig.VideoSlot -> slot.wallpaperId in wallpaperIds
            is ScreenSlotConfig.FrozenFrameSlot -> slot.wallpaperId in wallpaperIds
            is ScreenSlotConfig.StaticImageSlot,
            is ScreenSlotConfig.SolidColorSlot,
            ScreenSlotConfig.Unset,
            -> false
        }
}
