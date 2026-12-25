package com.alejobarrios.pinflow.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alejobarrios.pinflow.domain.contract.HlsCacheProvider
import com.alejobarrios.pinflow.domain.contract.WallpaperConfigRepository
import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.AppLanguage
import com.alejobarrios.pinflow.domain.model.AppPreferences
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import com.alejobarrios.pinflow.domain.model.ScaleMode
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SettingsFeedback {
    HLS_CLEARED,
    LIBRARY_CLEARED,
}

data class SettingsUiState(
    val preferences: AppPreferences = AppPreferences(),
    val librarySizeBytes: Long = 0L,
    val hlsCacheSizeBytes: Long = 0L,
    val showClearLibraryDialog: Boolean = false,
    val feedback: SettingsFeedback? = null,
) {
    val totalSizeBytes: Long
        get() = librarySizeBytes + hlsCacheSizeBytes
}

class SettingsViewModel(
    private val configRepository: WallpaperConfigRepository,
    private val libraryRepository: WallpaperLibraryDataSource,
    private val hlsCacheProvider: HlsCacheProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            configRepository.appPreferencesFlow.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
        viewModelScope.launch {
            libraryRepository.itemsFlow.collect {
                refreshStorageUsage()
            }
        }
        refreshStorageUsage()
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            val libBytes = libraryRepository.totalLibrarySizeBytes()
            val hlsBytes = withContext(Dispatchers.IO) {
                runCatching { hlsCacheProvider.getCacheSizeBytes() }.getOrDefault(0L)
            }
            _uiState.update {
                it.copy(
                    librarySizeBytes = libBytes,
                    hlsCacheSizeBytes = hlsBytes,
                )
            }
        }
    }

    fun onToggleDefaultMuted() {
        updateDefaultPlayback { it.copy(isMuted = !it.isMuted) }
    }

    fun onDefaultScaleModeSelected(scaleMode: ScaleMode) {
        updateDefaultPlayback { it.copy(scaleMode = scaleMode) }
    }

    fun onDefaultSpeedSelected(speed: Float) {
        updateDefaultPlayback {
            it.copy(playbackSpeed = speed.coerceIn(PlaybackSettings.MIN_SPEED, PlaybackSettings.MAX_SPEED))
        }
    }

    fun onTogglePauseOnPowerSave() {
        updateDefaultPlayback { it.copy(pauseOnPowerSave = !it.pauseOnPowerSave) }
    }

    fun onToggleDoubleTapToPause() {
        updateDefaultPlayback { it.copy(doubleTapToPause = !it.doubleTapToPause) }
    }

    fun onThemeModeSelected(themeMode: ThemeMode) {
        viewModelScope.launch {
            configRepository.updateAppPreferences { it.copy(themeMode = themeMode) }
        }
    }

    fun onToggleDynamicColor() {
        viewModelScope.launch {
            configRepository.updateAppPreferences { it.copy(dynamicColor = !it.dynamicColor) }
        }
    }

    fun onLanguageSelected(language: AppLanguage) {
        viewModelScope.launch {
            configRepository.updateAppPreferences { it.copy(language = language) }
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(language.tag),
            )
        }
    }

    fun onClearHlsCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                hlsCacheProvider.clearCache()
            }
            refreshStorageUsage()
            _uiState.update { it.copy(feedback = SettingsFeedback.HLS_CLEARED) }
        }
    }

    fun onRequestClearLibrary() {
        _uiState.update { it.copy(showClearLibraryDialog = true) }
    }

    fun onDismissClearLibraryDialog() {
        _uiState.update { it.copy(showClearLibraryDialog = false) }
    }

    fun onConfirmClearLibrary() {
        _uiState.update { it.copy(showClearLibraryDialog = false) }
        viewModelScope.launch {
            libraryRepository.clearAll()
            val current = configRepository.activeConfigFlow.first()
            configRepository.updateActiveConfig(
                current.copy(
                    homeSlot = ScreenSlotConfig.Unset,
                    lockSlot = ScreenSlotConfig.Unset,
                    updatedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            refreshStorageUsage()
            _uiState.update { it.copy(feedback = SettingsFeedback.LIBRARY_CLEARED) }
        }
    }

    fun onFeedbackConsumed() {
        _uiState.update { it.copy(feedback = null) }
    }

    private fun updateDefaultPlayback(transform: (PlaybackSettings) -> PlaybackSettings) {
        viewModelScope.launch {
            configRepository.updateAppPreferences { prefs ->
                prefs.copy(defaultPlaybackSettings = transform(prefs.defaultPlaybackSettings))
            }
            configRepository.updatePlaybackSettings(transform)
        }
    }

    class Factory(
        private val configRepository: WallpaperConfigRepository,
        private val libraryRepository: WallpaperLibraryDataSource,
        private val hlsCacheProvider: HlsCacheProvider,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SettingsViewModel(
                configRepository = configRepository,
                libraryRepository = libraryRepository,
                hlsCacheProvider = hlsCacheProvider,
            ) as T
    }
}
