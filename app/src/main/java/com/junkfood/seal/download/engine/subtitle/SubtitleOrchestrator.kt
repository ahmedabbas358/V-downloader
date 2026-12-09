package com.junkfood.seal.download.engine.subtitle

import com.junkfood.seal.download.engine.builder.SubtitleOptionBuilder
import com.junkfood.seal.download.engine.subtitle.discovery.LanguageMatcher
import com.junkfood.seal.download.engine.subtitle.model.SubtitleDiscoveryResult
import com.junkfood.seal.download.engine.subtitle.model.SubtitleDownloadResult
import com.junkfood.seal.download.engine.subtitle.model.SubtitleFailure
import com.junkfood.seal.download.engine.subtitle.model.SubtitleProgress
import com.junkfood.seal.download.engine.subtitle.model.SubtitleSource
import com.junkfood.seal.download.engine.subtitle.model.SubtitleTrack
import com.junkfood.seal.download.engine.subtitle.model.SubtitleTypePolicy
import com.junkfood.seal.download.engine.subtitle.model.SubtitleDownloadKey
import com.junkfood.seal.download.engine.subtitle.runtime.SubtitleTaskRegistry
import com.junkfood.seal.download.engine.subtitle.provider.SubtitleProvider
import com.junkfood.seal.download.engine.subtitle.provider.YouTubeSubtitleProvider
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeCompatibility
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.SUBTITLE_LANGUAGE
import com.junkfood.seal.util.VideoInfo
import java.io.File

/**
 * SubtitleOrchestrator is the central coordinator managing the full subtitle lifecycle:
 * Discovery → Language Matching → Target Track Selection → Coordinated Download → Validation → Conversion → Storage.
 */
