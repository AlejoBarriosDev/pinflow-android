package com.alejobarrios.pinflow.ui.preview

import android.app.WallpaperManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alejobarrios.pinflow.domain.contract.MediaDownloader
import com.alejobarrios.pinflow.domain.contract.WallpaperConfigRepository
import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import com.alejobarrios.pinflow.domain.model.ScaleMode
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.TargetMode
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import com.alejobarrios.pinflow.ui.theme.PinFlowSolidColorSwatches
import com.alejobarrios.pinflow.wallpaper.WallpaperApplyHelper
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityManager
import com.alejobarrios.pinflow.wallpaper.compat.PickerLaunchOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PreviewOverlayMode {
    OFF,
    LOCK,
    HOME,
}

enum class SlotPickerTarget {
    HOME,
    LOCK,
}

enum class PreviewFeedback {
    APPLIED_INSTANT,
    APPLIED_STATIC,
    STATIC_APPLY_ERROR,
    STATIC_BG_COPY_ERROR,
    UNSUPPORTED_LIVE_WALLPAPER,
}

data class PreviewApplyUiState(
    val wallpaperId: String = "",
    val item: WallpaperItem? = null,
    val isLoading: Boolean = true,
    val targetMode: TargetMode = TargetMode.BOTH,
    val homeSlot: ScreenSlotConfig = ScreenSlotConfig.Unset,
    val lockSlot: ScreenSlotConfig = ScreenSlotConfig.Unset,
    val playbackSettings: PlaybackSettings = PlaybackSettings(),
    val otherLibraryVideos: List<WallpaperItem> = emptyList(),
    val overlayMode: PreviewOverlayMode = PreviewOverlayMode.OFF,
    val isPausedInPreview: Boolean = false,
    val hasSeenPickerGuide: Boolean = false,
    val showPickerGuideDialog: Boolean = false,
    val isLiveWallpaperActive: Boolean = false,
    val isApplying: Boolean = false,
    val feedback: PreviewFeedback? = null,
    val launchPickerEvent: Boolean = false,
    val oemGuidanceOutcome: PickerLaunchOutcome? = null,
)

