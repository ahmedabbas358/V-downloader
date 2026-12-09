package com.junkfood.seal.engine

import com.junkfood.seal.download.engine.builder.DownloadCommandBuilder
import com.junkfood.seal.download.engine.builder.NetworkOptionBuilder
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import com.junkfood.seal.util.FORMAT_COMPATIBILITY
import com.junkfood.seal.util.MEDIUM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadCommandBuilderTest {

    @Test
    fun buildInfoFetchModeOptions_addsYesPlaylistForFlatPlaylistOnWatchUrlWithList() {
        val options = DownloadCommandBuilder.buildInfoFetchModeOptions(
            normalizedUrl = "https://www.youtube.com/watch?v=abc123&list=PLxyz789",
            downloadPlaylist = true,
            isFlatPlaylist = true,
        )

        val flags = options.map { it.first }
        assertTrue(flags.contains("--flat-playlist"))
        assertTrue(flags.contains("--dump-single-json"))
        assertTrue(flags.contains("--yes-playlist"))
        assertFalse(flags.contains("--no-playlist"))
    }

    @Test
    fun buildInfoFetchModeOptions_treatsWatchUrlWithListAsSingleVideoWhenPlaylistNotRequested() {
        val options = DownloadCommandBuilder.buildInfoFetchModeOptions(
            normalizedUrl = "https://www.youtube.com/watch?v=abc123&list=PLxyz789",
            downloadPlaylist = false,
            isFlatPlaylist = false,
        )

        assertEquals(
            listOf("--dump-single-json" to null, "--no-playlist" to null),
            options,
        )
    }

    @Test
    fun buildInfoFetchModeOptions_usesFirstPlaylistItemForDedicatedPlaylistUrlWhenNotFlat() {
        val options = DownloadCommandBuilder.buildInfoFetchModeOptions(
            normalizedUrl = "https://www.youtube.com/playlist?list=PLxyz789",
            downloadPlaylist = true,
            isFlatPlaylist = false,
        )

        assertEquals(
            listOf("--playlist-items" to 1, "--dump-json" to null),
            options,
        )
    }

    @Test
    fun resolveSocialMediaUserAgent_skipsDefaultBrowserAgentOnYouTubeOnly() {
        assertEquals(
            "",
            NetworkOptionBuilder.resolveSocialMediaUserAgent(
                url = "https://www.youtube.com/watch?v=qfp8ZMglYvQ",
                customUserAgent = "",
            ),
        )
        assertEquals(
            "",
            NetworkOptionBuilder.resolveSocialMediaUserAgent(
                url = "https://youtu.be/qfp8ZMglYvQ",
                customUserAgent = "   ",
            ),
        )
        assertEquals(
            "CustomAgent/1.0",
            NetworkOptionBuilder.resolveSocialMediaUserAgent(
                url = "https://www.youtube.com/watch?v=qfp8ZMglYvQ",
                customUserAgent = "CustomAgent/1.0",
            ),
        )
        assertEquals(
            NetworkOptionBuilder.MODERN_BROWSER_USER_AGENT,
            NetworkOptionBuilder.resolveSocialMediaUserAgent(
                url = "https://www.instagram.com/reel/abc123/",
                customUserAgent = "",
            ),
        )
        assertEquals(
            NetworkOptionBuilder.MODERN_BROWSER_USER_AGENT,
            NetworkOptionBuilder.resolveSocialMediaUserAgent(
                url = "https://www.tiktok.com/@user/video/123",
                customUserAgent = "",
            ),
        )
    }

    @Test
    fun buildInfoFetchFormatOptions_appliesChosenVideoAndAudioPresets() {
        val video720Compat =
            DownloadPreferences.EMPTY.copy(
                videoResolution = 4, // 720p
                videoFormat = FORMAT_COMPATIBILITY,
            )
        val videoOpts =
            DownloadCommandBuilder.buildInfoFetchFormatOptions(
                preferences = video720Compat,
                applyPresetFormatSelector = true,
            )
        val videoMap = videoOpts.toMap()
        assertTrue(videoMap["-f"]?.contains("height<=720") == true)
        assertTrue(videoMap["-S"]?.startsWith("res:720,") == true)

        val audioMedium =
            DownloadPreferences.EMPTY.copy(
                extractAudio = true,
                audioQuality = MEDIUM,
            )
        val audioOpts =
            DownloadCommandBuilder.buildInfoFetchFormatOptions(
                preferences = audioMedium,
                applyPresetFormatSelector = true,
            )
        val audioMap = audioOpts.toMap()
        assertEquals("bestaudio/best", audioMap["-f"])
        assertEquals("abr~128", audioMap["-S"])

        val disabledOpts =
            DownloadCommandBuilder.buildInfoFetchFormatOptions(
                preferences = video720Compat,
                applyPresetFormatSelector = false,
            )
        assertTrue(disabledOpts.isEmpty())
    }
}
