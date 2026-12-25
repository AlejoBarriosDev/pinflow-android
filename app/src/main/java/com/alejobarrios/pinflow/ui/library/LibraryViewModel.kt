package com.alejobarrios.pinflow.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alejobarrios.pinflow.domain.contract.WallpaperConfigRepository
import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val items: List<WallpaperItem> = emptyList(),
    val activeConfig: ActiveWallpaperConfig = ActiveWallpaperConfig(),
    val pendingDeleteItem: WallpaperItem? = null,
    val itemDeletedEvent: Boolean = false,
) {
    fun isHomeActive(itemId: String): Boolean = slotReferences(activeConfig.homeSlot, itemId)
    fun isLockActive(itemId: String): Boolean = slotReferences(activeConfig.lockSlot, itemId)

    private fun slotReferences(slot: ScreenSlotConfig, id: String): Boolean = when (slot) {
        is ScreenSlotConfig.VideoSlot -> slot.wallpaperId == id
        is ScreenSlotConfig.FrozenFrameSlot -> slot.wallpaperId == id
        is ScreenSlotConfig.StaticImageSlot,
        is ScreenSlotConfig.SolidColorSlot,
        ScreenSlotConfig.Unset,
        -> false
    }
}

class LibraryViewModel(
    private val libraryRepository: WallpaperLibraryDataSource,
    private val configRepository: WallpaperConfigRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                libraryRepository.itemsFlow,
                configRepository.activeConfigFlow,
            ) { items, config ->
                items to config
            }.collect { (items, config) ->
                _uiState.update {
                    it.copy(items = items, activeConfig = config)
                }
            }
        }
    }

    fun requestDelete(item: WallpaperItem) {
        _uiState.update { it.copy(pendingDeleteItem = item) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(pendingDeleteItem = null) }
    }

    fun confirmDelete() {
        val target = _uiState.value.pendingDeleteItem ?: return
        _uiState.update { it.copy(pendingDeleteItem = null) }
        viewModelScope.launch {
            val deleted = libraryRepository.delete(target.id)
            if (deleted) {
                _uiState.update { it.copy(itemDeletedEvent = true) }
            }
        }
    }

    fun onItemDeletedEventConsumed() {
        _uiState.update { it.copy(itemDeletedEvent = false) }
    }

    class Factory(
        private val libraryRepository: WallpaperLibraryDataSource,
        private val configRepository: WallpaperConfigRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LibraryViewModel(
                libraryRepository = libraryRepository,
                configRepository = configRepository,
            ) as T
    }
}
