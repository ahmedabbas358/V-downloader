package com.junkfood.seal.engine

import com.junkfood.seal.download.engine.builder.SubtitleOptionBuilder
import com.junkfood.seal.download.engine.subtitle.PlaylistSubtitleIndexer
import com.junkfood.seal.download.engine.subtitle.discovery.LanguageMatcher
import com.junkfood.seal.download.engine.subtitle.download.SubtitleDownloader
import com.junkfood.seal.util.CONVERT_ASS
import com.junkfood.seal.util.CONVERT_LRC
import com.junkfood.seal.util.CONVERT_SRT
import com.junkfood.seal.util.CONVERT_VTT
import com.junkfood.seal.util.NOT_CONVERT
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleOptionBuilderTest {

    @Test
    fun testSubLangsExpansion() {
        // Empty or "all" -> "all"
        assertEquals("all", SubtitleOptionBuilder.buildSubLangsOption(""))
        assertEquals("all", SubtitleOptionBuilder.buildSubLangsOption("all"))

        // Single bare language (e.g. "ar") expands strictly to exact + uppercase region/script subtags,
        // never "ar.*" (arn/arc) or lowercase cross-translations ("ar-fr")
        val expandedAr = SubtitleOptionBuilder.buildSubLangsOption("ar")
        val arTokens = expandedAr.split(",")
        assertTrue("Expanded Arabic pattern must include ar, ar-[A-Z].*, and ar-orig", arTokens.contains("ar") && arTokens.contains("ar-[A-Z].*") && arTokens.contains("ar-orig"))
        assertFalse("Must never emit unanchored ar.* that matches arn/arc", arTokens.contains("ar.*"))

        // Legacy persisted "ar.*,en.*" default must be safely normalized
        val legacyTokens = SubtitleOptionBuilder.buildSubLangsOption("ar.*,en.*").split(",")
        assertTrue(legacyTokens.contains("ar") && legacyTokens.contains("en"))
        assertFalse(legacyTokens.contains("ar.*") || legacyTokens.contains("en.*"))

        // VTT conversion prefers native VTT directly to avoid unnecessary FFmpeg transcoding
        val vttOpts = SubtitleOptionBuilder.buildForSubtitleOnlyDownload("ar", CONVERT_VTT)
        assertTrue(vttOpts.subFormat.startsWith("vtt/"))

        // Specific script/region tag (e.g. "zh-Hant") must not expand into sibling "zh" / "zh-Hans"
        val expandedZhHant = SubtitleOptionBuilder.buildSubLangsOption("zh-Hant").split(",")
        assertTrue(expandedZhHant.contains("zh-Hant"))
        assertFalse("Specific subtag zh-Hant must not expand to bare zh", expandedZhHant.contains("zh") || expandedZhHant.contains("zh-.*"))

        // Arabic text alias normalization (e.g. "العربية")
        val expandedArabicName = SubtitleOptionBuilder.buildSubLangsOption("العربية")
        assertTrue("Arabic name must be normalized to ar code", expandedArabicName.split(",").contains("ar"))

        // Multiple languages
        val multi = SubtitleOptionBuilder.buildSubLangsOption("ar,en")
        assertTrue(multi.contains("ar") && multi.contains("en"))

        // Embedding options preserve embeddable formats (ass/vtt/srt) and respect autoSubtitle flag
        val embedOpts = SubtitleOptionBuilder.buildForMediaWithSubtitles(
            subtitleLanguage = "ar",
            convertSubtitle = CONVERT_ASS,
            autoSubtitle = false,
            autoTranslatedSubtitles = false,
            embedSubtitle = true
        )
        assertTrue(embedOpts.embedSubs)
        assertEquals("ass", embedOpts.convertSubs)
        assertFalse("Embedding alone must not force auto-generated captions", embedOpts.writeAutoSubs)

        // LRC is not embeddable into video containers, so embedding falls back to srt
        val embedLrcOpts = SubtitleOptionBuilder.buildForMediaWithSubtitles(
            subtitleLanguage = "ar",
            convertSubtitle = CONVERT_LRC,
            autoSubtitle = false,
            embedSubtitle = true
        )
        assertTrue(embedLrcOpts.embedSubs)
        assertEquals("srt", embedLrcOpts.convertSubs)

        val embedWithAuto = SubtitleOptionBuilder.buildForMediaWithSubtitles(
            subtitleLanguage = "ar",
            convertSubtitle = CONVERT_ASS,
            autoSubtitle = true,
            embedSubtitle = true
        )
        assertTrue(embedWithAuto.embedSubs)
        assertTrue(embedWithAuto.writeAutoSubs)
    }

    @Test
    fun testConvertSubsMapping() {
        assertEquals("srt", SubtitleOptionBuilder.getConvertSubsValue(CONVERT_SRT))
        assertEquals("ass", SubtitleOptionBuilder.getConvertSubsValue(CONVERT_ASS))
        assertEquals("vtt", SubtitleOptionBuilder.getConvertSubsValue(CONVERT_VTT))
        assertEquals("lrc", SubtitleOptionBuilder.getConvertSubsValue(CONVERT_LRC))
        assertEquals("", SubtitleOptionBuilder.getConvertSubsValue(NOT_CONVERT))
    }

    @Test
    fun testPlaylistSubtitleIndexer() {
        assertEquals("[Subtitles] Android Course 2026", PlaylistSubtitleIndexer.getSubtitleDirectoryName("Android Course 2026"))
        assertEquals("001 - Introduction", PlaylistSubtitleIndexer.formatIndexedTitle(1, "Introduction"))
        assertEquals("042 - Advanced Kotlin Coroutines", PlaylistSubtitleIndexer.formatIndexedTitle(42, "Advanced Kotlin Coroutines"))
    }

    @Test
    fun testSubtitleManagerAntiBanDelay() {
        val normalDelay = com.junkfood.seal.download.engine.subtitle.SubtitleManager.getAntiBanDelayMs(isRateLimited = false)
        assertTrue("Normal anti-ban delay should be >= 150ms", normalDelay >= 150L)

        val rateLimitedDelay = com.junkfood.seal.download.engine.subtitle.SubtitleManager.getAntiBanDelayMs(isRateLimited = true)
        assertTrue("Rate limited cooldown delay should be >= 4000ms", rateLimitedDelay >= 4000L)
    }

    @Test
    fun testSubtitleManagerRetryBackoff() {
        val retry1 = com.junkfood.seal.download.engine.subtitle.SubtitleManager.getRetryBackoffDelayMs(retryAttempt = 1)
        val retry2 = com.junkfood.seal.download.engine.subtitle.SubtitleManager.getRetryBackoffDelayMs(retryAttempt = 2)
        assertTrue("Retry 1 delay should be >= 1500ms", retry1 >= 1500L)
        assertTrue("Retry 2 delay should be >= 2000ms", retry2 >= 2000L)
    }

    @Test
    fun testLanguageMatcherStrictTags() {
        assertTrue(LanguageMatcher.matchesAnyLanguageTag("ar-SA", "ar"))
        assertFalse(LanguageMatcher.matchesAnyLanguageTag("arn", "ar"))
    }

    @Test
    fun testRateLimitErrorDetection() {
        val err429 = RuntimeException("HTTP Error 429: Too Many Requests")
        val errBot = RuntimeException("Sign in to confirm you're not a bot")
        val errNormal = RuntimeException("Video unavailable")

        assertTrue(com.junkfood.seal.download.engine.subtitle.SubtitleManager.isRateLimitOrBotError(err429))
        assertTrue(com.junkfood.seal.download.engine.subtitle.SubtitleManager.isRateLimitOrBotError(errBot))
        assertFalse(com.junkfood.seal.download.engine.subtitle.SubtitleManager.isRateLimitOrBotError(errNormal))
    }

    @Test
    fun testStrictLanguageFilteringRejectsWrongLanguages() {
        val dir = Files.createTempDirectory("sub-filter-reject").toFile()
        try {
            val az = dir.resolve("002 - Personnel Management.az.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\nSalam\n") }
            val en = dir.resolve("002 - Personnel Management.en.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\nHello\n") }
            val `is` = dir.resolve("002 - Personnel Management.is.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\nHallo\n") }
            val zh = dir.resolve("002 - Personnel Management.zh-Hant.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\n你好\n") }
            val arn = dir.resolve("002 - Personnel Management.arn.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\nMari\n") }

            val selected = SubtitleDownloader.selectBestMatchingSubtitleFiles(
                tempFiles = listOf(az, en, `is`, zh, arn),
                requestedLangQuery = "ar",
            )
            assertTrue("Must return empty instead of saving az/en/is/zh-Hant/arn when ar requested", selected.isEmpty())
            assertFalse(az.exists())
            assertFalse(en.exists())
            assertFalse(zh.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun testDeduplicatesMultipleVariantsPerSelectedLanguage() {
        val dir = Files.createTempDirectory("sub-filter-dedupe").toFile()
        try {
            val arOrig = dir.resolve("Lesson.ar-orig.srt").apply { writeText("orig") }
            val arSa = dir.resolve("Lesson.ar-SA.srt").apply { writeText("sa") }
            val arExact = dir.resolve("Lesson.ar.srt").apply { writeText("exact") }
            val en = dir.resolve("Lesson.en.srt").apply { writeText("en") }

            val arOnly = SubtitleDownloader.selectBestMatchingSubtitleFiles(
                tempFiles = listOf(arOrig, arSa, arExact, en),
                requestedLangQuery = "ar",
            )
            assertEquals(listOf("Lesson.ar.srt"), arOnly.map { it.name })

            val multi = SubtitleDownloader.selectBestMatchingSubtitleFiles(
                tempFiles = listOf(arOrig, arSa, arExact, en),
                requestedLangQuery = "ar,en",
            )
            assertEquals(listOf("Lesson.ar.srt", "Lesson.en.srt"), multi.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun testSubtagSpecificSelectionAndAllDeduplication() {
        assertTrue(LanguageMatcher.matchesLanguageTag("zh-Hant", "zh-Hant"))
        assertFalse(LanguageMatcher.matchesLanguageTag("zh-Hans", "zh-Hant"))
        assertFalse(LanguageMatcher.matchesLanguageTag("zh", "zh-Hant"))

        val dir = Files.createTempDirectory("sub-filter-all").toFile()
        try {
            val zhHans = dir.resolve("Lesson.zh-Hans.srt").apply { writeText("hans") }
            val zhHant = dir.resolve("Lesson.zh-Hant.srt").apply { writeText("hant") }
            val enOrig = dir.resolve("Lesson.en-orig.srt").apply { writeText("enorig") }
            val enExact = dir.resolve("Lesson.en.srt").apply { writeText("en") }

            val allDeduped = SubtitleDownloader.selectBestMatchingSubtitleFiles(
                tempFiles = listOf(zhHans, zhHant, enOrig, enExact),
                requestedLangQuery = "all",
            )
            val names = allDeduped.map { it.name }.toSet()
            assertTrue(names.contains("Lesson.zh-Hans.srt"))
            assertTrue(names.contains("Lesson.zh-Hant.srt"))
            assertTrue(names.contains("Lesson.en.srt"))
            assertFalse(names.contains("Lesson.en-orig.srt"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun testTranslatedTimedTextUrlSynthesisAndFallbackTracks() {
        val rawTimedText = "https://www.youtube.com/api/timedtext?v=abc123&lang=en&kind=asr&fmt=json3"
        val translatedAr = SubtitleDownloader.buildTranslatedTimedTextUrl(rawTimedText, "ar")
        assertTrue(translatedAr.contains("fmt=vtt"))
        assertTrue(translatedAr.contains("tlang=ar"))
        assertFalse(translatedAr.contains("fmt=json3"))

        val replacedTlang = SubtitleDownloader.buildTranslatedTimedTextUrl("$rawTimedText&tlang=fr", "ar")
        assertTrue(replacedTlang.contains("tlang=ar"))
        assertFalse(replacedTlang.contains("tlang=fr"))

        val videoInfo = com.junkfood.seal.util.VideoInfo(
            id = "abc123",
            title = "Pointers in C",
            automaticCaptions = mapOf(
                "en-orig" to listOf(com.junkfood.seal.util.SubtitleFormat(ext = "vtt", url = rawTimedText))
            ),
        )
        val fallbackFromInfo = SubtitleDownloader.buildTranslatedFallbackTracks(videoInfo, "ar,ar-orig,ar-.*")
        assertEquals(1, fallbackFromInfo.size)
        val arTrack = fallbackFromInfo.first()
        assertEquals("ar", arTrack.languageCode)
        assertTrue(arTrack.isAutomatic)
        assertTrue(arTrack.isTranslated)
        assertEquals(com.junkfood.seal.download.engine.subtitle.model.SubtitleSource.TRANSLATED, arTrack.source)
        assertTrue(arTrack.directUrl.orEmpty().contains("tlang=ar"))

        val discovered = listOf(
            com.junkfood.seal.download.engine.subtitle.model.SubtitleTrack(
                languageCode = "en",
                isAutomatic = true,
                isOriginal = true,
                formats = listOf(com.junkfood.seal.util.SubtitleFormat(ext = "srv3", url = rawTimedText)),
                source = com.junkfood.seal.download.engine.subtitle.model.SubtitleSource.AUTO_GENERATED,
                directUrl = rawTimedText,
            )
        )
        val fallbackFromTracks = SubtitleDownloader.buildTranslatedFallbackTracksFromTracks(discovered, "ar,ar-orig,ar-.*")
        assertEquals(1, fallbackFromTracks.size)
        assertEquals("ar", fallbackFromTracks.first().languageCode)
        assertTrue(fallbackFromTracks.first().directUrl.orEmpty().contains("tlang=ar"))
        assertTrue(fallbackFromTracks.first().directUrl.orEmpty().contains("fmt=vtt"))

        val mwebDiscoveryArgs =
            com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClientStrategy.buildExtractorArgs(
                clientChain = listOf(
                    com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClient.MWEB,
                    com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClient.WEB,
                    com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClient.TV_EMBED,
                ),
                skipTranslatedSubs = false,
            )
        assertEquals("youtube:player_client=mweb,web,tv_embedded", mwebDiscoveryArgs)
    }
}
