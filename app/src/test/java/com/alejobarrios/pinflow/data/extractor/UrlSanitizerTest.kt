package com.alejobarrios.pinflow.data.extractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlSanitizerTest {

    @Test
    fun `extracts clean https url directly`() {
        val url = "https://www.pinterest.com/pin/1234567890/"
        assertEquals(url, UrlSanitizer.sanitize(url))
        assertEquals(url, UrlSanitizer.extractFirstUrl(url))
    }

    @Test
    fun `extracts first url from shared text with emojis phrases and newlines`() {
        val shared = "✨ Mira este wallpaper brutal 🔥\nhttps://pin.it/abc123XYZ\n¡Guárdalo!"
        assertEquals("https://pin.it/abc123XYZ", UrlSanitizer.sanitize(shared))
    }

    @Test
    fun `strips surrounding quotes brackets and trailing punctuation`() {
        assertEquals(
            "https://example.com/wallpapers/sunset.mp4",
            UrlSanitizer.sanitize("Check this out: (\"https://example.com/wallpapers/sunset.mp4\"), amazing!"),
        )
        assertEquals(
            "https://pin.it/shortlink",
            UrlSanitizer.sanitize("[https://pin.it/shortlink]!;"),
        )
        assertEquals(
            "https://es.pinterest.com/pin/98765/",
            UrlSanitizer.sanitize("Link: 'https://es.pinterest.com/pin/98765/'..."),
        )
    }

    @Test
    fun `keeps balanced parentheses inside url`() {
        val raw = "Watch https://example.com/video_(hd).mp4."
        assertEquals("https://example.com/video_(hd).mp4", UrlSanitizer.sanitize(raw))
    }

    @Test
    fun `rejects blank whitespace and disallowed schemes`() {
        assertNull(UrlSanitizer.sanitize(""))
        assertNull(UrlSanitizer.sanitize("   \n\t  "))
        assertNull(UrlSanitizer.sanitize("javascript:alert(1)"))
        assertNull(UrlSanitizer.sanitize("javascript:alert('https://evil.com')"))
        assertNull(UrlSanitizer.sanitize("Check this out: javascript:alert('https://example.com/evil.mp4')"))
        assertNull(UrlSanitizer.sanitize("file:///sdcard/video.mp4"))
        assertNull(UrlSanitizer.sanitize("content://media/external/video/1"))
        assertNull(UrlSanitizer.sanitize("data:text/html,<h1>hi</h1>"))
        assertNull(UrlSanitizer.sanitize("ftp://files.example.com/video.mp4"))
        assertNull(UrlSanitizer.sanitize("not a url at all"))
        assertNull(UrlSanitizer.sanitize("https://"))
    }

    @Test
    fun `recognizes pin it and regional pinterest domains`() {
        assertTrue(UrlSanitizer.isPinterestUrl("https://pin.it/123abc"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://www.pin.it/123abc"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://pinterest.com/pin/123/"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://www.pinterest.com/pin/123/"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://es.pinterest.com/pin/123/"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://pinterest.co.uk/pin/123/"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://pinterest.de/pin/123/"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://br.pinterest.com/pin/123/"))
        assertTrue(UrlSanitizer.isPinterestUrl("https://pinterest.com.mx/pin/123/"))

        assertFalse(UrlSanitizer.isPinterestUrl("https://notpinterest.com/pin/123/"))
        assertFalse(UrlSanitizer.isPinterestUrl("https://my-pinterest.com/pin/123/"))
        assertFalse(UrlSanitizer.isPinterestUrl("https://example.com/video.mp4"))
        assertFalse(UrlSanitizer.isPinterestUrl("https://pinterest.evil.com.attacker.org/pin/123/"))
        assertFalse(UrlSanitizer.isPinterestUrl("not-a-url"))
    }

    @Test
    fun `accepts http urls and normalizes uppercase scheme and host`() {
        assertEquals(
            "http://example.com/clip.mp4",
            UrlSanitizer.sanitize("HTTP://EXAMPLE.COM/clip.mp4"),
        )
    }
}
