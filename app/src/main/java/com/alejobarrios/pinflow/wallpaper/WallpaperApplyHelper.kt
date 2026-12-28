package com.alejobarrios.pinflow.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityManager
import com.alejobarrios.pinflow.wallpaper.compat.PickerLaunchOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Helper for checking live wallpaper status, launching the system live wallpaper picker, and
 * applying static images directly via [WallpaperManager].
 */
object WallpaperApplyHelper {

    private const val DEFAULT_MAX_BITMAP_DIM = 2048

    /**
     * Returns true when [PinFlowWallpaperService] is currently the active system live wallpaper.
     */
    fun isPinFlowLiveWallpaperActive(context: Context): Boolean {
        val manager = WallpaperManager.getInstance(context) ?: return false
        val info = manager.wallpaperInfo ?: return false
        return info.packageName == context.packageName &&
            info.serviceName == PinFlowWallpaperService::class.java.name
    }

    /**
     * Builds the intent to preview/apply PinFlow in the system live wallpaper picker, falling back
     * to [WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER] if the direct preview intent cannot be
     * resolved on the device.
     */
    fun buildLiveWallpaperIntent(context: Context): Intent {
        val directIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(context, PinFlowWallpaperService::class.java),
            )
        }
        val packageManager = context.packageManager
        return if (packageManager != null && directIntent.resolveActivity(packageManager) != null) {
            directIntent
        } else {
            Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
        }
    }

    /**
     * Safely launches the system live wallpaper picker via [LiveWallpaperCompatibilityManager]
     * and returns the detailed [PickerLaunchOutcome] so callers can distinguish direct live
     * pickers from static fallback choosers or policy blockers.
     */
    fun launchLiveWallpaperPickerDetailed(
        context: Context,
        compatibilityManager: LiveWallpaperCompatibilityManager =
            LiveWallpaperCompatibilityManager(context.applicationContext),
    ): PickerLaunchOutcome = compatibilityManager.launchLiveWallpaperPicker(
        context = context,
        serviceClass = PinFlowWallpaperService::class.java,
    )

    /**
     * Backward-compatible boolean wrapper returning true only when a live wallpaper picker
     * launched successfully (excluding static fallback choosers).
     */
    fun launchLiveWallpaperPicker(
        context: Context,
        compatibilityManager: LiveWallpaperCompatibilityManager =
            LiveWallpaperCompatibilityManager(context.applicationContext),
    ): Boolean = launchLiveWallpaperPickerDetailed(context, compatibilityManager) is
        PickerLaunchOutcome.LaunchedLivePicker

    /**
     * Decodes [imagePath] with safe downsampling and applies it as a static wallpaper on
     * [Dispatchers.IO] using [targetFlags] (e.g., [WallpaperManager.FLAG_SYSTEM],
     * [WallpaperManager.FLAG_LOCK], or both OR-ed together).
     */
    suspend fun applyStaticImageWallpaper(
        context: Context,
        imagePath: String,
        targetFlags: Int,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val file = File(imagePath)
        if (!file.exists() || !file.canRead()) {
            return@withContext Result.failure(
                IllegalArgumentException("Image file does not exist or is unreadable: $imagePath"),
            )
        }

        val maxDim = computeTargetMaxDimension(context)
        var bitmap: Bitmap? = null
        try {
            bitmap = decodeDownsampledBitmap(file.absolutePath, maxDim, maxDim)
                ?: return@withContext Result.failure(
                    IllegalStateException("Failed to decode bitmap from $imagePath"),
                )

            val wallpaperManager = WallpaperManager.getInstance(context)
                ?: return@withContext Result.failure(
                    IllegalStateException("WallpaperManager is unavailable"),
                )

            wallpaperManager.setBitmap(bitmap, null, true, targetFlags)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            bitmap?.recycle()
        }
    }

    private fun computeTargetMaxDimension(context: Context): Int {
        val metrics = context.resources?.displayMetrics
        val maxDisplay = if (metrics != null) {
            maxOf(metrics.widthPixels, metrics.heightPixels)
        } else {
            0
        }
        return if (maxDisplay > 0) maxOf(maxDisplay, DEFAULT_MAX_BITMAP_DIM) else DEFAULT_MAX_BITMAP_DIM
    }

    internal fun decodeDownsampledBitmap(
        path: String,
        reqWidth: Int,
        reqHeight: Int,
    ): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(path, boundsOptions)
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return null
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(boundsOptions, reqWidth, reqHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, decodeOptions)
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int,
    ): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (
                halfHeight / inSampleSize >= reqHeight &&
                halfWidth / inSampleSize >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}
