package com.alejobarrios.pinflow.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alejobarrios.pinflow.data.extractor.UrlSanitizer
import com.alejobarrios.pinflow.domain.contract.MediaDownloader
import com.alejobarrios.pinflow.domain.contract.MediaExtractor
import com.alejobarrios.pinflow.domain.contract.WallpaperConfigRepository
import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.DownloadState
import com.alejobarrios.pinflow.domain.model.ExtractedMedia
import com.alejobarrios.pinflow.domain.model.ExtractionError
import com.alejobarrios.pinflow.domain.model.ExtractionResult
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import com.alejobarrios.pinflow.wallpaper.WallpaperApplyHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class HomeNotice {
    SHARED_URL_RECEIVED,
    DOWNLOAD_CANCELLED,
    CLIPBOARD_EMPTY,
    CLIPBOARD_NO_URL,
}

data class HomeUiState(
    val urlInput: String = "",
    val isExtracting: Boolean = false,
    val isImporting: Boolean = false,
    val activeMediaType: MediaType? = null,
    val downloadState: DownloadState = DownloadState.Idle,
    val extractionError: ExtractionError? = null,
    val importError: String? = null,
    val lastExtractedMedia: ExtractedMedia? = null,
    val activeConfig: ActiveWallpaperConfig = ActiveWallpaperConfig(),
    val libraryItems: List<WallpaperItem> = emptyList(),
    val isLiveWallpaperActive: Boolean = false,
    val notice: HomeNotice? = null,
    val navigateToPreviewId: String? = null,
) {
    val isBusy: Boolean
        get() = isExtracting || isImporting || downloadState is DownloadState.Progress
}

class HomeViewModel(
    private val mediaExtractor: MediaExtractor,
    private val mediaDownloader: MediaDownloader,
    private val configRepository: WallpaperConfigRepository,
    private val libraryRepository: WallpaperLibraryDataSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var transferJob: Job? = null

    init {
        viewModelScope.launch {
            configRepository.activeConfigFlow.collect { config ->
                _uiState.update { it.copy(activeConfig = config) }
            }
        }
        viewModelScope.launch {
            libraryRepository.itemsFlow.collect { items ->
                _uiState.update { it.copy(libraryItems = items) }
            }
        }
    }

    fun refreshLiveWallpaperStatus(context: Context) {
        val active = runCatching {
            WallpaperApplyHelper.isPinFlowLiveWallpaperActive(context)
        }.getOrDefault(false)
        _uiState.update { it.copy(isLiveWallpaperActive = active) }
    }

    fun onUrlInputChange(value: String) {
        _uiState.update {
            it.copy(
                urlInput = value,
                extractionError = null,
                importError = null,
                notice = null,
            )
        }
    }

    fun onClearUrl() {
        _uiState.update {
            it.copy(
                urlInput = "",
                extractionError = null,
                importError = null,
                downloadState = if (it.downloadState is DownloadState.Failed) DownloadState.Idle else it.downloadState,
                lastExtractedMedia = null,
                notice = null,
            )
        }
    }

    fun onClipboardText(rawText: String?) {
        if (rawText.isNullOrBlank()) {
            _uiState.update { it.copy(notice = HomeNotice.CLIPBOARD_EMPTY) }
            return
        }
        val sanitized = UrlSanitizer.sanitize(rawText)
        if (sanitized == null) {
            _uiState.update { it.copy(notice = HomeNotice.CLIPBOARD_NO_URL) }
        } else {
            _uiState.update {
                it.copy(
                    urlInput = sanitized,
                    extractionError = null,
                    importError = null,
                    notice = null,
                )
            }
        }
    }

    fun onSharedTextReceived(rawText: String) {
        val sanitized = UrlSanitizer.sanitize(rawText) ?: rawText.trim()
        _uiState.update {
            it.copy(
                urlInput = sanitized,
                extractionError = null,
                importError = null,
                downloadState = DownloadState.Idle,
                notice = HomeNotice.SHARED_URL_RECEIVED,
            )
        }
        startExtraction(sanitized)
    }

    fun onExtractClick() {
        val input = _uiState.value.urlInput.trim()
        startExtraction(input)
    }

    fun onRetry() {
        val state = _uiState.value
        val cachedMedia = state.lastExtractedMedia
        if (state.downloadState is DownloadState.Failed && cachedMedia != null) {
            startDownload(cachedMedia)
        } else {
            startExtraction(state.urlInput.trim())
        }
    }

    fun onCancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        _uiState.update {
            it.copy(
                isExtracting = false,
                isImporting = false,
                downloadState = DownloadState.Idle,
                activeMediaType = null,
                notice = HomeNotice.DOWNLOAD_CANCELLED,
            )
        }
    }

    fun onImportLocalUri(uriString: String, displayNameHint: String? = null) {
        transferJob?.cancel()
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    isExtracting = false,
                    extractionError = null,
                    importError = null,
                    downloadState = DownloadState.Idle,
                    notice = null,
                )
            }
            val result = mediaDownloader.importLocalUri(uriString, displayNameHint)
            result.onSuccess { item ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        navigateToPreviewId = item.id,
                    )
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        importError = error.message.orEmpty(),
                    )
                }
            }
        }
    }

    fun onPreviewNavigated() {
        _uiState.update { it.copy(navigateToPreviewId = null) }
    }

    fun onNoticeConsumed() {
        _uiState.update { it.copy(notice = null) }
    }

    private fun startExtraction(rawInput: String) {
        transferJob?.cancel()
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExtracting = true,
                    isImporting = false,
                    extractionError = null,
                    importError = null,
                    downloadState = DownloadState.Idle,
                    lastExtractedMedia = null,
                    activeMediaType = null,
                )
            }

            when (val result = mediaExtractor.extract(rawInput)) {
                is ExtractionResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isExtracting = false,
                            extractionError = result.error,
                        )
                    }
                }
                is ExtractionResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isExtracting = false,
                            lastExtractedMedia = result.media,
                            activeMediaType = result.media.mediaType,
                        )
                    }
                    collectDownload(result.media)
                }
            }
        }
    }

    private fun startDownload(media: ExtractedMedia) {
        transferJob?.cancel()
        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExtracting = false,
                    extractionError = null,
                    importError = null,
                    activeMediaType = media.mediaType,
                    downloadState = DownloadState.Progress(0L, -1L, null),
                )
            }
            collectDownload(media)
        }
    }

    private suspend fun collectDownload(media: ExtractedMedia) {
        mediaDownloader.download(media).collect { state ->
            when (state) {
                is DownloadState.Completed -> {
                    _uiState.update {
                        it.copy(
                            downloadState = DownloadState.Idle,
                            activeMediaType = null,
                            lastExtractedMedia = null,
                            navigateToPreviewId = state.item.id,
                        )
                    }
                }
                is DownloadState.Failed -> {
                    _uiState.update {
                        it.copy(
                            downloadState = state,
                            activeMediaType = media.mediaType,
                        )
                    }
                }
                DownloadState.Idle,
                is DownloadState.Progress,
                -> {
                    _uiState.update {
                        it.copy(
                            downloadState = state,
                            activeMediaType = media.mediaType,
                        )
                    }
                }
            }
        }
    }

    class Factory(
        private val mediaExtractor: MediaExtractor,
        private val mediaDownloader: MediaDownloader,
        private val configRepository: WallpaperConfigRepository,
        private val libraryRepository: WallpaperLibraryDataSource,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel(
                mediaExtractor = mediaExtractor,
                mediaDownloader = mediaDownloader,
                configRepository = configRepository,
                libraryRepository = libraryRepository,
            ) as T
    }
}
