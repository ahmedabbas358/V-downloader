package com.junkfood.seal.engine

import com.junkfood.seal.download.engine.builder.DownloadCommandBuilder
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
}