class SubtitleOrchestrator(
    private val youtubeProvider: SubtitleProvider = YouTubeSubtitleProvider()
) {

    /**
     * Executes the complete subtitle download lifecycle for a given video.
     */
    suspend fun executeSubtitlePipeline(
        url: String,
        videoInfo: VideoInfo? = null,
        preferences: DownloadPreferences,
        destinationDir: File,
        playlistIndex: Int = 0,
        onProgress: (SubtitleProgress) -> Unit = {}
    ): SubtitleDownloadResult {
        val startTime = System.currentTimeMillis()
        val videoId = videoInfo?.id ?: YoutubeCompatibility.extractVideoId(url) ?: "video"
        val resolvedTitle = videoInfo?.title ?: preferences.newTitle

        val rawLang = preferences.subtitleLanguage.ifBlank {
            com.junkfood.seal.util.SUBTITLE_LANGUAGE.getString().ifBlank { "all" }
        }
        val allowAutoFallback = preferences.autoSubtitle || preferences.autoTranslatedSubtitles

        // 0. Fast-path helper to match and download from a SubtitleInventory via pooled OkHttp
        suspend fun resolveAndDownloadFromTracks(
            tracks: List<SubtitleTrack>,
            prefs: DownloadPreferences,
        ): Pair<Boolean, SubtitleDownloadResult.Success?> {
            if (tracks.isEmpty()) return false to null
            val directMatched = LanguageMatcher.matchTracks(
                requestedLangs = rawLang,
                availableTracks = tracks,
                policy = SubtitleTypePolicy.ANY,
                allowAutoCaptions = allowAutoFallback || prefs.autoSubtitle,
                allowTranslatedSubtitles = allowAutoFallback || prefs.autoTranslatedSubtitles,
            )
            val matchedTracks =
                if (
                    allowAutoFallback &&
                        !rawLang.equals("all", ignoreCase = true) &&
                        !rawLang.equals("none", ignoreCase = true)
                ) {
                    val requestedTokens =
                        rawLang.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    val missingTokens =
                        requestedTokens.filter { req ->
                            directMatched.none { LanguageMatcher.matchesAnyLanguageTag(it.languageCode, req) }
                        }
                    if (missingTokens.isNotEmpty()) {
                        val fallbackTracks =
                            com.junkfood.seal.download.engine.subtitle.download.SubtitleDownloader
                                .buildTranslatedFallbackTracksFromTracks(
                                    tracks,
                                    missingTokens.joinToString(","),
                                )
                        (directMatched + fallbackTracks).distinctBy { it.languageCode }
                    } else {
                        directMatched
                    }
                } else {
                    directMatched
                }

            if (matchedTracks.isEmpty()) return false to null
            val providerRes = youtubeProvider.downloadTracks(
                url = url,
                videoId = videoId,
                tracks = matchedTracks,
                destinationDir = destinationDir,
                preferences = prefs,
                videoTitle = resolvedTitle,
                playlistIndex = playlistIndex,
                onProgress = onProgress,
            )
            val success =
                if (providerRes is SubtitleDownloadResult.Success && providerRes.downloadedFiles.isNotEmpty()) {
                    providerRes
                } else {
                    null
                }
            return true to success
        }

        var discoveryHadAuthoritativeTracks = false
        var matchedAnyFromDiscovery = false

        // 1. Check existing precomputed VideoInfo OR in-memory SubtitleCache before spawning yt-dlp
        if (videoInfo != null && (videoInfo.subtitles.isNotEmpty() || videoInfo.automaticCaptions.isNotEmpty())) {
            val inventory = com.junkfood.seal.download.engine.subtitle.discovery.SubtitleDiscovery.discoverInventory(videoInfo)
            com.junkfood.seal.download.engine.subtitle.cache.SubtitleCache.put(videoId, inventory)
            discoveryHadAuthoritativeTracks = inventory.isNotEmpty()
            val (hadMatches, success) = resolveAndDownloadFromTracks(inventory.allTracks, preferences)
            matchedAnyFromDiscovery = hadMatches
            if (success != null) return success
        } else if (!preferences.forceRedownload) {
            val cached = com.junkfood.seal.download.engine.subtitle.cache.SubtitleCache.get(videoId)
            if (cached != null && cached.isNotEmpty()) {
                discoveryHadAuthoritativeTracks = true
                val (hadMatches, success) = resolveAndDownloadFromTracks(cached.allTracks, preferences)
                matchedAnyFromDiscovery = hadMatches
                if (success != null) return success
            }
        }

        // 2. For YouTube URLs without pre-discovered tracks, run ONE fast discovery + parallel OkHttp download
        //    instead of multiple cascading yt-dlp extraction passes.
        if (!discoveryHadAuthoritativeTracks && YoutubeCompatibility.isYouTubeUrl(url)) {
            onProgress(SubtitleProgress.Downloading(rawLang.ifBlank { "ar,en" }, 0.25f))
            val discoveryPrefs = preferences.copy(
                autoSubtitle = preferences.autoSubtitle || allowAutoFallback,
                autoTranslatedSubtitles = preferences.autoTranslatedSubtitles || allowAutoFallback,
            )
            val discoveryRes = youtubeProvider.discover(
                url = url,
                preferences = discoveryPrefs,
                videoInfo = null,
                bypassCache = false,
            )
            if (discoveryRes is SubtitleDiscoveryResult.Success) {
                discoveryHadAuthoritativeTracks = discoveryRes.inventory.isNotEmpty()
                val (hadMatches, success) = resolveAndDownloadFromTracks(discoveryRes.inventory.allTracks, discoveryPrefs)
                matchedAnyFromDiscovery = hadMatches
                if (success != null) return success
            }
        }

        // Short-circuit immediately when authoritative discovery already proved zero matching tracks exist
        if (discoveryHadAuthoritativeTracks && !matchedAnyFromDiscovery) {
            return SubtitleDownloadResult.Failure(SubtitleFailure.NoSubtitles)
        }

        // 3. Direct Fallback Execution (covers non-YouTube extractors or direct HTTP failures)
        onProgress(SubtitleProgress.Downloading(rawLang.ifBlank { "ar,en" }, 0.45f))
        val directRes = com.junkfood.seal.download.engine.subtitle.download.SubtitleDownloader.downloadSubtitlesDirectly(
            url = url,
            videoId = videoId,
            title = resolvedTitle,
            destinationDir = destinationDir,
            preferences = preferences,
            playlistIndex = playlistIndex,
            onProgress = onProgress,
        )

        val directFiles = directRes.getOrNull()
        if (!directFiles.isNullOrEmpty()) {
            return SubtitleDownloadResult.Success(
                downloadedFiles = directFiles,
                tracks = emptyList(),
                executionTimeMs = System.currentTimeMillis() - startTime,
            )
        }

        // 3. Check if subtitle files already exist in destination (unless forced re-download)
        if (!preferences.forceRedownload) {
            val targetFormat = com.junkfood.seal.download.engine.subtitle.model.SubtitleOutputFormat.fromExtension(
                SubtitleOptionBuilder.getConvertSubsValue(preferences.convertSubtitle)
            )
            val existingFiles = com.junkfood.seal.download.engine.subtitle.download.SubtitleDownloader.findExistingSubtitleFiles(
                destinationDir, resolvedTitle, videoId, targetFormat
            )
            if (existingFiles.isNotEmpty()) {
                onProgress(SubtitleProgress.Completed(existingFiles.size))
                return SubtitleDownloadResult.Success(
                    downloadedFiles = existingFiles,
                    tracks = emptyList(),
                    executionTimeMs = System.currentTimeMillis() - startTime
                )
            }
        }

        val err = directRes.exceptionOrNull()
        val failure = if (err is SubtitleFailure) err else (err?.let { SubtitleFailure.fromThrowable(it) } ?: SubtitleFailure.NoSubtitles)
        return SubtitleDownloadResult.Failure(failure)
    }

    /**
     * Discovers all available subtitle tracks for inspection.
     */
    suspend fun discoverTracks(
        url: String,
        preferences: DownloadPreferences,
        videoInfo: VideoInfo? = null
    ): SubtitleDiscoveryResult {
        return youtubeProvider.discover(url, preferences, videoInfo)
    }
}
