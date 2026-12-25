package com.alejobarrios.pinflow.data.extractor

import com.alejobarrios.pinflow.domain.model.ExtractedMedia
import com.alejobarrios.pinflow.domain.model.ExtractionError
import com.alejobarrios.pinflow.domain.model.ExtractionResult
import com.alejobarrios.pinflow.domain.model.MediaSource
import com.alejobarrios.pinflow.domain.model.MediaType
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

class GenericWebExtractor(
    private val okHttpClient: OkHttpClient,
) {

    private data class HtmlMediaCandidate(
        val url: String,
        val mediaType: MediaType,
        val priority: Int,
    )

    fun extract(url: String, originalSourceUrl: String = url): ExtractionResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DEFAULT_USER_AGENT)
            .header("Accept", DEFAULT_ACCEPT)
            .header("Accept-Language", DEFAULT_ACCEPT_LANGUAGE)
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                if (!response.isSuccessful) {
                    return ExtractionResult.Failure(ExtractionError.HttpError(response.code))
                }

                val contentType = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
                if (contentType != null && !isHtmlOrTextContentType(contentType)) {
                    return ExtractionResult.Failure(ExtractionError.NoMediaFound)
                }

                val html = response.body?.readUtf8Capped(MAX_HTML_BYTES).orEmpty()
                if (html.isBlank()) {
                    return ExtractionResult.Failure(ExtractionError.NoMediaFound)
                }

                extractFromHtml(
                    html = html,
                    baseUrl = finalUrl,
                    sourceUrl = originalSourceUrl,
                )
            }
        } catch (e: IOException) {
            ExtractionResult.Failure(ExtractionError.NetworkError(e.message))
        }
    }

    internal fun extractFromHtml(
        html: String,
        baseUrl: String,
        sourceUrl: String = baseUrl,
    ): ExtractionResult {
        val doc = Jsoup.parse(html, baseUrl)
        val title = resolveTitle(doc, baseUrl)
        val thumbnailUrl = extractMetaImage(doc, baseUrl)

        // 1. Open Graph / Twitter video meta cascade
        val metaVideoUrls = listOf(
            doc.selectFirst("meta[property=og:video:secure_url]")?.attr("content"),
            doc.selectFirst("meta[name=og:video:secure_url]")?.attr("content"),
            doc.selectFirst("meta[property=og:video]")?.attr("content"),
            doc.selectFirst("meta[name=og:video]")?.attr("content"),
            doc.selectFirst("meta[name=twitter:player:stream]")?.attr("content"),
            doc.selectFirst("meta[property=twitter:player:stream]")?.attr("content"),
        )
        for (raw in metaVideoUrls) {
            val resolved = resolveUrl(raw, baseUrl) ?: continue
            if (isEmbedPageUrl(resolved)) continue
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = resolved,
                    mediaType = classifyVideoUrl(resolved),
                    source = MediaSource.WEB_PAGE,
                    thumbnailUrl = thumbnailUrl,
                ),
            )
        }

        // 2. JSON-LD VideoObject.contentUrl
        extractFromJsonLd(doc, baseUrl, sourceUrl, title, thumbnailUrl)?.let { return it }

        // 3. <video src> / <video><source src>
        extractFromVideoElements(doc, baseUrl)?.let { bestVideo ->
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = bestVideo.url,
                    mediaType = bestVideo.mediaType,
                    source = MediaSource.WEB_PAGE,
                    thumbnailUrl = thumbnailUrl,
                ),
            )
        }

        // 4. GIF fallback (<img src="*.gif">)
        extractGifImage(doc, baseUrl)?.let { gifUrl ->
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = gifUrl,
                    mediaType = MediaType.ANIMATED_GIF,
                    source = MediaSource.WEB_PAGE,
                    thumbnailUrl = gifUrl,
                ),
            )
        }

        // 5. Static image fallback (og:image / twitter:image)
        if (thumbnailUrl != null) {
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = thumbnailUrl,
                    mediaType = MediaType.STATIC_IMAGE,
                    source = MediaSource.WEB_PAGE,
                    thumbnailUrl = thumbnailUrl,
                ),
            )
        }

        return ExtractionResult.Failure(ExtractionError.NoMediaFound)
    }

    private fun extractFromJsonLd(
        doc: Document,
        baseUrl: String,
        sourceUrl: String,
        fallbackTitle: String,
        fallbackThumbnail: String?,
    ): ExtractionResult? {
        for (script in doc.select("script[type=application/ld+json]")) {
            val raw = script.data().ifBlank { script.html() }.trim()
            if (raw.isBlank()) continue
            val root = runCatching { jsonParser.parseToJsonElement(raw) }.getOrNull() ?: continue
            val videoObj = findVideoObject(root) ?: continue
            val contentUrl = resolveUrl(videoObj["contentUrl"]?.asNonBlankString(), baseUrl) ?: continue
            val title = videoObj["name"]?.asNonBlankString()
                ?: videoObj["headline"]?.asNonBlankString()
                ?: fallbackTitle
            val thumb = resolveUrl(extractThumbnailUrl(videoObj["thumbnailUrl"]), baseUrl)
                ?: fallbackThumbnail

            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title.replace(Regex("""\s+"""), " ").trim().take(120),
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = contentUrl,
                    mediaType = classifyVideoUrl(contentUrl),
                    source = MediaSource.WEB_PAGE,
                    thumbnailUrl = thumb,
                ),
            )
        }
        return null
    }

    private fun findVideoObject(element: JsonElement): JsonObject? = when (element) {
        is JsonObject -> {
            val typeElement = element["@type"]
            val isVideo = when (typeElement) {
                is JsonPrimitive -> typeElement.contentOrNull.equals("VideoObject", ignoreCase = true)
                is JsonArray -> typeElement.any {
                    (it as? JsonPrimitive)?.contentOrNull.equals("VideoObject", ignoreCase = true)
                }
                else -> false
            }
            if (isVideo && element["contentUrl"]?.asNonBlankString() != null) {
                element
            } else {
                element["@graph"]?.let { findVideoObject(it) }
            }
        }
        is JsonArray -> element.firstNotNullOfOrNull { findVideoObject(it) }
        else -> null
    }

    private fun extractFromVideoElements(doc: Document, baseUrl: String): HtmlMediaCandidate? {
        val candidates = mutableListOf<HtmlMediaCandidate>()

        for (video in doc.select("video")) {
            val directSrc = resolveUrl(video.attr("src"), baseUrl)
            if (directSrc != null) {
                candidates += scoreVideoCandidate(directSrc, video.attr("type"))
            }
            for (source in video.select("source")) {
                val src = resolveUrl(source.attr("src"), baseUrl) ?: continue
                candidates += scoreVideoCandidate(src, source.attr("type"))
            }
        }

        return candidates.maxByOrNull { it.priority }
    }

    private fun scoreVideoCandidate(url: String, mimeAttr: String): HtmlMediaCandidate {
        val lowerMime = mimeAttr.lowercase().substringBefore(';').trim()
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            lowerMime == "video/mp4" || path.endsWith(".mp4") ->
                HtmlMediaCandidate(url, MediaType.VIDEO_MP4, 100)
            lowerMime == "video/webm" || path.endsWith(".webm") ->
                HtmlMediaCandidate(url, MediaType.VIDEO_MP4, 80)
            lowerMime == "application/vnd.apple.mpegurl" ||
                lowerMime == "application/x-mpegurl" ||
                path.endsWith(".m3u8") ->
                HtmlMediaCandidate(url, MediaType.VIDEO_HLS, 60)
            else ->
                HtmlMediaCandidate(url, MediaType.VIDEO_MP4, 40)
        }
    }

    private fun extractGifImage(doc: Document, baseUrl: String): String? {
        for (img in doc.select("img")) {
            val raw = img.attr("src").ifBlank { img.attr("data-src") }
            val resolved = resolveUrl(raw, baseUrl) ?: continue
            val path = resolved.substringBefore('?').substringBefore('#').lowercase()
            if (path.endsWith(".gif")) {
                return resolved
            }
        }
        return null
    }

    private fun extractMetaImage(doc: Document, baseUrl: String): String? {
        val raw = doc.selectFirst("meta[property=og:image]")?.attr("content")
            ?: doc.selectFirst("meta[name=og:image]")?.attr("content")
            ?: doc.selectFirst("meta[name=twitter:image]")?.attr("content")
            ?: doc.selectFirst("meta[property=twitter:image]")?.attr("content")
        return resolveUrl(raw, baseUrl)
    }

    private fun resolveTitle(doc: Document, baseUrl: String): String {
        val raw = doc.selectFirst("meta[property=og:title]")?.attr("content")
            ?: doc.selectFirst("meta[name=twitter:title]")?.attr("content")
            ?: doc.title()
        val cleaned = raw?.replace(Regex("""\s+"""), " ")?.trim()?.takeIf { it.isNotBlank() }
        return cleaned?.take(120) ?: baseUrl.toHttpUrlOrNull()?.host ?: "Web Wallpaper"
    }

    private fun extractThumbnailUrl(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> element.contentOrNull
        is JsonArray -> element.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull }
        else -> null
    }

    private fun resolveUrl(raw: String?, baseUrl: String): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val base = baseUrl.toHttpUrlOrNull() ?: return trimmed.takeIf { isHttpUrl(it) }
        val resolved = base.resolve(trimmed) ?: return null
        return resolved.toString().takeIf { isHttpUrl(it) }
    }

    private fun classifyVideoUrl(url: String): MediaType {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return if (path.endsWith(".m3u8")) MediaType.VIDEO_HLS else MediaType.VIDEO_MP4
    }

    private fun isHttpUrl(url: String): Boolean {
        val scheme = url.toHttpUrlOrNull()?.scheme?.lowercase()
        return scheme == "http" || scheme == "https"
    }

    private fun isEmbedPageUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".html") ||
            path.endsWith(".htm") ||
            path.endsWith(".php") ||
            path.endsWith(".aspx") ||
            path.endsWith(".jsp")
    }

    private fun JsonElement.asNonBlankString(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }

    companion object {
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val DEFAULT_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        private const val DEFAULT_ACCEPT_LANGUAGE = "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7"

        private val jsonParser = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}

internal const val MAX_HTML_BYTES: Long = 5L * 1024L * 1024L

internal fun isHtmlOrTextContentType(contentType: String): Boolean =
    contentType.startsWith("text/") ||
        contentType == "application/xhtml+xml" ||
        contentType == "application/xml" ||
        contentType.endsWith("+xml")

internal fun okhttp3.ResponseBody.readUtf8Capped(maxBytes: Long = MAX_HTML_BYTES): String {
    val source = source()
    val buffer = okio.Buffer()
    var remaining = maxBytes
    while (remaining > 0L) {
        val read = source.read(buffer, minOf(remaining, 8192L))
        if (read == -1L) break
        remaining -= read
    }
    return buffer.readUtf8()
}
