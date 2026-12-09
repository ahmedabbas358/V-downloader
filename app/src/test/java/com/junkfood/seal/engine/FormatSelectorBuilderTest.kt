package com.junkfood.seal.engine

import com.junkfood.seal.download.engine.builder.FormatSelectorBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatSelectorBuilderTest {

    @Test
    fun testAudioMergeGuarantee() {
        // Bare video format ID MUST be augmented with +bestaudio/best
        val bareFormat = "137"
        val augmented = FormatSelectorBuilder.ensureAudioMerged(bareFormat)
        assertEquals("137+bestaudio/best", augmented)

        // Multiple bare video format IDs
        val multiBare = "137+616"
        val augmentedMulti = FormatSelectorBuilder.ensureAudioMerged(multiBare)
        assertEquals("137+616+bestaudio/best", augmentedMulti)

        // Formats that already specify audio should remain untouched
        assertEquals("137+140", FormatSelectorBuilder.ensureAudioMerged("137+140"))
        assertEquals("137+bestaudio", FormatSelectorBuilder.ensureAudioMerged("137+bestaudio"))
        assertEquals("bv*+ba/b", FormatSelectorBuilder.ensureAudioMerged("bv*+ba/b"))
        assertEquals("137+ba", FormatSelectorBuilder.ensureAudioMerged("137+ba"))
        assertEquals("bestvideo+bestaudio/best", FormatSelectorBuilder.ensureAudioMerged("bestvideo+bestaudio/best"))
    }

    @Test
    fun testResolutionSelectors() {
        // 4K (2160p)
        val res4k = FormatSelectorBuilder.buildResolutionSelector(1)
        assertTrue("4K selector must include height constraint and audio merge", res4k.contains("height<=2160") && res4k.contains("+ba"))

        // 1080p
        val res1080p = FormatSelectorBuilder.buildResolutionSelector(3)
        assertTrue("1080p selector must include height constraint and audio merge", res1080p.contains("height<=1080") && res1080p.contains("+ba"))

        // 720p
        val res720p = FormatSelectorBuilder.buildResolutionSelector(4)
        assertTrue("720p selector must include height constraint and audio merge", res720p.contains("height<=720") && res720p.contains("+ba"))
        assertTrue(
            "720p selector must include portrait width<=720 fallback before closest-above & unrestricted best",
            res720p.contains("width<=720][height>=width]+ba") &&
                res720p.contains("width<=720") &&
                res720p.indexOf("width<=720") < res720p.lastIndexOf("/bv*+ba"),
        )
        assertTrue(
            "720p selector must pick closest-above stream via bv* (aligned with -S res:720), never wv* which inverts to 4K",
            res720p.contains("bv*[height>720]+ba") &&
                !res720p.contains("wv*[height>720]") &&
                res720p.indexOf("bv*[height>720]+ba") < res720p.lastIndexOf("/bv*+ba"),
        )

        // Default (Best)
        val resBest = FormatSelectorBuilder.buildResolutionSelector(0)
        assertEquals("bv*+ba/b", resBest)
    }

    @Test
    fun testVideoFormatSorterPrioritizesChosenResolutionOverCodec() {
        val compatPrefs = com.junkfood.seal.util.DownloadUtil.DownloadPreferences.EMPTY.copy(
            videoFormat = com.junkfood.seal.util.FORMAT_COMPATIBILITY,
            videoResolution = 4, // 720p
        )
        val compatSorter = FormatSelectorBuilder.toVideoFormatSorter(compatPrefs)
        assertEquals("res:720,proto,vcodec:h264,ext", compatSorter)
    }

    @Test
    fun testAudioFormatSorterHonorsExplicitSettingsEvenWithoutCustomFlag() {
        val bestDefault = com.junkfood.seal.util.DownloadUtil.DownloadPreferences.EMPTY.copy(
            useCustomAudioPreset = false,
            audioFormat = com.junkfood.seal.util.DEFAULT,
            audioQuality = com.junkfood.seal.util.NOT_SPECIFIED,
        )
        assertEquals("", FormatSelectorBuilder.toAudioFormatSorter(bestDefault))

        val mediumExplicit = com.junkfood.seal.util.DownloadUtil.DownloadPreferences.EMPTY.copy(
            useCustomAudioPreset = false,
            audioFormat = com.junkfood.seal.util.DEFAULT,
            audioQuality = com.junkfood.seal.util.MEDIUM,
        )
        assertEquals("abr~128", FormatSelectorBuilder.toAudioFormatSorter(mediumExplicit))
    }

    @Test
    fun testPlaylistFormatSelector() {
        val playlistSelector1080 = FormatSelectorBuilder.buildPlaylistFormatSelector(1080)
        assertEquals("bestvideo[height<=1080]+bestaudio/bestvideo+bestaudio/best", playlistSelector1080)

        val playlistSelectorBest = FormatSelectorBuilder.buildPlaylistFormatSelector(0)
        assertEquals("bestvideo+bestaudio/best", playlistSelectorBest)
    }

    @Test
    fun testAudioFormatSorterIncludesAllQualityTiers() {
        val prefs = com.junkfood.seal.util.DownloadUtil.DownloadPreferences.EMPTY.copy(
            useCustomAudioPreset = true,
            audioFormat = com.junkfood.seal.util.OPUS,
            audioQuality = com.junkfood.seal.util.ULTRA_LOW,
        )
        assertEquals("acodec:opus,abr~32", FormatSelectorBuilder.toAudioFormatSorter(prefs))

        val highM4a = prefs.copy(
            audioFormat = com.junkfood.seal.util.M4A,
            audioQuality = com.junkfood.seal.util.HIGH,
        )
        assertEquals("acodec:aac,abr~192", FormatSelectorBuilder.toAudioFormatSorter(highM4a))
    }
}
