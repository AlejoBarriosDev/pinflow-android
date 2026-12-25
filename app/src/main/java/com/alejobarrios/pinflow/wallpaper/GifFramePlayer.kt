package com.alejobarrios.pinflow.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import java.io.File
import kotlin.math.abs

/**
 * Software-bitmap animated GIF player suitable for uploading frames to [WallpaperGlRenderer].
 *
 * - On API 28+ at `1.0x` playback speed, uses [ImageDecoder] with [ImageDecoder.ALLOCATOR_SOFTWARE]
 *   and [AnimatedImageDrawable].
 * - On API 26–27 or when playback speed != `1.0x`, falls back to legacy [Movie] decoding with speed
 *   clamped to `[0.5f, 2.0f]`.
 * - Clamps `0 ms` GIF frame delays to [MIN_FRAME_DELAY_MS] to prevent runaway CPU spin.
 */
class GifFramePlayer(
    private val gifFile: File,
    initialSpeed: Float = 1.0f,
    private val onFrame: (Bitmap) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speed: Float = PlaybackSettings.clampSpeed(initialSpeed)
    private var isPlaying: Boolean = false
    private var isReleased: Boolean = false

    private var frameBitmap: Bitmap? = null
    private var frameCanvas: Canvas? = null

    // API 28+ path (used when speed == 1.0x)
    private var animatedDrawable: AnimatedImageDrawable? = null

    // Legacy Movie path (API 26–27 or variable playback speed)
    @Suppress("DEPRECATION")
    private var movie: Movie? = null
    private var movieDurationMs: Int = DEFAULT_DURATION_MS
    private var movieStartElapsedMs: Long = 0L
    private var pausedMoviePositionMs: Int = 0

    private val drawableCallback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            if (!isPlaying || isReleased) return
            renderAnimatedDrawableFrame()
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            if (isReleased) return
            val delay = (`when` - SystemClock.uptimeMillis()).coerceAtLeast(MIN_FRAME_DELAY_MS)
            mainHandler.postDelayed(what, delay)
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            mainHandler.removeCallbacks(what)
        }
    }

    private val movieTickRunnable = object : Runnable {
        override fun run() {
            if (!isPlaying || isReleased) return
            renderMovieFrame()
            val delayMs = clampFrameDelayMs(DEFAULT_FRAME_DELAY_MS)
            mainHandler.postDelayed(this, delayMs)
        }
    }

    fun start() {
        if (isReleased || !gifFile.exists()) return
        if (isPlaying) return
        isPlaying = true
        ensureActiveDecoder()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedDrawable != null && isUnitSpeed()) {
            animatedDrawable?.start()
            renderAnimatedDrawableFrame()
        } else {
            val now = SystemClock.uptimeMillis()
            val safeSpeed = PlaybackSettings.clampSpeed(speed)
            movieStartElapsedMs = now - (pausedMoviePositionMs / safeSpeed).toLong()
            renderMovieFrame()
            mainHandler.postDelayed(movieTickRunnable, clampFrameDelayMs(DEFAULT_FRAME_DELAY_MS))
        }
    }

    fun pause() {
        if (!isPlaying) return
        isPlaying = false
        mainHandler.removeCallbacks(movieTickRunnable)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            animatedDrawable?.stop()
        }
        if (movie != null && movieDurationMs > 0) {
            val elapsed = SystemClock.uptimeMillis() - movieStartElapsedMs
            pausedMoviePositionMs = ((elapsed * speed).toLong() % movieDurationMs).toInt()
                .coerceAtLeast(0)
        }
    }

    fun setSpeed(newSpeed: Float) {
        val clamped = PlaybackSettings.clampSpeed(newSpeed)
        if (abs(clamped - speed) < 0.001f) return
        val wasPlaying = isPlaying
        if (wasPlaying) {
            pause()
        }
        speed = clamped
        if (wasPlaying && !isReleased) {
            start()
        }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        isPlaying = false
        mainHandler.removeCallbacksAndMessages(null)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            animatedDrawable?.stop()
            animatedDrawable?.callback = null
            animatedDrawable = null
        }
        movie = null
        frameCanvas = null
        frameBitmap?.recycle()
        frameBitmap = null
    }

    private fun isUnitSpeed(): Boolean = abs(speed - 1.0f) < 0.01f

    private fun ensureActiveDecoder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isUnitSpeed()) {
            if (animatedDrawable == null) {
                loadAnimatedImageDrawable()
            }
            if (animatedDrawable != null) {
                return
            }
        }
        if (movie == null) {
            loadLegacyMovie()
        }
    }

    private fun loadAnimatedImageDrawable() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        try {
            val source = ImageDecoder.createSource(gifFile)
            val drawable = ImageDecoder.decodeDrawable(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            if (drawable is AnimatedImageDrawable) {
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                drawable.callback = drawableCallback
                val w = drawable.intrinsicWidth.coerceAtLeast(1)
                val h = drawable.intrinsicHeight.coerceAtLeast(1)
                drawable.setBounds(0, 0, w, h)
                ensureSoftwareBitmap(w, h)
                animatedDrawable = drawable
            }
        } catch (_: Throwable) {
            animatedDrawable = null
        }
    }

    @Suppress("DEPRECATION")
    private fun loadLegacyMovie() {
        try {
            val decoded = Movie.decodeFile(gifFile.absolutePath) ?: return
            val w = decoded.width().coerceAtLeast(1)
            val h = decoded.height().coerceAtLeast(1)
            ensureSoftwareBitmap(w, h)
            movieDurationMs = decoded.duration().takeIf { it > 0 } ?: DEFAULT_DURATION_MS
            movie = decoded
        } catch (_: Throwable) {
            movie = null
        }
    }

    private fun ensureSoftwareBitmap(width: Int, height: Int) {
        val current = frameBitmap
        if (current != null && !current.isRecycled && current.width == width && current.height == height) {
            return
        }
        current?.recycle()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        frameBitmap = bitmap
        frameCanvas = Canvas(bitmap)
    }

    private fun renderAnimatedDrawableFrame() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val drawable = animatedDrawable ?: return
        val bitmap = frameBitmap ?: return
        val canvas = frameCanvas ?: return
        if (bitmap.isRecycled) return

        canvas.drawColor(Color.BLACK)
        drawable.draw(canvas)
        onFrame(bitmap)
    }

    @Suppress("DEPRECATION")
    private fun renderMovieFrame() {
        val m = movie ?: return
        val bitmap = frameBitmap ?: return
        val canvas = frameCanvas ?: return
        if (bitmap.isRecycled) return

        val elapsed = (SystemClock.uptimeMillis() - movieStartElapsedMs).coerceAtLeast(0L)
        val duration = movieDurationMs.coerceAtLeast(1)
        val relTime = ((elapsed * speed).toLong() % duration).toInt()
        m.setTime(relTime)

        canvas.drawColor(Color.BLACK)
        m.draw(canvas, 0f, 0f)
        onFrame(bitmap)
    }

    companion object {
        const val MIN_FRAME_DELAY_MS: Long = 16L
        const val DEFAULT_FRAME_DELAY_MS: Long = 33L
        private const val DEFAULT_DURATION_MS: Int = 1000

        /**
         * Clamps `0 ms` or negative GIF frame delays to [MIN_FRAME_DELAY_MS].
         */
        fun clampFrameDelayMs(delayMs: Long): Long =
            if (delayMs <= 0L) MIN_FRAME_DELAY_MS else delayMs
    }
}
