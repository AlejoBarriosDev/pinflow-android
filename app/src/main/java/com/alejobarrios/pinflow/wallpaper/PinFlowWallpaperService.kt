package com.alejobarrios.pinflow.wallpaper

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.alejobarrios.pinflow.PinFlowApplication
import com.alejobarrios.pinflow.domain.contract.PinFlowAppGraphProvider
import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

/**
 * PinFlow Android Live Wallpaper service supporting dual-screen slot switching (Home vs. Lock),
 * unified GLES 2.0 rendering (ExoPlayer video, static image, frozen frame, animated GIF, solid
 * color), power-save auto-pause, and optional double-tap pause/resume.
 *
 * All mutable state is scoped strictly inside each [PinFlowEngine] instance.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PinFlowWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = PinFlowEngine()

    inner class PinFlowEngine : Engine() {

        private val mainHandler = Handler(Looper.getMainLooper())
        private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val renderer = WallpaperGlRenderer()

        private var appGraph: PinFlowAppGraphProvider? = null
        private var exoPlayer: ExoPlayer? = null
        private var gifPlayer: GifFramePlayer? = null
        private var hasStaticBitmap: Boolean = false
        private var resolveJob: Job? = null
        private var renderGeneration: Long = 0L
        private var isSurfaceActive: Boolean = false

        private var currentConfig: ActiveWallpaperConfig = ActiveWallpaperConfig()
        private var currentSlot: ScreenSlotConfig = ScreenSlotConfig.Unset
        private var currentVideoPathOrUrl: String? = null
        private var currentVideoSurface: Surface? = null

        private var isVisible: Boolean = false
        private var isDeviceLocked: Boolean = false
        private var isPowerSaveMode: Boolean = false
        private var isPausedByDoubleTap: Boolean = false
        private var receiverRegistered: Boolean = false

        private val gestureDetector: GestureDetector by lazy {
            GestureDetector(
                applicationContext,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onDoubleTap(e: MotionEvent): Boolean {
                        if (currentConfig.playbackSettings.doubleTapToPause) {
                            isPausedByDoubleTap = !isPausedByDoubleTap
                            applyPlaybackState()
                            return true
                        }
                        return false
                    }
                },
            )
        }

        private val systemStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        isDeviceLocked = true
                        resolveJob?.cancel()
                        resolveJob = null
                        gifPlayer?.pause()
                        exoPlayer?.let { player ->
                            try {
                                player.playWhenReady = false
                                player.stop()
                            } catch (t: Throwable) {
                                (application as? PinFlowApplication)?.diagnosticsLogStore?.log(
                                    level = "WARN",
                                    tag = "WallpaperPlayer",
                                    message = "Failed to stop ExoPlayer on screen off: ${t.javaClass.simpleName}: ${t.message}",
                                )
                            }
                        }
                        currentVideoPathOrUrl = null
                    }

                    Intent.ACTION_USER_PRESENT -> {
                        isDeviceLocked = false
                        resolveAndRenderCurrentSlot()
                    }

                    Intent.ACTION_SCREEN_ON -> {
                        pollSystemStates()
                        resolveAndRenderCurrentSlot()
                    }

                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                        pollSystemStates()
                        applyPlaybackState()
                    }
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            appGraph = applicationContext as? PinFlowAppGraphProvider
            pollSystemStates()
            registerSystemReceivers()
            observeConfigChanges()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            isSurfaceActive = true
            renderGeneration++
            val frame = holder.surfaceFrame
            renderer.start(holder, frame.width(), frame.height())
            resolveAndRenderCurrentSlot()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            renderer.onSurfaceChanged(width, height)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            isVisible = visible
            if (visible) {
                pollSystemStates()
                resolveAndRenderCurrentSlot()
            } else {
                applyPlaybackState()
            }
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (currentConfig.playbackSettings.doubleTapToPause) {
                gestureDetector.onTouchEvent(event)
            }
            super.onTouchEvent(event)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            isSurfaceActive = false
            renderGeneration++
            resolveJob?.cancel()
            resolveJob = null
            releaseGifPlayer()
            releaseExoPlayer()
            renderer.release()
            currentVideoSurface = null
            currentVideoPathOrUrl = null
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            isSurfaceActive = false
            renderGeneration++
            resolveJob?.cancel()
            resolveJob = null
            unregisterSystemReceivers()
            engineScope.cancel()
            mainHandler.removeCallbacksAndMessages(null)
            releaseGifPlayer()
            releaseExoPlayer()
            clearStaticBitmapState()
            renderer.release()
            super.onDestroy()
        }

        private fun registerSystemReceivers() {
            if (receiverRegistered) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            try {
                ContextCompat.registerReceiver(
                    applicationContext,
                    systemStateReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                receiverRegistered = true
            } catch (t: Throwable) {
                receiverRegistered = false
                (application as? PinFlowApplication)?.diagnosticsLogStore?.log(
                    level = "WARN",
                    tag = "WallpaperService",
                    message = "Failed to register system state receiver: ${t.javaClass.simpleName}: ${t.message}",
                    throwable = t,
                )
            }
        }

        private fun unregisterSystemReceivers() {
            if (!receiverRegistered) return
            try {
                applicationContext.unregisterReceiver(systemStateReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered or never registered cleanly in headless environments.
            } finally {
                receiverRegistered = false
            }
        }

        private fun pollSystemStates() {
            val keyguard = applicationContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            isDeviceLocked = keyguard?.isKeyguardLocked ?: false

            val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            isPowerSaveMode = powerManager?.isPowerSaveMode ?: false
        }

        private fun observeConfigChanges() {
            val configRepo = appGraph?.configRepository ?: return
            engineScope.launch {
                configRepo.activeConfigFlow.collectLatest { config ->
                    currentConfig = config
                    setTouchEventsEnabled(config.playbackSettings.doubleTapToPause)
                    renderer.setScaleMode(config.playbackSettings.scaleMode)
                    applyPlaybackSettingsToPlayers(config.playbackSettings)
                    resolveAndRenderCurrentSlot()
                }
            }
        }

        private fun resolveAndRenderCurrentSlot() {
            resolveJob?.cancel()
            val generation = ++renderGeneration
            resolveJob = engineScope.launch {
                val library = appGraph?.libraryRepository
                val itemsById: Map<String, WallpaperItem> = library
                    ?.getAll()
                    ?.associateBy { it.id }
                    ?: emptyMap()

                if (generation != renderGeneration || !isSurfaceActive) return@launch

                val resolvedSlot = SlotResolver.resolve(
                    config = currentConfig,
                    isDeviceLocked = isDeviceLocked,
                    isPreview = isPreview,
                    isFileAvailable = { slot -> isSlotAvailable(slot, itemsById) },
                )

                val slotChanged = resolvedSlot != currentSlot
                currentSlot = resolvedSlot
                val stoppedVideo = resolvedSlot is ScreenSlotConfig.VideoSlot &&
                    exoPlayer != null &&
                    (currentVideoPathOrUrl == null || exoPlayer?.playbackState == Player.STATE_IDLE)

                if (slotChanged || stoppedVideo || (exoPlayer == null && gifPlayer == null && !hasStaticBitmap)) {
                    (application as? PinFlowApplication)?.diagnosticsLogStore?.log(
                        level = "INFO",
                        tag = "WallpaperService",
                        message = "Rendering slot=${resolvedSlot.javaClass.simpleName} (changed=$slotChanged, stoppedVideo=$stoppedVideo)",
                    )
                    renderSlot(resolvedSlot, itemsById, generation)
                } else {
                    applyPlaybackState()
                }
            }
        }

        private fun isSlotAvailable(
            slot: ScreenSlotConfig,
            itemsById: Map<String, WallpaperItem>,
        ): Boolean = when (slot) {
            is ScreenSlotConfig.VideoSlot -> {
                val item = itemsById[slot.wallpaperId] ?: return false
                when (item.mediaType) {
                    MediaType.VIDEO_HLS -> item.resolvedMediaUrl.isNotBlank() || File(item.localFilePath).exists()
                    MediaType.VIDEO_MP4,
                    MediaType.ANIMATED_GIF,
                    MediaType.STATIC_IMAGE,
                    -> File(item.localFilePath).exists()
                }
            }

            is ScreenSlotConfig.FrozenFrameSlot -> {
                val item = itemsById[slot.wallpaperId] ?: return false
                val thumbPath = item.thumbnailPath ?: return false
                File(thumbPath).exists()
            }

            is ScreenSlotConfig.StaticImageSlot -> File(slot.localPath).exists()
            is ScreenSlotConfig.SolidColorSlot -> true
            is ScreenSlotConfig.Unset -> true
        }

        private fun renderSlot(
            slot: ScreenSlotConfig,
            itemsById: Map<String, WallpaperItem>,
            generation: Long,
        ) {
            when (slot) {
                is ScreenSlotConfig.SolidColorSlot -> {
                    releaseExoPlayer()
                    releaseGifPlayer()
                    clearStaticBitmapState()
                    currentVideoPathOrUrl = null
                    renderer.setSolidColor(slot.argbColor)
                }

                is ScreenSlotConfig.Unset -> {
                    releaseExoPlayer()
                    releaseGifPlayer()
                    clearStaticBitmapState()
                    currentVideoPathOrUrl = null
                    renderer.setSolidColor(FALLBACK_BACKGROUND_COLOR)
                }

                is ScreenSlotConfig.StaticImageSlot -> {
                    releaseExoPlayer()
                    releaseGifPlayer()
                    currentVideoPathOrUrl = null
                    showStaticImage(slot.localPath)
                }

                is ScreenSlotConfig.FrozenFrameSlot -> {
                    releaseExoPlayer()
                    releaseGifPlayer()
                    currentVideoPathOrUrl = null
                    val thumbPath = itemsById[slot.wallpaperId]?.thumbnailPath
                    if (thumbPath != null) {
                        showStaticImage(thumbPath)
                    } else {
                        clearStaticBitmapState()
                        renderer.setSolidColor(FALLBACK_BACKGROUND_COLOR)
                    }
                }

                is ScreenSlotConfig.VideoSlot -> {
                    val item = itemsById[slot.wallpaperId]
                    if (item == null) {
                        releaseExoPlayer()
                        releaseGifPlayer()
                        clearStaticBitmapState()
                        renderer.setSolidColor(FALLBACK_BACKGROUND_COLOR)
                        return
                    }
                    when (item.mediaType) {
                        MediaType.STATIC_IMAGE -> {
                            releaseExoPlayer()
                            releaseGifPlayer()
                            currentVideoPathOrUrl = null
                            showStaticImage(item.localFilePath)
                        }

                        MediaType.ANIMATED_GIF -> {
                            releaseExoPlayer()
                            clearStaticBitmapState()
                            currentVideoPathOrUrl = null
                            showAnimatedGif(item.localFilePath)
                        }

                        MediaType.VIDEO_MP4,
                        MediaType.VIDEO_HLS,
                        -> {
                            releaseGifPlayer()
                            clearStaticBitmapState()
                            showVideo(item, generation)
                        }
                    }
                }
            }
        }

        private fun showStaticImage(path: String) {
            val bitmap = WallpaperApplyHelper.decodeDownsampledBitmap(
                path = path,
                reqWidth = MAX_STATIC_BITMAP_DIM,
                reqHeight = MAX_STATIC_BITMAP_DIM,
            )
            if (bitmap == null) {
                clearStaticBitmapState()
                renderer.setSolidColor(FALLBACK_BACKGROUND_COLOR)
                return
            }
            hasStaticBitmap = true
            renderer.setScaleMode(currentConfig.playbackSettings.scaleMode)
            renderer.setBitmap(bitmap)
            // WallpaperGlRenderer copies the bitmap synchronously before returning,
            // so recycling here cannot race with the GL thread.
            bitmap.recycle()
        }

        private fun showAnimatedGif(path: String) {
            releaseGifPlayer()
            val file = File(path)
            if (!file.exists()) {
                renderer.setSolidColor(FALLBACK_BACKGROUND_COLOR)
                return
            }
            val speed = currentConfig.playbackSettings.clampedSpeed()
            val player = GifFramePlayer(
                gifFile = file,
                initialSpeed = speed,
                onFrame = { bitmap ->
                    renderer.setScaleMode(currentConfig.playbackSettings.scaleMode)
                    renderer.setBitmap(bitmap)
                },
            )
            gifPlayer = player
            if (!shouldPause()) {
                player.start()
            }
        }

        private fun showVideo(item: WallpaperItem, generation: Long) {
            val targetPathOrUrl = if (item.mediaType == MediaType.VIDEO_HLS) {
                val localFile = File(item.localFilePath)
                if (localFile.exists() && item.localFilePath.endsWith(".m3u8", ignoreCase = true)) {
                    Uri.fromFile(localFile).toString()
                } else {
                    item.resolvedMediaUrl
                }
            } else {
                Uri.fromFile(File(item.localFilePath)).toString()
            }

            if (item.width > 0 && item.height > 0) {
                renderer.setMediaDimensions(item.width, item.height)
            }
            renderer.setScaleMode(currentConfig.playbackSettings.scaleMode)

            renderer.setVideoMode { surface ->
                mainHandler.post {
                    if (generation != renderGeneration || !isSurfaceActive) {
                        return@post
                    }
                    val expectedSlot = currentSlot
                    if (expectedSlot !is ScreenSlotConfig.VideoSlot || expectedSlot.wallpaperId != item.id) {
                        return@post
                    }
                    currentVideoSurface = surface
                    if (surface == null) {
                        return@post
                    }
                    prepareExoPlayer(item, targetPathOrUrl, surface)
                }
            }
        }

        private fun prepareExoPlayer(
            item: WallpaperItem,
            targetUriString: String,
            surface: Surface,
        ) {
            val player = ensureExoPlayer()
            player.setVideoSurface(surface)

            if (currentVideoPathOrUrl != targetUriString) {
                currentVideoPathOrUrl = targetUriString
                val mediaItem = MediaItem.fromUri(Uri.parse(targetUriString))
                if (item.mediaType == MediaType.VIDEO_HLS) {
                    val cacheFactory = appGraph?.hlsCacheProvider?.createReadOnlyCacheDataSourceFactory()
                    if (cacheFactory != null) {
                        val hlsSource = HlsMediaSource.Factory(cacheFactory)
                            .createMediaSource(mediaItem)
                        player.setMediaSource(hlsSource)
                    } else {
                        player.setMediaItem(mediaItem)
                    }
                } else {
                    player.setMediaItem(mediaItem)
                }
                player.prepare()
            }

            applyPlaybackSettingsToPlayers(currentConfig.playbackSettings)
            applyPlaybackState()
        }

        private fun ensureExoPlayer(): ExoPlayer {
            exoPlayer?.let { return it }

            val audioAttributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()

            return ExoPlayer.Builder(applicationContext)
                .setLooper(Looper.getMainLooper())
                .build()
                .apply {
                    setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
                    repeatMode = Player.REPEAT_MODE_ONE
                    volume = if (currentConfig.playbackSettings.isMuted) 0f else 1f
                    setPlaybackSpeed(currentConfig.playbackSettings.clampedSpeed())
                    addListener(object : Player.Listener {
                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            if (videoSize.width > 0 && videoSize.height > 0) {
                                renderer.setMediaDimensions(videoSize.width, videoSize.height)
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            (application as? PinFlowApplication)?.diagnosticsLogStore?.log(
                                level = "ERROR",
                                tag = "WallpaperPlayer",
                                message = "ExoPlayer error (${error.errorCodeName}): ${error.message}",
                                throwable = error,
                            )
                        }
                    })
                    exoPlayer = this
                }
        }

        private fun applyPlaybackSettingsToPlayers(settings: PlaybackSettings) {
            val clampedSpeed = settings.clampedSpeed()
            exoPlayer?.let { player ->
                player.volume = if (settings.isMuted) 0f else 1f
                player.setPlaybackSpeed(clampedSpeed)
            }
            gifPlayer?.setSpeed(clampedSpeed)
        }

        private fun shouldPause(): Boolean = SlotResolver.shouldPausePlayback(
            isVisible = isVisible,
            isPowerSaveMode = isPowerSaveMode,
            pauseOnPowerSave = currentConfig.playbackSettings.pauseOnPowerSave,
            isPausedByDoubleTap = isPausedByDoubleTap,
        )

        private fun applyPlaybackState() {
            val paused = shouldPause()
            exoPlayer?.playWhenReady = !paused
            if (paused) {
                gifPlayer?.pause()
            } else {
                gifPlayer?.start()
            }
        }

        private fun releaseExoPlayer() {
            exoPlayer?.let { player ->
                try {
                    player.playWhenReady = false
                    player.stop()
                    player.clearVideoSurface()
                    player.release()
                } catch (t: Throwable) {
                    (application as? PinFlowApplication)?.diagnosticsLogStore?.log(
                        level = "WARN",
                        tag = "WallpaperPlayer",
                        message = "Failed to release ExoPlayer: ${t.javaClass.simpleName}: ${t.message}",
                    )
                }
            }
            exoPlayer = null
        }

        private fun releaseGifPlayer() {
            gifPlayer?.release()
            gifPlayer = null
        }

        private fun clearStaticBitmapState() {
            hasStaticBitmap = false
        }
    }

    companion object {
        private const val FALLBACK_BACKGROUND_COLOR = 0xFF0E0E14L
        private const val MAX_STATIC_BITMAP_DIM = 2048
    }
}
