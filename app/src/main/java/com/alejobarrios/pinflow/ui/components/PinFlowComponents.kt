package com.alejobarrios.pinflow.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.domain.model.ExtractionError
import com.alejobarrios.pinflow.domain.model.MediaSource
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import java.io.File
import java.util.Locale

fun ExtractionError.toLocalizedMessage(context: Context): String = when (this) {
    ExtractionError.InvalidUrl -> context.getString(R.string.error_invalid_url)
    ExtractionError.PrivateOrUnavailable -> context.getString(R.string.error_private_or_unavailable)
    ExtractionError.NoMediaFound -> context.getString(R.string.error_no_media_found)
    is ExtractionError.HttpError -> context.getString(R.string.error_http_code, code)
    is ExtractionError.NetworkError -> {
        if (message.isNullOrBlank()) {
            context.getString(R.string.error_network)
        } else {
            context.getString(R.string.error_network_detail, message)
        }
    }
}

@Composable
fun extractionErrorMessage(error: ExtractionError): String {
    val context = LocalContext.current
    return error.toLocalizedMessage(context)
}

fun mediaTypeBadgeRes(mediaType: MediaType): Int = when (mediaType) {
    MediaType.VIDEO_MP4 -> R.string.library_badge_mp4
    MediaType.VIDEO_HLS -> R.string.library_badge_hls
    MediaType.ANIMATED_GIF -> R.string.library_badge_gif
    MediaType.STATIC_IMAGE -> R.string.library_badge_img
}

fun mediaSourceLabelRes(source: MediaSource): Int = when (source) {
    MediaSource.PINTEREST -> R.string.library_source_pinterest
    MediaSource.WEB_PAGE -> R.string.library_source_web
    MediaSource.DIRECT_URL -> R.string.library_source_direct
    MediaSource.LOCAL_FILE -> R.string.library_source_local
}

fun formatBytesToMb(context: Context, bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
    return context.getString(R.string.size_mb_format, mb)
}

fun formatSpeedLabel(speed: Float): String {
    val formatted = if (speed == speed.toInt().toFloat()) {
        String.format(Locale.US, "%.1f", speed)
    } else {
        speed.toString().trimEnd('0').trimEnd('.')
    }
    return "${formatted}x"
}

@Composable
fun MediaBadgePill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Black.copy(alpha = 0.68f),
    contentColor: Color = Color.White,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun ActiveSlotPill(
    isHome: Boolean,
    isLock: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!isHome && !isLock) return

    val label = when {
        isHome && isLock -> stringResource(R.string.library_active_both)
        isHome -> stringResource(R.string.library_active_home)
        else -> stringResource(R.string.library_active_lock)
    }

    val icon = when {
        isHome -> Icons.Rounded.Home
        else -> Icons.Rounded.Lock
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
fun WallpaperThumbnail(
    item: WallpaperItem,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val thumbFile = item.thumbnailPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
    val localFile = File(item.localFilePath).takeIf { it.exists() && it.length() > 0L }
    val model: Any? = when {
        thumbFile != null -> thumbFile
        item.mediaType == MediaType.STATIC_IMAGE && localFile != null -> localFile
        item.mediaType == MediaType.ANIMATED_GIF && localFile != null -> localFile
        else -> null
    }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                    MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (model != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(true)
                    .build(),
                contentDescription = stringResource(R.string.cd_wallpaper_thumbnail),
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val icon = when (item.mediaType) {
                MediaType.VIDEO_HLS -> Icons.Rounded.LiveTv
                MediaType.ANIMATED_GIF -> Icons.Rounded.GifBox
                MediaType.STATIC_IMAGE -> Icons.Rounded.Image
                MediaType.VIDEO_MP4 -> Icons.Rounded.VideoLibrary
            }
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.cd_wallpaper_thumbnail),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

@Composable
fun slotSummaryLabel(
    slot: ScreenSlotConfig,
    items: List<WallpaperItem>,
): String = when (slot) {
    is ScreenSlotConfig.VideoSlot -> {
        val item = items.firstOrNull { it.id == slot.wallpaperId }
        when (item?.mediaType) {
            MediaType.ANIMATED_GIF -> stringResource(R.string.home_active_slot_gif)
            MediaType.STATIC_IMAGE -> stringResource(R.string.home_active_slot_image)
            else -> stringResource(R.string.home_active_slot_video)
        }
    }
    is ScreenSlotConfig.StaticImageSlot -> stringResource(R.string.home_active_slot_image)
    is ScreenSlotConfig.FrozenFrameSlot -> stringResource(R.string.home_active_slot_frozen)
    is ScreenSlotConfig.SolidColorSlot -> stringResource(R.string.home_active_slot_solid)
    ScreenSlotConfig.Unset -> stringResource(R.string.home_active_slot_empty)
}
