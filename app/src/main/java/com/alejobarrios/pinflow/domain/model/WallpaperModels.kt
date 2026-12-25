package com.alejobarrios.pinflow.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MediaType {
    VIDEO_MP4,
    VIDEO_HLS,
    ANIMATED_GIF,
    STATIC_IMAGE,
}

@Serializable
enum class MediaSource {
    PINTEREST,
    DIRECT_URL,
    WEB_PAGE,
    LOCAL_FILE,
}

@Serializable
enum class TargetMode {
    BOTH,
    HOME_ONLY,
    LOCK_ONLY,
    CUSTOM_DUAL,
}

@Serializable
enum class ScaleMode {
    CENTER_CROP,
    FIT,
}

@Serializable
enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
}

@Serializable
enum class AppLanguage(val tag: String) {
    SPANISH("es"),
    ENGLISH("en");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: SPANISH
    }
}

@Serializable
data class WallpaperItem(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val resolvedMediaUrl: String,
    val localFilePath: String,
    val thumbnailPath: String?,
    val mediaType: MediaType,
    val source: MediaSource,
    val width: Int = 0,
    val height: Int = 0,
    val fileSizeBytes: Long = 0L,
    val createdAtEpochMs: Long,
)

@Serializable
sealed interface ScreenSlotConfig {
    @Serializable
    @SerialName("video")
    data class VideoSlot(val wallpaperId: String) : ScreenSlotConfig

    @Serializable
    @SerialName("static_image")
    data class StaticImageSlot(val localPath: String) : ScreenSlotConfig

    @Serializable
    @SerialName("frozen_frame")
    data class FrozenFrameSlot(val wallpaperId: String) : ScreenSlotConfig

    @Serializable
    @SerialName("solid_color")
    data class SolidColorSlot(val argbColor: Long) : ScreenSlotConfig

    @Serializable
    @SerialName("unset")
    data object Unset : ScreenSlotConfig
}

@Serializable
data class PlaybackSettings(
    val isMuted: Boolean = true,
    val scaleMode: ScaleMode = ScaleMode.CENTER_CROP,
    val playbackSpeed: Float = 1.0f,
    val pauseOnPowerSave: Boolean = true,
    val doubleTapToPause: Boolean = false,
) {
    fun clampedSpeed(): Float = clampSpeed(playbackSpeed)

    companion object {
        const val MIN_SPEED: Float = 0.5f
        const val MAX_SPEED: Float = 2.0f
        val SUPPORTED_SPEEDS: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

        fun clampSpeed(value: Float): Float =
            if (!value.isFinite()) 1.0f else value.coerceIn(MIN_SPEED, MAX_SPEED)
    }
}

@Serializable
data class ActiveWallpaperConfig(
    val targetMode: TargetMode = TargetMode.BOTH,
    val homeSlot: ScreenSlotConfig = ScreenSlotConfig.Unset,
    val lockSlot: ScreenSlotConfig = ScreenSlotConfig.Unset,
    val playbackSettings: PlaybackSettings = PlaybackSettings(),
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = true,
    val language: AppLanguage = AppLanguage.SPANISH,
    val defaultPlaybackSettings: PlaybackSettings = PlaybackSettings(),
    val hasSeenPickerGuide: Boolean = false,
)

data class ExtractedMedia(
    val title: String,
    val sourceUrl: String,
    val resolvedMediaUrl: String,
    val mediaType: MediaType,
    val source: MediaSource,
    val thumbnailUrl: String? = null,
    val width: Int = 0,
    val height: Int = 0,
)

sealed interface ExtractionError {
    data object InvalidUrl : ExtractionError
    data object PrivateOrUnavailable : ExtractionError
    data object NoMediaFound : ExtractionError
    data class HttpError(val code: Int) : ExtractionError
    data class NetworkError(val message: String?) : ExtractionError
}

sealed interface ExtractionResult {
    data class Success(val media: ExtractedMedia) : ExtractionResult
    data class Failure(val error: ExtractionError) : ExtractionResult
}

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Progress(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val fraction: Float?,
    ) : DownloadState
    data class Completed(val item: WallpaperItem) : DownloadState
    data class Failed(
        val reason: String,
        val throwable: Throwable? = null,
    ) : DownloadState
}
