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

class PinterestExtractorTest {

    private lateinit var server: MockWebServer
    private lateinit var extractor: PinterestExtractor

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        extractor = PinterestExtractor(
            OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `follows pin it redirect and extracts V_1080P over lower mp4 and hls`() {
        val pinUrl = server.url("/pin/123456/").toString()
        val html = """
            <html>
              <head><title>Neon City | Pinterest</title></head>
              <body>
                <script id="__PWS_INITIAL_PROPS__" type="application/json">
                  {
                    "title": "Neon Cyberpunk Rain",
                    "videos": {
                      "video_list": {
                        "V_HLSV4": {"url": "https://v1.pinimg.com/videos/mc/hls/neon.m3u8", "width": 1080, "height": 1920},
                        "V_HLSV3_MOBILE": {"url": "https://v1.pinimg.com/videos/mc/hls/mobile.m3u8", "width": 720, "height": 1280},
                        "V_480P": {"url": "https://v1.pinimg.com/videos/mc/480p/neon.mp4", "width": 480, "height": 854},
                        "V_720P": {"url": "https://v1.pinimg.com/videos/mc/720p/neon.mp4", "width": 720, "height": 1280},
                        "V_EXP7": {"url": "https://v1.pinimg.com/videos/mc/expMp4/neon.mp4", "width": 720, "height": 1280},
                        "V_1080P": {"url": "https://v1.pinimg.com/videos/mc/1080p/neon.mp4", "width": 1080, "height": 1920}
                      }
                    },
                    "images": {
                      "orig": {"url": "https://i.pinimg.com/originals/neon.jpg", "width": 1080, "height": 1920}
                    }
                  }
                </script>
              </body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", pinUrl))
        server.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val result = extractor.extract(server.url("/short").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://v1.pinimg.com/videos/mc/1080p/neon.mp4", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
        assertEquals(MediaSource.PINTEREST, media.source)
        assertEquals("Neon Cyberpunk Rain", media.title)
        assertEquals(1080, media.width)
        assertEquals(1920, media.height)
        assertEquals("https://i.pinimg.com/originals/neon.jpg", media.thumbnailUrl)
    }

    @Test
    fun `extracts video from story_pin_data in __PWS_DATA__ and prefers V_HLSV4 over V_HLSV3_MOBILE`() {
        val html = """
            <html>
              <body>
                <script id="__PWS_DATA__" type="application/json">
                  {
                    "props": {
                      "story_pin_data": {
                        "pages": [
                          {
                            "blocks": [
                              {
                                "video": {
                                  "video_list": {
                                    "V_HLSV3_MOBILE": {"url": "https://v1.pinimg.com/videos/mc/hls/v3.m3u8"},
                                    "V_HLSV4": {"url": "https://v1.pinimg.com/videos/mc/hls/v4.m3u8", "width": 720, "height": 1280}
                                  }
                                }
                              }
                            ]
                          }
                        ]
                      }
                    }
                  }
                </script>
              </body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/pin/story/").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://v1.pinimg.com/videos/mc/hls/v4.m3u8", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_HLS, media.mediaType)
    }

    @Test
    fun `extracts video from data-relay-response with V_EXP7 beating V_480P`() {
        val html = """
            <html>
              <body>
                <script data-relay-response="true" type="application/json">
                  {
                    "grid_title": "Sunset Waves",
                    "video_list": {
                      "V_480P": {"url": "https://v1.pinimg.com/videos/mc/480p/waves.mp4", "width": 480, "height": 854},
                      "V_EXP7": {"url": "https://v1.pinimg.com/videos/mc/exp7/waves.mp4", "width": 720, "height": 1280}
                    }
                  }
                </script>
              </body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/pin/relay/").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://v1.pinimg.com/videos/mc/exp7/waves.mp4", media.resolvedMediaUrl)
        assertEquals("Sunset Waves", media.title)
    }

    @Test
    fun `layer 2 extracts VideoObject contentUrl from JSON-LD graph`() {
        val html = """
            <html>
              <head>
                <script type="application/ld+json">
                  {
                    "@context": "https://schema.org",
                    "@graph": [
                      {"@type": "BreadcrumbList"},
                      {
                        "@type": "VideoObject",
                        "name": "Galaxy Loop",
                        "contentUrl": "https://v1.pinimg.com/videos/ld/galaxy.mp4",
                        "thumbnailUrl": "https://i.pinimg.com/originals/galaxy.jpg"
                      }
                    ]
                  }
                </script>
              </head>
              <body></body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/pin/ld/").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://v1.pinimg.com/videos/ld/galaxy.mp4", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
        assertEquals("Galaxy Loop", media.title)
        assertEquals("https://i.pinimg.com/originals/galaxy.jpg", media.thumbnailUrl)
    }

