package com.alejobarrios.pinflow.data.download

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.offline.HlsDownloader
import com.alejobarrios.pinflow.domain.contract.HlsCacheProvider
import com.alejobarrios.pinflow.domain.contract.MediaDownloader
import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.DownloadState
import com.alejobarrios.pinflow.domain.model.ExtractedMedia
import com.alejobarrios.pinflow.domain.model.MediaSource
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@androidx.annotation.OptIn(UnstableApi::class)
class MediaDownloadManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val libraryRepository: WallpaperLibraryDataSource,
    private val hlsCacheProvider: HlsCacheProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : MediaDownloader {

    private val wallpapersDir: File
        get() = File(context.filesDir, WALLPAPERS_DIR_NAME).apply { mkdirs() }

    private val staticBgDir: File
        get() = File(context.filesDir, STATIC_BACKGROUNDS_DIR_NAME).apply { mkdirs() }

    override fun download(media: ExtractedMedia): Flow<DownloadState> = channelFlow {
        val id = UUID.randomUUID().toString()
        send(DownloadState.Progress(bytesDownloaded = 0L, totalBytes = -1L, fraction = null))

        if (media.mediaType == MediaType.VIDEO_HLS) {
            downloadHls(id, media) { state -> trySend(state) }
                .onSuccess { item -> send(DownloadState.Completed(item)) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    send(DownloadState.Failed(error.message ?: "HLS download failed", error))
                }
            return@channelFlow
        }

        val ext = inferExtension(media.resolvedMediaUrl, media.mediaType)
        val tmpFile = File(wallpapersDir, "$id.$ext.tmp")
        val finalFile = File(wallpapersDir, "$id.$ext")

        val request = Request.Builder()
            .url(media.resolvedMediaUrl)
            .header("User-Agent", DEFAULT_USER_AGENT)
            .build()

        val call = okHttpClient.newCall(request)
        val cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                call.cancel()
            }
        }
        var finalFileCreated = false
        var thumbPathCreated: String? = null
        var upsertSucceeded = false
        try {
            var bytesDownloaded = 0L
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    send(
                        DownloadState.Failed(
                            reason = "HTTP ${response.code}",
                            throwable = IOException("HTTP ${response.code}"),
                        ),
                    )
                    return@channelFlow
                }

                val body = response.body
                    ?: run {
                        send(DownloadState.Failed("Empty response body"))
                        return@channelFlow
                    }

                val totalBytes = body.contentLength()
                var lastEmittedBytes = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            bytesDownloaded += read

                            if (bytesDownloaded - lastEmittedBytes >= PROGRESS_EMIT_INTERVAL_BYTES) {
                                lastEmittedBytes = bytesDownloaded
                                val fraction = if (totalBytes > 0L) {
                                    (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    null
                                }
                                send(DownloadState.Progress(bytesDownloaded, totalBytes, fraction))
                            }
                        }
                        output.flush()
                    }
                }

                if (bytesDownloaded <= 0L) {
                    tmpFile.delete()
                    send(DownloadState.Failed("Empty response body"))
                    return@channelFlow
                }

                val finalFraction = if (totalBytes > 0L) 1f else null
                send(DownloadState.Progress(bytesDownloaded, totalBytes, finalFraction))
            }

            if (finalFile.exists()) {
                finalFile.delete()
            }
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            finalFileCreated = true

            val thumbAndSize = generateThumbnailAndDimensions(id, finalFile, media.mediaType)
            thumbPathCreated = thumbAndSize.thumbnailPath
            val item = WallpaperItem(
                id = id,
                title = media.title,
                sourceUrl = media.sourceUrl,
                resolvedMediaUrl = media.resolvedMediaUrl,
                localFilePath = finalFile.absolutePath,
                thumbnailPath = thumbAndSize.thumbnailPath,
                mediaType = media.mediaType,
                source = media.source,
                width = if (thumbAndSize.width > 0) thumbAndSize.width else media.width,
                height = if (thumbAndSize.height > 0) thumbAndSize.height else media.height,
                fileSizeBytes = finalFile.length(),
                createdAtEpochMs = System.currentTimeMillis(),
            )

            libraryRepository.upsert(item)
            upsertSucceeded = true
            send(DownloadState.Completed(item))
        } catch (e: CancellationException) {
            call.cancel()
            tmpFile.delete()
            if (finalFileCreated && !upsertSucceeded) {
                finalFile.delete()
                thumbPathCreated?.let { File(it).delete() }
            }
            throw e
        } catch (e: Exception) {
            tmpFile.delete()
            if (finalFileCreated && !upsertSucceeded) {
                finalFile.delete()
                thumbPathCreated?.let { File(it).delete() }
            }
            send(DownloadState.Failed(e.message ?: "Download failed", e))
        } finally {
            cancelHandle?.dispose()
        }
    }.flowOn(ioDispatcher)

    private suspend fun downloadHls(
        id: String,
        media: ExtractedMedia,
        emitProgress: (DownloadState) -> Unit,
    ): Result<WallpaperItem> {
        val mediaItem = MediaItem.Builder()
            .setUri(media.resolvedMediaUrl)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()

        val downloader = HlsDownloader(
            mediaItem,
            hlsCacheProvider.createWriteableCacheDataSourceFactory(),
        )
        val cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching { downloader.cancel() }
            }
        }

        var lastBytes = 0L
        return try {
            downloader.download { contentLength, bytesDownloaded, percentDownloaded ->
                lastBytes = bytesDownloaded
                val fraction = if (percentDownloaded >= 0f) {
                    (percentDownloaded / 100f).coerceIn(0f, 1f)
                } else {
                    null
                }
                emitProgress(
                    DownloadState.Progress(
                        bytesDownloaded = bytesDownloaded,
                        totalBytes = contentLength,
                        fraction = fraction,
                    ),
                )
            }

            currentCoroutineContext().ensureActive()

            val item = WallpaperItem(
                id = id,
                title = media.title,
                sourceUrl = media.sourceUrl,
                resolvedMediaUrl = media.resolvedMediaUrl,
                localFilePath = media.resolvedMediaUrl,
                thumbnailPath = null,
                mediaType = MediaType.VIDEO_HLS,
                source = media.source,
                width = media.width,
                height = media.height,
                fileSizeBytes = lastBytes.coerceAtLeast(0L),
                createdAtEpochMs = System.currentTimeMillis(),
            )

            libraryRepository.upsert(item)
            Result.success(item)
        } catch (e: CancellationException) {
            runCatching { downloader.cancel() }
            hlsCacheProvider.removeCachedUrl(media.resolvedMediaUrl)
            throw e
        } catch (e: Exception) {
            runCatching { downloader.cancel() }
            hlsCacheProvider.removeCachedUrl(media.resolvedMediaUrl)
            Result.failure(e)
        } finally {
            cancelHandle?.dispose()
        }
    }

    override suspend fun importLocalUri(
        uriString: String,
        displayNameHint: String?,
    ): Result<WallpaperItem> = withContext(ioDispatcher) {
        runCatching {
            val uri = Uri.parse(uriString)
            val contentResolver = context.contentResolver
            val mimeType = runCatching { contentResolver.getType(uri) }.getOrNull()
            val displayName = resolveDisplayName(uri) ?: displayNameHint?.takeIf { it.isNotBlank() } ?: "Local Media"
            val mediaType = inferMediaType(mimeType, displayName, uriString)
            val ext = inferLocalExtension(mimeType, displayName, mediaType)

            val id = UUID.randomUUID().toString()
            val tmpFile = File(wallpapersDir, "$id.$ext.tmp")
            val finalFile = File(wallpapersDir, "$id.$ext")

            try {
                val inputStream = contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open input stream for URI: $uriString")
                inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        input.copyTo(output, BUFFER_SIZE)
                        output.flush()
                    }
                }

                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }
            } catch (e: Exception) {
                tmpFile.delete()
                throw e
            }

            val thumbAndSize = generateThumbnailAndDimensions(id, finalFile, mediaType)
            val title = displayName.substringBeforeLast('.').ifBlank { "Local Media" }

            val item = WallpaperItem(
                id = id,
                title = title,
                sourceUrl = uriString,
                resolvedMediaUrl = finalFile.absolutePath,
                localFilePath = finalFile.absolutePath,
                thumbnailPath = thumbAndSize.thumbnailPath,
                mediaType = mediaType,
                source = MediaSource.LOCAL_FILE,
                width = thumbAndSize.width,
                height = thumbAndSize.height,
                fileSizeBytes = finalFile.length(),
                createdAtEpochMs = System.currentTimeMillis(),
            )

            libraryRepository.upsert(item)
            item
        }
    }

    override suspend fun copyStaticBackgroundImage(uriString: String): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val uri = Uri.parse(uriString)
            val contentResolver = context.contentResolver
            val mimeType = runCatching { contentResolver.getType(uri) }.getOrNull()
            val displayName = resolveDisplayName(uri)
            val ext = inferLocalExtension(mimeType, displayName, MediaType.STATIC_IMAGE)

            val id = UUID.randomUUID().toString()
            val tmpFile = File(staticBgDir, "$id.$ext.tmp")
            val finalFile = File(staticBgDir, "$id.$ext")

            try {
                val inputStream = contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open input stream for URI: $uriString")
                inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        input.copyTo(output, BUFFER_SIZE)
                        output.flush()
                    }
                }

                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }
            } catch (e: Exception) {
                tmpFile.delete()
                throw e
            }

            finalFile.absolutePath
        }
    }

    private data class ThumbnailResult(
        val thumbnailPath: String?,
        val width: Int,
        val height: Int,
    )

    private fun generateThumbnailAndDimensions(
        id: String,
        mediaFile: File,
        mediaType: MediaType,
    ): ThumbnailResult {
        val thumbFile = File(wallpapersDir, "${id}_thumb.jpg")
        return when (mediaType) {
            MediaType.VIDEO_MP4 -> extractVideoThumbnail(mediaFile, thumbFile)
            MediaType.ANIMATED_GIF, MediaType.STATIC_IMAGE -> extractImageThumbnail(mediaFile, thumbFile)
            MediaType.VIDEO_HLS -> ThumbnailResult(null, 0, 0)
        }
    }

    private fun extractVideoThumbnail(videoFile: File, thumbFile: File): ThumbnailResult {
        var retriever: MediaMetadataRetriever? = null
        return try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(videoFile.absolutePath)

            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)

            val savedPath = if (frame != null) {
                val scaled = scaleDownBitmap(frame, MAX_THUMB_SIZE_PX)
                FileOutputStream(thumbFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, THUMB_JPEG_QUALITY, out)
                }
                if (scaled !== frame) scaled.recycle()
                frame.recycle()
                thumbFile.absolutePath
            } else {
                null
            }
            ThumbnailResult(savedPath, width, height)
        } catch (_: Throwable) {
            thumbFile.delete()
            ThumbnailResult(null, 0, 0)
        } finally {
            runCatching { retriever?.release() }
        }
    }

    private fun extractImageThumbnail(imageFile: File, thumbFile: File): ThumbnailResult {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(imageFile.absolutePath, bounds)
            val width = bounds.outWidth.coerceAtLeast(0)
            val height = bounds.outHeight.coerceAtLeast(0)

            val sampleSize = calculateInSampleSize(width, height, MAX_THUMB_SIZE_PX)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeFile(imageFile.absolutePath, decodeOpts)
                ?: return ThumbnailResult(null, width, height)

            val scaled = scaleDownBitmap(bitmap, MAX_THUMB_SIZE_PX)
            FileOutputStream(thumbFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, THUMB_JPEG_QUALITY, out)
            }
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()

            ThumbnailResult(thumbFile.absolutePath, width, height)
        } catch (_: Throwable) {
            thumbFile.delete()
            ThumbnailResult(null, 0, 0)
        }
    }

    private fun scaleDownBitmap(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDimension && h <= maxDimension) return bitmap
        val ratio = minOf(maxDimension.toFloat() / w.toFloat(), maxDimension.toFloat() / h.toFloat())
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var inSampleSize = 1
        if (width > maxDimension || height > maxDimension) {
            var halfWidth = width / 2
            var halfHeight = height / 2
            while (halfWidth / inSampleSize >= maxDimension || halfHeight / inSampleSize >= maxDimension) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun inferExtension(url: String, mediaType: MediaType): String {
        val path = url.toHttpUrlOrNull()?.encodedPath?.lowercase()
            ?: url.substringBefore('?').substringBefore('#').lowercase()
        val fromPath = path.substringAfterLast('/', "").substringAfterLast('.', "")
        if (fromPath in KNOWN_EXTENSIONS) return fromPath
        return defaultExtension(mediaType)
    }

    private fun inferLocalExtension(mimeType: String?, displayName: String?, mediaType: MediaType): String {
        val fromMime = mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?.lowercase()
            ?.takeIf { it in KNOWN_EXTENSIONS }
        if (fromMime != null) return fromMime

        val fromName = displayName?.substringAfterLast('.', "")?.lowercase()
            ?.takeIf { it in KNOWN_EXTENSIONS }
        if (fromName != null) return fromName

        return defaultExtension(mediaType)
    }

    private fun inferMediaType(mimeType: String?, displayName: String?, uriString: String): MediaType {
        val lowerMime = mimeType?.lowercase().orEmpty()
        when {
            lowerMime == "image/gif" -> return MediaType.ANIMATED_GIF
            lowerMime == "application/vnd.apple.mpegurl" || lowerMime == "application/x-mpegurl" ->
                return MediaType.VIDEO_HLS
            lowerMime.startsWith("video/") -> return MediaType.VIDEO_MP4
            lowerMime.startsWith("image/") -> return MediaType.STATIC_IMAGE
        }

        val hint = (displayName ?: uriString).substringBefore('?').substringBefore('#').lowercase()
        return when {
            hint.endsWith(".gif") -> MediaType.ANIMATED_GIF
            hint.endsWith(".m3u8") -> MediaType.VIDEO_HLS
            hint.endsWith(".mp4") || hint.endsWith(".webm") || hint.endsWith(".mov") -> MediaType.VIDEO_MP4
            hint.endsWith(".jpg") || hint.endsWith(".jpeg") || hint.endsWith(".png") || hint.endsWith(".webp") ->
                MediaType.STATIC_IMAGE
            else -> MediaType.VIDEO_MP4
        }
    }

    private fun defaultExtension(mediaType: MediaType): String = when (mediaType) {
        MediaType.VIDEO_MP4 -> "mp4"
        MediaType.VIDEO_HLS -> "m3u8"
        MediaType.ANIMATED_GIF -> "gif"
        MediaType.STATIC_IMAGE -> "jpg"
    }

    companion object {
        const val WALLPAPERS_DIR_NAME = "wallpapers"
        const val STATIC_BACKGROUNDS_DIR_NAME = "static_backgrounds"
        private const val BUFFER_SIZE = 8 * 1024
        private const val PROGRESS_EMIT_INTERVAL_BYTES = 64 * 1024L
        private const val MAX_THUMB_SIZE_PX = 512
        private const val THUMB_JPEG_QUALITY = 82
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val KNOWN_EXTENSIONS = setOf("mp4", "webm", "mov", "m3u8", "gif", "jpg", "jpeg", "png", "webp")
    }
}
