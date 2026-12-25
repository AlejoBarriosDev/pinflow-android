package com.alejobarrios.pinflow.data.extractor

import com.alejobarrios.pinflow.domain.contract.MediaExtractor
import com.alejobarrios.pinflow.domain.model.ExtractedMedia
import com.alejobarrios.pinflow.domain.model.ExtractionError
import com.alejobarrios.pinflow.domain.model.ExtractionResult
import com.alejobarrios.pinflow.domain.model.MediaSource
import com.alejobarrios.pinflow.domain.model.MediaType
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class MediaUrlExtractor(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : MediaExtractor {

    private val pinterestExtractor = PinterestExtractor(okHttpClient)
    private val genericWebExtractor = GenericWebExtractor(okHttpClient)

    override suspend fun extract(rawInput: String): ExtractionResult = withContext(ioDispatcher) {
        val sanitizedUrl = UrlSanitizer.sanitize(rawInput)
            ?: return@withContext ExtractionResult.Failure(ExtractionError.InvalidUrl)

        try {
            // 1. Direct media check by URL extension (ignoring query and fragment)
            detectMediaTypeByExtension(sanitizedUrl)?.let { mediaType ->
                return@withContext ExtractionResult.Success(
                    ExtractedMedia(
                        title = titleFromUrl(sanitizedUrl),
                        sourceUrl = sanitizedUrl,
                        resolvedMediaUrl = sanitizedUrl,
                        mediaType = mediaType,
                        source = MediaSource.DIRECT_URL,
                        thumbnailUrl = if (mediaType == MediaType.STATIC_IMAGE || mediaType == MediaType.ANIMATED_GIF) {
                            sanitizedUrl
                        } else {
                            null
                        },
                    ),
                )
            }

            // 2. Pinterest route (pin.it and *.pinterest.*)
            if (UrlSanitizer.isPinterestUrl(sanitizedUrl)) {
                return@withContext pinterestExtractor.extract(sanitizedUrl)
            }

            // 3. Probe headers via HEAD (with GET Range: bytes=0-0 fallback on 405/403/501)
            probeAndRoute(sanitizedUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ExtractionResult.Failure(ExtractionError.NetworkError(e.message))
        }
    }

    private fun probeAndRoute(url: String): ExtractionResult {
        val headRequest = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", DEFAULT_USER_AGENT)
            .build()

        val headResponse = okHttpClient.newCall(headRequest).execute()
        val response: Response = headResponse.use { res ->
            if (res.code == 405 || res.code == 403 || res.code == 501) {
                val rangeRequest = Request.Builder()
                    .url(url)
                    .get()
                    .header("Range", "bytes=0-0")
                    .header("User-Agent", DEFAULT_USER_AGENT)
                    .build()
                return@use okHttpClient.newCall(rangeRequest).execute()
            }
            return handleProbeResponse(res, url)
        }

        return response.use { res ->
            handleProbeResponse(res, url)
        }
    }

    private fun handleProbeResponse(response: Response, originalUrl: String): ExtractionResult {
        val code = response.code
        val finalUrl = response.request.url.toString()

        if (!response.isSuccessful && code != 206) {
            return ExtractionResult.Failure(ExtractionError.HttpError(code))
        }

        val contentType = response.header("Content-Type")
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()

        val directType = detectMediaTypeByContentType(contentType)
            ?: detectMediaTypeByExtension(finalUrl)

        if (directType != null) {
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = titleFromUrl(finalUrl),
                    sourceUrl = originalUrl,
                    resolvedMediaUrl = finalUrl,
                    mediaType = directType,
                    source = MediaSource.DIRECT_URL,
                    thumbnailUrl = if (directType == MediaType.STATIC_IMAGE || directType == MediaType.ANIMATED_GIF) {
                        finalUrl
                    } else {
                        null
                    },
                ),
            )
        }

        if (UrlSanitizer.isPinterestUrl(finalUrl)) {
            return pinterestExtractor.extract(finalUrl)
        }

        return genericWebExtractor.extract(url = finalUrl, originalSourceUrl = originalUrl)
    }

    private fun detectMediaTypeByExtension(url: String): MediaType? {
        val path = url.toHttpUrlOrNull()?.encodedPath?.lowercase()
            ?: url.substringBefore('?').substringBefore('#').lowercase()

        return when {
            path.endsWith(".mp4") || path.endsWith(".webm") -> MediaType.VIDEO_MP4
            path.endsWith(".m3u8") -> MediaType.VIDEO_HLS
            path.endsWith(".gif") -> MediaType.ANIMATED_GIF
            path.endsWith(".jpg") ||
                path.endsWith(".jpeg") ||
                path.endsWith(".png") ||
                path.endsWith(".webp") -> MediaType.STATIC_IMAGE
            else -> null
        }
    }

    private fun detectMediaTypeByContentType(contentType: String): MediaType? = when {
        contentType == "application/vnd.apple.mpegurl" ||
            contentType == "application/x-mpegurl" ||
            contentType == "audio/mpegurl" ||
            contentType == "audio/x-mpegurl" -> MediaType.VIDEO_HLS
        contentType == "image/gif" -> MediaType.ANIMATED_GIF
        contentType == "video/mp4" || contentType == "video/webm" -> MediaType.VIDEO_MP4
        contentType.startsWith("video/") -> MediaType.VIDEO_MP4
        contentType.startsWith("image/") -> MediaType.STATIC_IMAGE
        else -> null
    }

    private fun titleFromUrl(url: String): String {
        val segment = url.toHttpUrlOrNull()?.pathSegments?.lastOrNull { it.isNotBlank() }
        val withoutExt = segment?.substringBeforeLast('.')?.replace(Regex("""[_-]+"""), " ")?.trim()
        return withoutExt?.takeIf { it.isNotBlank() }?.take(120) ?: "Direct Wallpaper"
    }

    companion object {
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
