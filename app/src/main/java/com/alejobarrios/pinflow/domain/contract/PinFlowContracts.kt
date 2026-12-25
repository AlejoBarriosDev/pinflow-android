package com.alejobarrios.pinflow.domain.contract

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.AppPreferences
import com.alejobarrios.pinflow.domain.model.DownloadState
import com.alejobarrios.pinflow.domain.model.ExtractedMedia
import com.alejobarrios.pinflow.domain.model.ExtractionResult
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

interface WallpaperConfigRepository {
    val activeConfigFlow: Flow<ActiveWallpaperConfig>
    val appPreferencesFlow: Flow<AppPreferences>
    suspend fun updateActiveConfig(config: ActiveWallpaperConfig)
    suspend fun updateActiveConfigAtomically(
        transform: (ActiveWallpaperConfig) -> ActiveWallpaperConfig,
    ) {
        updateActiveConfig(transform(activeConfigFlow.first()))
    }
    suspend fun updatePlaybackSettings(transform: (PlaybackSettings) -> PlaybackSettings)
    suspend fun updateAppPreferences(transform: (AppPreferences) -> AppPreferences)
}

interface WallpaperLibraryDataSource {
    val itemsFlow: StateFlow<List<WallpaperItem>>
    suspend fun getAll(): List<WallpaperItem>
    suspend fun getById(id: String): WallpaperItem?
    suspend fun upsert(item: WallpaperItem)
    suspend fun delete(id: String): Boolean
    suspend fun clearAll()
    suspend fun totalLibrarySizeBytes(): Long
}

interface MediaExtractor {
    suspend fun extract(rawInput: String): ExtractionResult
}

@androidx.annotation.OptIn(UnstableApi::class)
interface HlsCacheProvider {
    fun createReadOnlyCacheDataSourceFactory(): DataSource.Factory
    fun createWriteableCacheDataSourceFactory(): CacheDataSource.Factory
    fun getCacheSizeBytes(): Long
    fun clearCache()
    fun removeCachedUrl(url: String)
}

interface MediaDownloader {
    fun download(media: ExtractedMedia): Flow<DownloadState>
    suspend fun importLocalUri(
        uriString: String,
        displayNameHint: String? = null,
    ): Result<WallpaperItem>
    suspend fun copyStaticBackgroundImage(uriString: String): Result<String>
}

interface PinFlowAppGraphProvider {
    val configRepository: WallpaperConfigRepository
    val libraryRepository: WallpaperLibraryDataSource
    val hlsCacheProvider: HlsCacheProvider
}
