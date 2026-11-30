package com.junkfood.seal.download

import com.junkfood.seal.download.engine.builder.SubtitleOptionBuilder
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import com.junkfood.seal.util.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskFactorySubtitleLogicTest {

    @Test
    fun subtitleOptionBuilder_handlesNoneExplicitly() {
        assertEquals("", SubtitleOptionBuilder.buildSubLangsOption("none"))
        assertEquals("", SubtitleOptionBuilder.buildSubLangsOption(" NONE "))
        assertEquals("all", SubtitleOptionBuilder.buildSubLangsOption("all"))
    }

    @Test
    fun createWithConfigurations_respectsExplicitSubtitleDisableOverride() {
        val base = DownloadPreferences.EMPTY.copy(
            downloadSubtitle = true,
            embedSubtitle = true,
            autoSubtitle = true,
            subtitleLanguage = "ar,en",
        )
        val taskWithState = TaskFactory.createWithConfigurations(
            videoInfo = VideoInfo(
                id = "vid1",
                title = "Sample",
                originalUrl = "https://www.youtube.com/watch?v=vid1",
            ),
            formatList = emptyList(),
            videoClips = emptyList(),
            splitByChapter = false,
            newTitle = "",
            selectedSubtitles = emptyList(),
            selectedAutoCaptions = emptyList(),
            skipDownload = false,
            subtitleFormat = 0,
            embedSubtitle = true,
            downloadSubtitleOverride = false,
            keepSubtitle = false,
            autoSubtitle = false,
            autoTranslatedSubtitles = false,
            forceRedownload = false,
            forceExtractAudio = false,
            basePreferences = base,
        )

        val prefs = taskWithState.task.preferences
        assertFalse("Clearing all subtitle tracks must turn off downloadSubtitle", prefs.downloadSubtitle)
        assertFalse("Clearing all subtitle tracks must turn off embedSubtitle", prefs.embedSubtitle)
        assertFalse("Clearing all subtitle tracks must turn off autoSubtitle", prefs.autoSubtitle)
    }

    @Test
    fun createWithConfigurations_preservesExplicitAllLanguageOverride() {
        val base = DownloadPreferences.EMPTY.copy(
            downloadSubtitle = true,
            subtitleLanguage = "ar",
        )
        val taskWithState = TaskFactory.createWithConfigurations(
            videoInfo = VideoInfo(
                id = "vid2",
                title = "All Subs Test",
                originalUrl = "https://www.youtube.com/watch?v=vid2",
            ),
            formatList = emptyList(),
            videoClips = emptyList(),
            splitByChapter = false,
            newTitle = "",
            selectedSubtitles = emptyList(),
            selectedAutoCaptions = emptyList(),
            skipDownload = true,
            subtitleFormat = 0,
            embedSubtitle = false,
            downloadSubtitleOverride = true,
            keepSubtitle = false,
            autoSubtitle = true,
            autoTranslatedSubtitles = false,
            forceRedownload = false,
            forceExtractAudio = false,
            subtitleLanguageOverride = "all",
            basePreferences = base,
        )

        val prefs = taskWithState.task.preferences
        assertTrue(prefs.skipDownload)
        assertTrue(prefs.downloadSubtitle)
        assertEquals("all", prefs.subtitleLanguage)
    }
}
