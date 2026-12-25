package com.alejobarrios.pinflow.data.extractor

import com.alejobarrios.pinflow.domain.model.ExtractionError
import com.alejobarrios.pinflow.domain.model.ExtractionResult
import com.alejobarrios.pinflow.domain.model.MediaSource
import com.alejobarrios.pinflow.domain.model.MediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GenericWebExtractorTest {

    private lateinit var server: MockWebServer
    private lateinit var extractor: GenericWebExtractor

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        extractor = GenericWebExtractor(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `extracts og video secure url over og video and twitter stream`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Space Loop" />
                <meta property="og:video:secure_url" content="https://cdn.example.com/secure.mp4" />
                <meta property="og:video" content="https://cdn.example.com/plain.mp4" />
                <meta name="twitter:player:stream" content="https://cdn.example.com/twitter.mp4" />
              </head>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/page").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://cdn.example.com/secure.mp4", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
        assertEquals(MediaSource.WEB_PAGE, media.source)
        assertEquals("Space Loop", media.title)
    }

    @Test
    fun `extracts twitter player stream when og video missing`() {
        val html = """
            <html>
              <head>
                <meta name="twitter:player:stream" content="https://cdn.example.com/stream.m3u8" />
              </head>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/tweet").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://cdn.example.com/stream.m3u8", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_HLS, media.mediaType)
    }

    @Test
    fun `extracts JSON-LD VideoObject contentUrl`() {
        val html = """
            <html>
              <head>
                <script type="application/ld+json">
                  [
                    {"@type": "WebPage"},
                    {
                      "@type": "VideoObject",
                      "name": "Waterfall 4K",
                      "contentUrl": "/media/waterfall.mp4"
                    }
                  ]
                </script>
              </head>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val pageUrl = server.url("/nature/falls").toString()
        val result = extractor.extract(pageUrl)
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals(server.url("/media/waterfall.mp4").toString(), media.resolvedMediaUrl)
        assertEquals("Waterfall 4K", media.title)
    }

    @Test
    fun `extracts video source preferring mp4 over webm and resolves protocol-relative url`() {
        val html = """
            <html>
              <body>
                <video>
                  <source src="//cdn.example.com/clip.m3u8" type="application/vnd.apple.mpegurl" />
                  <source src="/assets/clip.webm" type="video/webm" />
                  <source src="/assets/clip.mp4" type="video/mp4" />
                </video>
              </body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/gallery").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals(server.url("/assets/clip.mp4").toString(), media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
    }

    @Test
    fun `falls back to animated gif over og image`() {
        val html = """
            <html>
              <head>
                <meta property="og:image" content="https://cdn.example.com/static.jpg" />
              </head>
              <body>
                <img src="/media/loop.gif" alt="Loop" />
              </body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/gifpage").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals(server.url("/media/loop.gif").toString(), media.resolvedMediaUrl)
        assertEquals(MediaType.ANIMATED_GIF, media.mediaType)
    }

    @Test
    fun `falls back to static og image when no video or gif`() {
        val html = """
            <html>
              <head>
                <meta property="og:image" content="https://cdn.example.com/wallpaper.png" />
              </head>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/imgpage").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://cdn.example.com/wallpaper.png", media.resolvedMediaUrl)
        assertEquals(MediaType.STATIC_IMAGE, media.mediaType)
    }

    @Test
    fun `returns NoMediaFound when html contains no usable media`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html><body><p>Hello</p></body></html>"))
        val result = extractor.extract(server.url("/empty").toString())
        assertEquals(ExtractionResult.Failure(ExtractionError.NoMediaFound), result)
    }

    @Test
    fun `returns HttpError on non-2xx response`() {
        server.enqueue(MockResponse().setResponseCode(503))
        val result = extractor.extract(server.url("/down").toString())
        assertEquals(ExtractionResult.Failure(ExtractionError.HttpError(503)), result)
    }

    @Test
    fun `rejects html embed og video url instead of labeling as VIDEO_MP4`() {
        val html = """
            <html>
              <head>
                <meta property="og:video" content="https://example.com/embed/player.html" />
              </head>
            </html>
        """.trimIndent()

        val result = extractor.extractFromHtml(html, "https://example.com/watch/1")
        assertEquals(ExtractionResult.Failure(ExtractionError.NoMediaFound), result)
    }
}
