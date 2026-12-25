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
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

class PinterestExtractor(
    private val okHttpClient: OkHttpClient,
) {

    private data class VideoCandidate(
        val url: String,
        val mediaType: MediaType,
        val priority: Int,
        val width: Int = 0,
        val height: Int = 0,
    )

    private data class ImageCandidate(
        val url: String,
        val width: Int = 0,
        val height: Int = 0,
    )

    fun extract(url: String): ExtractionResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DEFAULT_USER_AGENT)
            .header("Accept", DEFAULT_ACCEPT)
            .header("Accept-Language", DEFAULT_ACCEPT_LANGUAGE)
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                val code = response.code

                if (code == 403 || code == 404 || code == 410) {
                    return ExtractionResult.Failure(ExtractionError.PrivateOrUnavailable)
                }
                if (!response.isSuccessful) {
                    return ExtractionResult.Failure(ExtractionError.HttpError(code))
                }
                if (isLoginRedirect(finalUrl)) {
                    return ExtractionResult.Failure(ExtractionError.PrivateOrUnavailable)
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
                    finalUrl = finalUrl,
                    sourceUrl = url,
                )
            }
        } catch (e: IOException) {
            ExtractionResult.Failure(ExtractionError.NetworkError(e.message))
        }
    }

    internal fun extractFromHtml(
        html: String,
        finalUrl: String,
        sourceUrl: String = finalUrl,
    ): ExtractionResult {
        val doc = Jsoup.parse(html, finalUrl)

        val jsonCandidates = mutableListOf<VideoCandidate>()
        val jsonTitles = mutableListOf<String>()
        var jsonOrigImage: ImageCandidate? = null

        // Layer 1: Embedded JSON (__PWS_INITIAL_PROPS__, __PWS_DATA__, data-relay-response, application/json)
        val embeddedScripts = doc.select(
            "script#__PWS_INITIAL_PROPS__, script#__PWS_DATA__, script[data-relay-response], script[type=application/json]",
        )
        for (script in embeddedScripts) {
            val rawJson = script.data().ifBlank { script.html() }.trim()
            if (rawJson.isBlank()) continue
            val root = runCatching { jsonParser.parseToJsonElement(rawJson) }.getOrNull() ?: continue
            val foundImage = traverseEmbeddedJson(root, jsonCandidates, jsonTitles)
            if (jsonOrigImage == null && foundImage != null) {
                jsonOrigImage = foundImage
            }
        }

        val fallbackThumbnail = extractMetaImage(doc, finalUrl) ?: jsonOrigImage?.url
        val title = resolveTitle(jsonTitles, doc)

        bestVideoCandidate(jsonCandidates)?.let { best ->
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = best.url,
                    mediaType = best.mediaType,
                    source = MediaSource.PINTEREST,
                    thumbnailUrl = fallbackThumbnail,
                    width = best.width,
                    height = best.height,
                ),
            )
        }

        // Layer 2: JSON-LD (VideoObject.contentUrl)
        extractFromJsonLd(doc, finalUrl, sourceUrl, title, fallbackThumbnail)?.let { return it }

        // Layer 3: Open Graph / Twitter Meta
        extractFromMetaTags(doc, finalUrl, sourceUrl, title, fallbackThumbnail)?.let { return it }

        // Layer 4: Regex scan on raw HTML (unescaping \/ and \u002F)
        extractFromRegexScan(html, sourceUrl, title, fallbackThumbnail)?.let { return it }

        // Static Image Fallback: images.orig.url from JSON, or og:image / twitter:image
        val staticImage = jsonOrigImage ?: extractMetaImage(doc, finalUrl)?.let { ImageCandidate(it) }
        if (staticImage != null) {
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = staticImage.url,
                    mediaType = MediaType.STATIC_IMAGE,
                    source = MediaSource.PINTEREST,
                    thumbnailUrl = staticImage.url,
                    width = staticImage.width,
                    height = staticImage.height,
                ),
            )
        }

        return ExtractionResult.Failure(ExtractionError.NoMediaFound)
    }

    private fun traverseEmbeddedJson(
        element: JsonElement,
        videoCandidates: MutableList<VideoCandidate>,
        titles: MutableList<String>,
    ): ImageCandidate? {
        var origImage: ImageCandidate? = null

        when (element) {
            is JsonObject -> {
                // Collect title candidates
                for (key in TITLE_KEYS) {
                    val str = element[key]?.asNonBlankString()
                    if (str != null) {
                        titles += str
                    }
                }

                // Check video_list
                val videoList = element["video_list"] as? JsonObject
                if (videoList != null) {
                    collectVideoListCandidates(videoList, videoCandidates)
                }

                // Check images.orig.url
                val imagesObj = element["images"] as? JsonObject
                val origObj = imagesObj?.get("orig") as? JsonObject
                val origUrl = origObj?.get("url")?.asNonBlankString()
                if (origImage == null && origUrl != null && isHttpUrl(origUrl)) {
                    origImage = ImageCandidate(
                        url = origUrl,
                        width = origObj["width"]?.asIntOrZero() ?: 0,
                        height = origObj["height"]?.asIntOrZero() ?: 0,
                    )
                }

                // Recurse into all children (covers story_pin_data, pages, blocks, nested props, etc.)
                for ((key, value) in element) {
                    if (key == "video_list") continue
                    val nestedImage = traverseEmbeddedJson(value, videoCandidates, titles)
                    if (origImage == null && nestedImage != null) {
                        origImage = nestedImage
                    }
                }
            }

            is JsonArray -> {
                for (item in element) {
                    val nestedImage = traverseEmbeddedJson(item, videoCandidates, titles)
                    if (origImage == null && nestedImage != null) {
                        origImage = nestedImage
                    }
                }
            }

            else -> Unit
        }

        return origImage
    }

    private fun collectVideoListCandidates(
        videoList: JsonObject,
        out: MutableList<VideoCandidate>,
    ) {
        for ((qualityKey, value) in videoList) {
            val obj = value as? JsonObject ?: continue
            val rawUrl = obj["url"]?.asNonBlankString() ?: continue
            if (!isHttpUrl(rawUrl)) continue

            val upperKey = qualityKey.uppercase()
            val isHls = rawUrl.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true) ||
                upperKey.contains("HLS")
            val mediaType = if (isHls) MediaType.VIDEO_HLS else MediaType.VIDEO_MP4
            val priority = qualityPriority(upperKey, isHls)
            val width = obj["width"]?.asIntOrZero() ?: 0
            val height = obj["height"]?.asIntOrZero() ?: 0

            out += VideoCandidate(
                url = rawUrl,
                mediaType = mediaType,
                priority = priority,
                width = width,
                height = height,
            )
        }
    }

    private fun qualityPriority(upperKey: String, isHls: Boolean): Int = when {
        !isHls && upperKey == "V_1080P" -> 1000
        !isHls && upperKey == "V_720P" -> 900
        !isHls && upperKey == "V_EXP7" -> 800
        !isHls && upperKey == "V_480P" -> 700
        !isHls -> 600
        upperKey == "V_HLSV4" -> 400
        upperKey == "V_HLSV3_MOBILE" -> 300
        else -> 200
    }

    private fun bestVideoCandidate(candidates: List<VideoCandidate>): VideoCandidate? {
        if (candidates.isEmpty()) return null
        return candidates.maxWithOrNull(
            compareBy<VideoCandidate> { it.mediaType == MediaType.VIDEO_MP4 }
                .thenBy { it.priority }
                .thenBy { it.width.toLong() * it.height.toLong() },
        )
    }

    private fun extractFromJsonLd(
        doc: Document,
        finalUrl: String,
        sourceUrl: String,
        fallbackTitle: String,
        fallbackThumbnail: String?,
    ): ExtractionResult? {
        val ldScripts = doc.select("script[type=application/ld+json]")
        for (script in ldScripts) {
            val raw = script.data().ifBlank { script.html() }.trim()
            if (raw.isBlank()) continue
            val root = runCatching { jsonParser.parseToJsonElement(raw) }.getOrNull() ?: continue
            val videoObject = findVideoObject(root) ?: continue
            val contentUrl = resolveUrl(videoObject["contentUrl"]?.asNonBlankString(), finalUrl) ?: continue
            val mediaType = classifyVideoUrl(contentUrl)
            val title = videoObject["name"]?.asNonBlankString()
                ?.cleanTitle()
                ?: videoObject["headline"]?.asNonBlankString()?.cleanTitle()
                ?: fallbackTitle
            val thumb = resolveUrl(extractThumbnailUrl(videoObject["thumbnailUrl"]), finalUrl)
                ?: fallbackThumbnail

            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = contentUrl,
                    mediaType = mediaType,
                    source = MediaSource.PINTEREST,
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
                val graph = element["@graph"]
                if (graph != null) findVideoObject(graph) else null
            }
        }
        is JsonArray -> element.firstNotNullOfOrNull { findVideoObject(it) }
        else -> null
    }

    private fun extractFromMetaTags(
        doc: Document,
        finalUrl: String,
        sourceUrl: String,
        title: String,
        fallbackThumbnail: String?,
    ): ExtractionResult? {
        val candidates = listOf(
            doc.selectFirst("meta[property=og:video:secure_url]")?.attr("content"),
            doc.selectFirst("meta[name=og:video:secure_url]")?.attr("content"),
            doc.selectFirst("meta[property=og:video]")?.attr("content"),
            doc.selectFirst("meta[name=og:video]")?.attr("content"),
            doc.selectFirst("meta[name=twitter:player:stream]")?.attr("content"),
            doc.selectFirst("meta[property=twitter:player:stream]")?.attr("content"),
        )
        for (raw in candidates) {
            val resolved = resolveUrl(raw, finalUrl) ?: continue
            return ExtractionResult.Success(
                ExtractedMedia(
                    title = title,
                    sourceUrl = sourceUrl,
                    resolvedMediaUrl = resolved,
                    mediaType = classifyVideoUrl(resolved),
                    source = MediaSource.PINTEREST,
                    thumbnailUrl = fallbackThumbnail,
                ),
            )
        }
        return null
    }

    private fun extractFromRegexScan(
        rawHtml: String,
        sourceUrl: String,
        title: String,
        fallbackThumbnail: String?,
    ): ExtractionResult? {
        val unescaped = rawHtml
            .replace("\\u002F", "/", ignoreCase = true)
            .replace("\\/", "/")
            .replace("\\u0026", "&", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)

        val matches = PINIMG_VIDEO_REGEX.findAll(unescaped)
            .map { it.value.trimEnd('\\', '"', '\'', ')', ']', ',', ';', '}') }
            .distinct()
            .toList()

        if (matches.isEmpty()) return null

        val bestUrl = matches.firstOrNull {
            it.substringBefore('?').substringBefore('#').endsWith(".mp4", ignoreCase = true)
        } ?: matches.first()

        return ExtractionResult.Success(
            ExtractedMedia(
                title = title,
                sourceUrl = sourceUrl,
                resolvedMediaUrl = bestUrl,
                mediaType = classifyVideoUrl(bestUrl),
                source = MediaSource.PINTEREST,
                thumbnailUrl = fallbackThumbnail,
            ),
        )
    }

    private fun extractMetaImage(doc: Document, baseUrl: String): String? {
        val raw = doc.selectFirst("meta[property=og:image]")?.attr("content")
            ?: doc.selectFirst("meta[name=og:image]")?.attr("content")
            ?: doc.selectFirst("meta[name=twitter:image]")?.attr("content")
            ?: doc.selectFirst("meta[property=twitter:image]")?.attr("content")
        return resolveUrl(raw, baseUrl)
    }

    private fun resolveTitle(jsonTitles: List<String>, doc: Document): String {
        jsonTitles.firstOrNull()?.cleanTitle()?.let { return it }

        val metaTitle = doc.selectFirst("meta[property=og:title]")?.attr("content")
            ?: doc.selectFirst("meta[name=twitter:title]")?.attr("content")
            ?: doc.title()

        return metaTitle.cleanTitle() ?: DEFAULT_TITLE
    }

    private fun String.cleanTitle(): String? {
        val stripped = this
            .replace(Regex("""\s*[|\-–—]\s*Pinterest.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return stripped.takeIf { it.isNotBlank() }?.take(120)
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

    private fun isLoginRedirect(finalUrl: String): Boolean {
        val path = finalUrl.toHttpUrlOrNull()?.encodedPath?.lowercase() ?: return false
        return path == "/login" || path.startsWith("/login/") || path.startsWith("/accounts/login")
    }

    private fun isHttpUrl(url: String): Boolean {
        val scheme = url.toHttpUrlOrNull()?.scheme?.lowercase()
        return scheme == "http" || scheme == "https"
    }

    private fun JsonElement.asNonBlankString(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }

    private fun JsonElement.asIntOrZero(): Int =
        (this as? JsonPrimitive)?.intOrNull ?: 0

    companion object {
        private const val DEFAULT_TITLE = "Pinterest Pin"
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val DEFAULT_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8"
        private const val DEFAULT_ACCEPT_LANGUAGE = "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7"

        private val TITLE_KEYS = listOf("title", "grid_title", "seo_title", "description")

        private val PINIMG_VIDEO_REGEX = Regex(
            """https?://v1\.pinimg\.com/videos/[^\s"'<>\\,;}]+?\.(?:mp4|m3u8)(?:\?[^\s"'<>\\,;}\]]*)?""",
            RegexOption.IGNORE_CASE,
        )

        private val jsonParser = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