class PreviewApplyViewModel(
    private val wallpaperId: String,
    private val libraryRepository: WallpaperLibraryDataSource,
    private val configRepository: WallpaperConfigRepository,
    private val mediaDownloader: MediaDownloader,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PreviewApplyUiState(wallpaperId = wallpaperId))
    val uiState: StateFlow<PreviewApplyUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val item = libraryRepository.getById(wallpaperId)
            val allItems = libraryRepository.getAll()
            val prefs = configRepository.appPreferencesFlow.first()
            val activeConfig = configRepository.activeConfigFlow.first()

            val primarySlot = if (item != null) {
                ScreenSlotConfig.VideoSlot(item.id)
            } else {
                ScreenSlotConfig.Unset
            }

            val isAlreadyConfiguredForItem =
                activeConfig.homeSlot == primarySlot || activeConfig.lockSlot == primarySlot

            val initialTargetMode = if (isAlreadyConfiguredForItem) {
                activeConfig.targetMode
            } else {
                TargetMode.BOTH
            }

            val initialHome = if (isAlreadyConfiguredForItem) {
                activeConfig.homeSlot
            } else {
                primarySlot
            }

            val initialLock = if (isAlreadyConfiguredForItem) {
                activeConfig.lockSlot
            } else {
                primarySlot
            }

            val initialPlayback = if (activeConfig.updatedAtEpochMs > 0L) {
                activeConfig.playbackSettings
            } else {
                prefs.defaultPlaybackSettings
            }

            _uiState.update {
                it.copy(
                    item = item,
                    isLoading = false,
                    targetMode = initialTargetMode,
                    homeSlot = initialHome,
                    lockSlot = initialLock,
                    playbackSettings = initialPlayback,
                    otherLibraryVideos = allItems.filter { other ->
                        other.id != wallpaperId && other.mediaType != MediaType.STATIC_IMAGE
                    },
                    hasSeenPickerGuide = prefs.hasSeenPickerGuide,
                )
            }
        }

        viewModelScope.launch {
            configRepository.appPreferencesFlow.collect { prefs ->
                _uiState.update { it.copy(hasSeenPickerGuide = prefs.hasSeenPickerGuide) }
            }
        }
    }

    fun refreshLiveWallpaperStatus(context: Context) {
        val active = runCatching {
            WallpaperApplyHelper.isPinFlowLiveWallpaperActive(context)
        }.getOrDefault(false)
        _uiState.update { it.copy(isLiveWallpaperActive = active) }
    }

    fun onOverlayModeChange(mode: PreviewOverlayMode) {
        _uiState.update { it.copy(overlayMode = mode) }
    }

    fun onTogglePreviewPaused() {
        _uiState.update { it.copy(isPausedInPreview = !it.isPausedInPreview) }
    }

    fun onTargetModeSelected(mode: TargetMode) {
        val currentId = _uiState.value.item?.id ?: return
        val primary = ScreenSlotConfig.VideoSlot(currentId)
        _uiState.update { state ->
            val (newHome, newLock) = when (mode) {
                TargetMode.BOTH -> primary to primary
                TargetMode.HOME_ONLY -> primary to ScreenSlotConfig.Unset
                TargetMode.LOCK_ONLY -> {
                    val complementaryHome = if (state.homeSlot == primary || state.homeSlot is ScreenSlotConfig.Unset) {
                        ScreenSlotConfig.FrozenFrameSlot(currentId)
                    } else {
                        state.homeSlot
                    }
                    complementaryHome to primary
                }
                TargetMode.CUSTOM_DUAL -> {
                    val home = if (state.homeSlot is ScreenSlotConfig.Unset) {
                        ScreenSlotConfig.SolidColorSlot(PinFlowSolidColorSwatches.first())
                    } else {
                        state.homeSlot
                    }
                    val lock = if (state.lockSlot is ScreenSlotConfig.Unset) primary else state.lockSlot
                    home to lock
                }
            }
            state.copy(
                targetMode = mode,
                homeSlot = newHome,
                lockSlot = newLock,
            )
        }
    }

    fun onSetFrozenFrameSlot(target: SlotPickerTarget) {
        val id = _uiState.value.item?.id ?: return
        updateSlot(target, ScreenSlotConfig.FrozenFrameSlot(id))
    }

    fun onSetSolidColorSlot(target: SlotPickerTarget, argbColor: Long) {
        updateSlot(target, ScreenSlotConfig.SolidColorSlot(argbColor))
    }

    fun onSetVideoSlot(target: SlotPickerTarget, selectedWallpaperId: String) {
        updateSlot(target, ScreenSlotConfig.VideoSlot(selectedWallpaperId))
    }

    fun onGalleryImagePicked(target: SlotPickerTarget, uriString: String) {
        viewModelScope.launch {
            mediaDownloader.copyStaticBackgroundImage(uriString)
                .onSuccess { localPath ->
                    updateSlot(target, ScreenSlotConfig.StaticImageSlot(localPath))
                }
                .onFailure {
                    _uiState.update { it.copy(feedback = PreviewFeedback.STATIC_BG_COPY_ERROR) }
                }
        }
    }

    fun onToggleMuted() {
        updatePlayback { it.copy(isMuted = !it.isMuted) }
    }

    fun onScaleModeSelected(scaleMode: ScaleMode) {
        updatePlayback { it.copy(scaleMode = scaleMode) }
    }

    fun onSpeedSelected(speed: Float) {
        updatePlayback {
            it.copy(playbackSpeed = speed.coerceIn(PlaybackSettings.MIN_SPEED, PlaybackSettings.MAX_SPEED))
        }
    }

    fun onTogglePauseOnPowerSave() {
        updatePlayback { it.copy(pauseOnPowerSave = !it.pauseOnPowerSave) }
    }

    fun onToggleDoubleTapToPause() {
        updatePlayback { it.copy(doubleTapToPause = !it.doubleTapToPause) }
    }

    fun onApplyLiveWallpaperClick(context: Context) {
        val state = _uiState.value
        val item = state.item ?: return
        val isActive = runCatching {
            WallpaperApplyHelper.isPinFlowLiveWallpaperActive(context)
        }.getOrDefault(false)

        if (!isActive && !state.hasSeenPickerGuide) {
            _uiState.update {
                it.copy(
                    isApplying = false,
                    isLiveWallpaperActive = false,
                    showPickerGuideDialog = true,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true, isLiveWallpaperActive = isActive) }
            val configToSave = buildActiveConfig(item, state)
            configRepository.updateActiveConfig(configToSave)

            if (isActive) {
                _uiState.update {
                    it.copy(
                        isApplying = false,
                        feedback = PreviewFeedback.APPLIED_INSTANT,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isApplying = false,
                        launchPickerEvent = true,
                    )
                }
            }
        }
    }

    fun onDismissPickerGuide() {
        _uiState.update { it.copy(showPickerGuideDialog = false) }
    }

    fun onConfirmPickerGuide() {
        val state = _uiState.value
        val item = state.item
        _uiState.update { it.copy(showPickerGuideDialog = false, hasSeenPickerGuide = true) }
        viewModelScope.launch {
            if (item != null) {
                configRepository.updateActiveConfig(buildActiveConfig(item, state))
            }
            configRepository.updateAppPreferences { prefs ->
                prefs.copy(hasSeenPickerGuide = true)
            }
            _uiState.update { it.copy(launchPickerEvent = true) }
        }
    }

    fun onPickerLaunchConsumed(
        context: Context,
        compatibilityManager: LiveWallpaperCompatibilityManager =
            LiveWallpaperCompatibilityManager(context.applicationContext),
    ) {
        _uiState.update { it.copy(launchPickerEvent = false) }
        val outcome = WallpaperApplyHelper.launchLiveWallpaperPickerDetailed(
            context = context,
            compatibilityManager = compatibilityManager,
        )
        when (outcome) {
            is PickerLaunchOutcome.LaunchedLivePicker -> {
                _uiState.update { it.copy(oemGuidanceOutcome = null) }
            }
            is PickerLaunchOutcome.LaunchedFallbackChooser,
            is PickerLaunchOutcome.BlockedBySystem,
            is PickerLaunchOutcome.NoPickerAvailable,
            -> {
                _uiState.update { it.copy(oemGuidanceOutcome = outcome) }
            }
        }
    }

    fun onDismissOemGuidance() {
        _uiState.update { it.copy(oemGuidanceOutcome = null) }
    }

    fun onRetryPickerFromGuidance() {
        _uiState.update { it.copy(oemGuidanceOutcome = null, launchPickerEvent = true) }
    }

    fun onApplyStaticWallpaper(context: Context, targetFlags: Int) {
        val item = _uiState.value.item ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val result = WallpaperApplyHelper.applyStaticImageWallpaper(
                context = context,
                imagePath = item.localFilePath,
                targetFlags = targetFlags,
            )
            _uiState.update {
                it.copy(
                    isApplying = false,
                    feedback = if (result.isSuccess) {
                        PreviewFeedback.APPLIED_STATIC
                    } else {
                        PreviewFeedback.STATIC_APPLY_ERROR
                    },
                )
            }
        }
    }

    fun onFeedbackConsumed() {
        _uiState.update { it.copy(feedback = null) }
    }

    private fun updateSlot(target: SlotPickerTarget, slot: ScreenSlotConfig) {
        _uiState.update { state ->
            when (target) {
                SlotPickerTarget.HOME -> state.copy(homeSlot = slot)
                SlotPickerTarget.LOCK -> state.copy(lockSlot = slot)
            }
        }
    }

    private fun updatePlayback(transform: (PlaybackSettings) -> PlaybackSettings) {
        _uiState.update { state ->
            state.copy(playbackSettings = transform(state.playbackSettings))
        }
    }

    private fun buildActiveConfig(
        item: WallpaperItem,
        state: PreviewApplyUiState,
    ): ActiveWallpaperConfig {
        val primarySlot = ScreenSlotConfig.VideoSlot(item.id)
        val (resolvedHome, resolvedLock) = when (state.targetMode) {
            TargetMode.BOTH -> primarySlot to primarySlot
            TargetMode.HOME_ONLY -> primarySlot to ScreenSlotConfig.Unset
            TargetMode.LOCK_ONLY -> {
                val home = if (state.homeSlot is ScreenSlotConfig.Unset) {
                    ScreenSlotConfig.FrozenFrameSlot(item.id)
                } else {
                    state.homeSlot
                }
                home to primarySlot
            }
            TargetMode.CUSTOM_DUAL -> state.homeSlot to state.lockSlot
        }
        return ActiveWallpaperConfig(
            targetMode = state.targetMode,
            homeSlot = resolvedHome,
            lockSlot = resolvedLock,
            playbackSettings = state.playbackSettings,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    companion object {
        const val STATIC_FLAG_BOTH = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
    }

    class Factory(
        private val wallpaperId: String,
        private val libraryRepository: WallpaperLibraryDataSource,
        private val configRepository: WallpaperConfigRepository,
        private val mediaDownloader: MediaDownloader,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PreviewApplyViewModel(
                wallpaperId = wallpaperId,
                libraryRepository = libraryRepository,
                configRepository = configRepository,
                mediaDownloader = mediaDownloader,
            ) as T
    }
}
