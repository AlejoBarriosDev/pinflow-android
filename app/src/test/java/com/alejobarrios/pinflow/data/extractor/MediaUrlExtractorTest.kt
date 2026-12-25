package com.alejobarrios.pinflow.data.extractor

import com.alejobarrios.pinflow.domain.model.ExtractionError
import com.alejobarrios.pinflow.domain.model.ExtractionResult
import com.alejobarrios.pinflow.domain.model.MediaSource
import com.alejobarrios.pinflow.domain.model.MediaType
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MediaUrlExtractorTest {

    private lateinit var server: MockWebServer
    private lateinit var extractor: MediaUrlExtractor

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        extractor = MediaUrlExtractor(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `returns InvalidUrl for blank or non-http input`() = runTest {
        assertEquals(ExtractionResult.Failure(ExtractionError.InvalidUrl), extractor.extract("   "))
        assertEquals(
            ExtractionResult.Failure(ExtractionError.InvalidUrl),
            extractor.extract("javascript:alert(1)"),
        )
    }

    @Test
    fun `detects direct media by extension ignoring query and fragment without network call`() = runTest {
        val mp4 = extractor.extract("https://cdn.example.com/live_wall.mp4?token=abc#t=2")
        assertTrue(mp4 is ExtractionResult.Success)
        assertEquals(MediaType.VIDEO_MP4, (mp4 as ExtractionResult.Success).media.mediaType)
        assertEquals(MediaSource.DIRECT_URL, mp4.media.source)

        val hls = extractor.extract("https://cdn.example.com/master.m3u8?quality=high")
        assertEquals(MediaType.VIDEO_HLS, (hls as ExtractionResult.Success).media.mediaType)

        val gif = extractor.extract("https://cdn.example.com/loop.gif?v=1#top")
        assertEquals(MediaType.ANIMATED_GIF, (gif as ExtractionResult.Success).media.mediaType)

        val img = extractor.extract("https://cdn.example.com/photo.webp?w=1080")
        assertEquals(MediaType.STATIC_IMAGE, (img as ExtractionResult.Success).media.mediaType)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun `probes extensionless url via HEAD Content-Type`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "video/mp4"))
        val url = server.url("/download/123").toString()

        val result = extractor.extract(url)
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
        assertEquals(MediaSource.DIRECT_URL, media.source)
        assertEquals("HEAD", server.takeRequest().method)
    }

    @Test
    fun `falls back to GET Range bytes 0-0 when HEAD returns 405`() = runTest {
        server.enqueue(MockResponse().setResponseCode(405))
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Type", "application/vnd.apple.mpegurl")
                .setBody("#"),
        )
        val url = server.url("/stream/live").toString()

        val result = extractor.extract(url)
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals(MediaType.VIDEO_HLS, media.mediaType)
        assertEquals(MediaSource.DIRECT_URL, media.source)

        val firstReq = server.takeRequest()
        val secondReq = server.takeRequest()
        assertEquals("HEAD", firstReq.method)
        assertEquals("GET", secondReq.method)
        assertEquals("bytes=0-0", secondReq.getHeader("Range"))
    }

    @Test
    fun `routes html content-type to GenericWebExtractor`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/html; charset=utf-8"))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html")
                .setBody(
                    """
                    <html>
                      <head>
                        <meta property="og:title" content="Aurora Live" />
                        <meta property="og:video" content="https://cdn.example.com/aurora.mp4" />
                      </head>
                    </html>
                    """.trimIndent(),
                ),
        )
        val url = server.url("/wallpaper-page").toString()

        val result = extractor.extract(url)
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://cdn.example.com/aurora.mp4", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
        assertEquals(MediaSource.WEB_PAGE, media.source)
        assertEquals("Aurora Live", media.title)
    }

    @Test
    fun `returns HttpError when HEAD returns 404`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        val result = extractor.extract(server.url("/missing").toString())
        assertEquals(ExtractionResult.Failure(ExtractionError.HttpError(404)), result)
    }

    @Test
    fun `extracts url embedded inside shared text before probing`() = runTest {
        val raw = "Mira este fondo: https://cdn.example.com/cool.mp4!"
        val result = extractor.extract(raw)
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://cdn.example.com/cool.mp4", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
    }
}
