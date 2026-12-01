package com.junkfood.seal.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialMediaUrlNormalizerTest {

    @Test
    fun `preserves youtube timestamp param and strips tracking si`() {
        val input = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42&si=abc123"
        val normalized = SocialMediaUrlNormalizer.normalizeUrl(input)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42", normalized)
    }

    @Test
    fun `strips tiktok tracking _t param while keeping clean path`() {
        val input = "https://www.tiktok.com/@creator/video/7123456789012345678?_t=8abc&_r=1"
        val normalized = SocialMediaUrlNormalizer.normalizeUrl(input)
        assertEquals("https://www.tiktok.com/@creator/video/7123456789012345678", normalized)
    }

    @Test
    fun `normalizes schemeless domains and strips arabic punctuation`() {
        val shared = "شاهد المقطع: youtu.be/dQw4w9WgXcQ?t=15&si=xyz، وده كمان: www.instagram.com/reels/C12345/?igsh=abc؛"
        val extracted = SocialMediaUrlNormalizer.extractAndNormalizeUrls(shared)
        assertEquals(
            listOf(
                "https://youtu.be/dQw4w9WgXcQ?t=15",
                "https://www.instagram.com/reel/C12345/"
            ),
            extracted
        )
    }

    @Test
    fun `strips bidi control marks around url`() {
        val raw = "\u200Fhttps://x.com/user/status/1234567890?s=20\u202C!"
        val normalized = SocialMediaUrlNormalizer.normalizeUrl(raw)
        assertEquals("https://x.com/user/status/1234567890", normalized)
    }

    @Test
    fun `preserves music youtube subdomain`() {
        val input = "https://music.youtube.com/watch?v=abc123&si=track"
        val normalized = SocialMediaUrlNormalizer.normalizeUrl(input)
        assertEquals("https://music.youtube.com/watch?v=abc123", normalized)
    }

    @Test
    fun `silent shared text matching returns empty without toasting for ordinary copied text`() {
        val result = matchUrlFromSharedText("هذا نص عربي منسوخ من تطبيق آخر بدون أي روابط 12345")
        assertEquals("", result)
    }

    @Test
    fun `smart banner candidate rejects homepages local ips non-media files and long paragraphs`() {
        assertTrue(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://youtu.be/dQw4w9WgXcQ", sourceTextLength = 900))
        assertTrue(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://www.instagram.com/reel/C12345/"))
        assertTrue(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://vimeo.com/123456789"))

        assertFalse(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://www.youtube.com/"))
        assertFalse(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://google.com"))
        assertFalse(SocialMediaUrlNormalizer.isSmartBannerCandidate("http://192.168.1.1/admin"))
        assertFalse(SocialMediaUrlNormalizer.isSmartBannerCandidate("http://localhost:8080/video.mp4"))
        assertFalse(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://example.com/Main.kt"))
        assertFalse(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://example.com/report.pdf"))
        assertFalse(SocialMediaUrlNormalizer.isSmartBannerCandidate("https://example.com/article/news", sourceTextLength = 800))
    }
}