    @Test
    fun `layer 3 extracts og video secure url`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Ocean Aesthetic - Pinterest" />
                <meta property="og:video:secure_url" content="https://v1.pinimg.com/videos/og/ocean.mp4" />
                <meta property="og:video" content="https://v1.pinimg.com/videos/og/fallback.mp4" />
                <meta property="og:image" content="https://i.pinimg.com/originals/ocean.jpg" />
              </head>
              <body></body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/pin/og/").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://v1.pinimg.com/videos/og/ocean.mp4", media.resolvedMediaUrl)
        assertEquals("Ocean Aesthetic", media.title)
    }

    @Test
    fun `layer 4 regex scans escaped pinimg video urls and prefers mp4 over m3u8`() {
        val html = """
            <html>
              <body>
                <script>
                  var hls = "https:\/\/v1.pinimg.com\/videos\/mc\/hls\/abc.m3u8";
                  var mp4 = "https:\u002F\u002Fv1.pinimg.com\u002Fvideos\u002Fmc\u002F720p\u002Fabc.mp4";
                </script>
              </body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/pin/regex/").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://v1.pinimg.com/videos/mc/720p/abc.mp4", media.resolvedMediaUrl)
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
        assertEquals("Pinterest Pin", media.title)
    }

    @Test
    fun `layer 4 regex strips trailing js punctuation and unescapes html ampersand`() {
        val html = """
            <html>
              <body>
                <script>
                  var obj = {u: https://v1.pinimg.com/videos/mc/720p/aa/bb/cc.mp4?token=xyz&amp;b=2};
                </script>
              </body>
            </html>
        """.trimIndent()

        val result = extractor.extractFromHtml(html, "https://www.pinterest.com/pin/1/")
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals(
            "https://v1.pinimg.com/videos/mc/720p/aa/bb/cc.mp4?token=xyz&b=2",
            media.resolvedMediaUrl,
        )
        assertEquals(MediaType.VIDEO_MP4, media.mediaType)
    }

    @Test
    fun `falls back to static image when pin has no video`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Minimal Mountain | Pinterest" />
                <meta property="og:image" content="https://i.pinimg.com/originals/mountain.jpg" />
              </head>
              <body></body>
            </html>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))
        val result = extractor.extract(server.url("/pin/static/").toString())
        assertTrue(result is ExtractionResult.Success)
        val media = (result as ExtractionResult.Success).media
        assertEquals("https://i.pinimg.com/originals/mountain.jpg", media.resolvedMediaUrl)
        assertEquals(MediaType.STATIC_IMAGE, media.mediaType)
        assertEquals(MediaSource.PINTEREST, media.source)
        assertEquals("Minimal Mountain", media.title)
    }

    @Test
    fun `returns PrivateOrUnavailable on 404 403 and login redirect`() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(
            ExtractionResult.Failure(ExtractionError.PrivateOrUnavailable),
            extractor.extract(server.url("/pin/missing/").toString()),
        )

        server.enqueue(MockResponse().setResponseCode(403))
        assertEquals(
            ExtractionResult.Failure(ExtractionError.PrivateOrUnavailable),
            extractor.extract(server.url("/pin/private/").toString()),
        )

        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/login/").toString()))
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html><body>Login</body></html>"))
        assertEquals(
            ExtractionResult.Failure(ExtractionError.PrivateOrUnavailable),
            extractor.extract(server.url("/pin/auth/").toString()),
        )
    }

    @Test
    fun `returns HttpError on 500`() {
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(
            ExtractionResult.Failure(ExtractionError.HttpError(500)),
            extractor.extract(server.url("/pin/error/").toString()),
        )
    }
}
