package com.junkfood.seal.download.engine.builder

import android.content.Context
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClient
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeCompatibility
import com.junkfood.seal.util.CONVERT_M4A
import com.junkfood.seal.util.CONVERT_MP3
import com.junkfood.seal.util.CONVERT_OPUS
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import com.junkfood.seal.util.FFmpegManager
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.FileUtil.getArchiveFile
import com.junkfood.seal.util.FileUtil.getConfigFile
import com.junkfood.seal.util.FileUtil.getSdcardTempDir
import com.junkfood.seal.util.VideoInfo
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.util.Locale

/**
 * DownloadCommandBuilder
 *
 * Master orchestrator for building yt-dlp commands. Coordinates specialized sub-builders:
 * - [FormatSelectorBuilder]: Audio/video format selectors with guaranteed audio merging
 * - [SubtitleOptionBuilder]: Subtitle formats, languages, auto-captions
 * - [OutputTemplateBuilder]: Output paths, directory prefixes, playlist numbering
 * - [NetworkOptionBuilder]: Cookies, proxy, aria2c, network resilience
 */
object DownloadCommandBuilder {

    private const val CROP_ARTWORK_COMMAND =
        """--ppa "ffmpeg: -c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"""""

    /**
     * Builds a yt-dlp request for fetching video or playlist information.
     */
    fun buildInfoFetchRequest(
        url: String,
        preferences: DownloadPreferences,
        playlistIndex: Int? = null,
        isFlatPlaylist: Boolean = false,
        youtubeClientChain: List<com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClient>? = null,
        applyPresetFormatSelector: Boolean = false,
    ): YoutubeDLRequest {
        val normalizedUrl = com.junkfood.seal.util.SocialMediaUrlNormalizer.normalizeUrl(url)
        val request = YoutubeDLRequest(normalizedUrl)
        with(request) {
            addOption("-o", OutputTemplateBuilder.BASENAME)
            applyInfoFetchModeOptions(
                request = this,
                normalizedUrl = normalizedUrl,
                downloadPlaylist = preferences.downloadPlaylist,
                playlistIndex = playlistIndex,
                isFlatPlaylist = isFlatPlaylist,
            )

            if (preferences.skipDownload) {
                addOption("--ignore-no-formats-error")
                addOption("--no-check-formats")
                addOption("--no-write-comments")
            }
            buildInfoFetchFormatOptions(preferences, applyPresetFormatSelector).forEach { (flag, value) ->
                if (value != null) addOption(flag, value) else addOption(flag)
            }

            if (preferences.restrictFilenames) {
                addOption("--restrict-filenames")
            }

            // Apply platform-specific resilience, browser headers & extractor args
            // Always skip manual-to-translated subtitle cross-products during metadata JSON dumps;
            // original/ASR captions and translationLanguages remain intact and much faster.
            NetworkOptionBuilder.applySocialMediaOptions(
                request = this,
                url = normalizedUrl,
                userAgentString = preferences.userAgentString,
                acceptLanguage = preferences.subtitleLanguage,
                skipTranslatedSubs = true,
                youtubeClientChain = youtubeClientChain,
                subtitleOnly = preferences.skipDownload && !isFlatPlaylist,
                isFlatPlaylist = isFlatPlaylist,
            )

            if (preferences.cookies) {
                NetworkOptionBuilder.applyCookies(
                    request = this,
                    userAgentString = preferences.userAgentString,
                    applyDefaultUserAgent = !YoutubeCompatibility.isYouTubeUrl(normalizedUrl),
                )
            }
            if (preferences.proxy) {
                NetworkOptionBuilder.applyProxy(this, preferences.proxyUrl)
            }
            NetworkOptionBuilder.applyNetworkResilience(
                request = this,
                forceIpv4 = preferences.forceIpv4,
                debug = preferences.debug,
                isInfoFetch = true,
                isPlaylistFetch = isFlatPlaylist,
            )
        }
        return request
    }

    internal fun buildInfoFetchFormatOptions(
        preferences: DownloadPreferences,
        applyPresetFormatSelector: Boolean,
        maxHeightCap: Int =
            com.junkfood.seal.billing.EntitlementRuntimeBridge.maxVideoHeightCap(),
    ): List<Pair<String, String?>> = buildList {
        if (preferences.skipDownload || !applyPresetFormatSelector) return@buildList
        if (preferences.extractAudio) {
            if (preferences.formatIdString.isNotEmpty()) {
                add("-f" to preferences.formatIdString)
            } else {
                add("-f" to "bestaudio/best")
                val audioSorter = FormatSelectorBuilder.toAudioFormatSorter(preferences)
                val resolvedSorter =
                    if (preferences.formatSorting && preferences.sortingFields.isNotEmpty()) {
                        preferences.sortingFields
                    } else {
                        audioSorter
                    }
                if (resolvedSorter.isNotEmpty()) {
                    add("-S" to resolvedSorter)
                }
            }
        } else {
            val formatSelector =
                FormatSelectorBuilder.buildFormatSelector(preferences, maxHeightCap)
            if (formatSelector.isNotEmpty()) {
                add("-f" to formatSelector)
            }
            val sorter = FormatSelectorBuilder.toFormatSorter(preferences, maxHeightCap)
            val resolvedSorter =
                if (preferences.formatSorting && preferences.sortingFields.isNotEmpty()) {
                    preferences.sortingFields
                } else {
                    sorter
                }
            if (resolvedSorter.isNotEmpty()) {
                add("-S" to resolvedSorter)
            }
        }
    }

    /**
     * Resolves the ordered list of metadata flags for yt-dlp info fetches.
     */
    internal fun buildInfoFetchModeOptions(
        normalizedUrl: String,
        downloadPlaylist: Boolean,
        playlistIndex: Int? = null,
        isFlatPlaylist: Boolean = false,
    ): List<Pair<String, Any?>> {
        val isDirectSingleVideo = normalizedUrl.contains("watch?v=", ignoreCase = true) ||
                normalizedUrl.contains("youtu.be/", ignoreCase = true) ||
                normalizedUrl.contains("/shorts/", ignoreCase = true) ||
                normalizedUrl.contains("/live/", ignoreCase = true) ||
                normalizedUrl.contains("/embed/", ignoreCase = true) ||
                normalizedUrl.contains("/v/", ignoreCase = true) ||
                normalizedUrl.contains("/reel/", ignoreCase = true) ||
                normalizedUrl.contains("/p/", ignoreCase = true)

        val isPlaylistUrl = !isDirectSingleVideo && (
                downloadPlaylist ||
                    (normalizedUrl.contains("list=", ignoreCase = true) &&
                        !normalizedUrl.contains("watch?v=", ignoreCase = true)) ||
                    normalizedUrl.contains("/playlist", ignoreCase = true)
                )
        return buildList {
            if (isFlatPlaylist) {
                add("--flat-playlist" to null)
                add("--dump-single-json" to null)
                if (downloadPlaylist || !isDirectSingleVideo) {
                    add("--yes-playlist" to null)
                }
            } else if (playlistIndex != null) {
                add("--playlist-items" to playlistIndex)
                add("--dump-json" to null)
            } else if (isPlaylistUrl) {
                add("--playlist-items" to 1)
                add("--dump-json" to null)
            } else {
                add("--dump-single-json" to null)
                add("--no-playlist" to null)
            }
        }
    }

    /**
     * Applies playlist vs. single-video metadata flags for yt-dlp info fetches.
     */
    internal fun applyInfoFetchModeOptions(
        request: YoutubeDLRequest,
        normalizedUrl: String,
        downloadPlaylist: Boolean,
        playlistIndex: Int? = null,
        isFlatPlaylist: Boolean = false,
    ) {
        val options = buildInfoFetchModeOptions(
            normalizedUrl = normalizedUrl,
            downloadPlaylist = downloadPlaylist,
            playlistIndex = playlistIndex,
            isFlatPlaylist = isFlatPlaylist,
        )
        with(request) {
            options.forEach { (flag, value) ->
                when (value) {
                    is Int -> addOption(flag, value)
                    is String -> addOption(flag, value)
                    null -> addOption(flag)
                }
            }
        }
    }

    /**
     * Builds the complete yt-dlp request for executing a download.
     */
    fun buildDownloadRequest(
        url: String,
        videoInfo: VideoInfo,
        preferences: DownloadPreferences,
        isAudioDownload: Boolean,
        playlistItem: Int = 0,
        playlistUrl: String = "",
        fallbackPlaylistTitle: String = "",
        isFallback: Boolean = false,
        appContext: Context = context,
        youtubeClientChain: List<YoutubeClient>? = null,
    ): YoutubeDLRequest {
        val normalizedUrl = com.junkfood.seal.util.SocialMediaUrlNormalizer.normalizeUrl(url)
        val request = YoutubeDLRequest(normalizedUrl)
        val pathBuilder = StringBuilder()
        val outputBuilder = StringBuilder()

        with(request) {
            addOption("--no-mtime")
            addOption("--no-part")
            // CRITICAL: --newline forces yt-dlp to output one line per callback call,
            // enabling reliable "Destination:" path discovery in the progress callback.
            addOption("--newline")
            // NOTE: --force-overwrites intentionally removed — it silently bypasses existing
            // files and confuses path discovery. Playlist numbering handles conflicts instead.

            if (preferences.skipDownload) {
                addOption("--skip-download")
            }

            // Platform-specific options, browser headers & extractor args
            NetworkOptionBuilder.applySocialMediaOptions(
                request = this,
                url = normalizedUrl,
                userAgentString = preferences.userAgentString,
                appContext = appContext,
                acceptLanguage = preferences.subtitleLanguage,
                skipTranslatedSubs = !preferences.autoTranslatedSubtitles,
                youtubeClientChain = youtubeClientChain,
                subtitleOnly = preferences.skipDownload,
            )

            // Network & Cookies
            if (preferences.cookies) {
                NetworkOptionBuilder.applyCookies(
                    request = this,
                    userAgentString = preferences.userAgentString,
                    appContext = appContext,
                    applyDefaultUserAgent = !YoutubeCompatibility.isYouTubeUrl(normalizedUrl),
                )
            }
            if (preferences.proxy) {
                NetworkOptionBuilder.applyProxy(this, preferences.proxyUrl)
            }
            NetworkOptionBuilder.applyNetworkResilience(this, preferences.forceIpv4, preferences.debug)
            NetworkOptionBuilder.applyDownloaderAcceleration(this, preferences.aria2c, preferences.concurrentFragments)

            if (preferences.restrictFilenames) {
                addOption("--restrict-filenames")
            }

            if (preferences.forceRedownload) {
                addOption("--force-overwrites")
            } else if (preferences.useDownloadArchive) {
                addOption("--download-archive", appContext.getArchiveFile().absolutePath)
            }

            // Attach on-device FFmpeg binary location for merging audio and embedding subtitles
            FFmpegManager.getFFmpegExecutable(appContext)?.let { ffmpegFile ->
                addOption("--ffmpeg-location", ffmpegFile.absolutePath)
            }

            if (preferences.rateLimit && preferences.maxDownloadRate.isNotBlank()) {
                addOption("-r", "${preferences.maxDownloadRate}K")
            }

            // Playlist / single video setup: only emit --yes-playlist --playlist-items if URL is a playlist URL
            val isDirectSingleVideo =
                normalizedUrl.contains("watch?v=", ignoreCase = true) ||
                    normalizedUrl.contains("youtu.be/", ignoreCase = true) ||
                    normalizedUrl.contains("/shorts/", ignoreCase = true) ||
                    normalizedUrl.contains("/live/", ignoreCase = true) ||
                    normalizedUrl.contains("/embed/", ignoreCase = true) ||
                    normalizedUrl.contains("/v/", ignoreCase = true)
            val isPlaylistTargetUrl =
                playlistItem > 0 &&
                    !isDirectSingleVideo &&
                    (normalizedUrl.contains("list=", ignoreCase = true) ||
                        normalizedUrl.contains("/playlist", ignoreCase = true))
            if (isPlaylistTargetUrl) {
                addOption("--yes-playlist")
                addOption("--playlist-items", playlistItem)
            } else {
                addOption("--no-playlist")
            }
            // Target download directory (handles playlist subdirectories named after the playlist)
            val targetDir = OutputTemplateBuilder.resolveTargetDirectory(
                preferences = preferences,
                isAudioDownload = isAudioDownload,
                playlistItem = playlistItem,
                fallbackPlaylistTitle = fallbackPlaylistTitle,
                videoPlaylistTitle = if (playlistItem > 0) videoInfo.playlist else null,
                videoInfo = videoInfo,
                taskUrl = playlistUrl
            )
            pathBuilder.append(targetDir.absolutePath)

            // Subdirectory by extractor is already resolved by OutputTemplateBuilder.resolveTargetDirectory
            if (!targetDir.exists()) targetDir.mkdirs()

            if (preferences.sdcard) {
                val tempDir = appContext.getSdcardTempDir(videoInfo.id)
                tempDir.mkdirs()
                addOption("-P", tempDir.absolutePath)
            } else {
                val downloadDir = java.io.File(pathBuilder.toString())
                if (!downloadDir.exists()) {
                    downloadDir.mkdirs()
                }
                addOption("-P", pathBuilder.toString())
            }

            // Media-specific options
            if (isAudioDownload) {
                applyAudioOptions(this, preferences, videoInfo.id, playlistUrl, appContext)
            } else {
                applyVideoOptions(this, preferences)
            }

            if (!preferences.skipDownload && preferences.sponsorBlock) {
                addOption("--sponsorblock-remove", preferences.sponsorBlockCategory)
            }

            if (!preferences.skipDownload && preferences.createThumbnail) {
                addOption("--write-thumbnail")
                addOption("--convert-thumbnails", "png")
            }

            if (!preferences.skipDownload) {
                preferences.videoClips.forEach {
                    addOption(
                        "--download-sections",
                        "*${it.start.toInt()}-${it.end.toInt()}",
                    )
                }
            }

            if (preferences.debug) {
                addOption("-v")
            }

            val outputTemplate =
                if (preferences.newTitle.isNotBlank()) {
                    val trimmed = preferences.newTitle.trim()
                    if (trimmed.contains("%(")) {
                        trimmed
                    } else {
                        val sanitized = com.junkfood.seal.util.FileUtil.cleanFileName(trimmed)
                        if (sanitized.isNotBlank()) "$sanitized.%(ext)s"
                        else OutputTemplateBuilder.buildOutputTemplate(preferences, playlistItem, isFallback)
                    }
                } else {
                    OutputTemplateBuilder.buildOutputTemplate(preferences, playlistItem, isFallback)
                }
            addOption("-o", outputTemplate)
        }

        return request
    }

    /**
     * Applies all video-specific options to the request.
     */
    @JvmOverloads
    fun applyVideoOptions(
        request: YoutubeDLRequest,
        preferences: DownloadPreferences,
        maxHeightCap: Int =
            com.junkfood.seal.billing.EntitlementRuntimeBridge.maxVideoHeightCap(),
    ): YoutubeDLRequest = request.apply {
        if (preferences.skipDownload) {
            addOption("--skip-download")
            val subOpts = SubtitleOptionBuilder.buildForSubtitleOnlyDownload(
                subtitleLanguage = preferences.subtitleLanguage,
                convertSubtitle = preferences.convertSubtitle,
                autoSubtitle = preferences.autoSubtitle,
                autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
            )
            applySubtitleOptions(this, subOpts)
            return@apply
        }

        preferences.run {
            addOption("--add-metadata")
            addOption("--no-embed-info-json")

            // Format selection with guaranteed audio merge & tier ceiling
            val formatSelector =
                FormatSelectorBuilder.buildFormatSelector(preferences, maxHeightCap)
            if (formatSelector.isNotEmpty()) {
                addOption("-f", formatSelector)
                if (mergeAudioStream && maxHeightCap !in 1..4320) {
                    addOption("--audio-multistreams")
                }
            }
            val sorter = FormatSelectorBuilder.toFormatSorter(preferences, maxHeightCap)
            applyFormatSorter(request, preferences, sorter)

            val effectiveMkv = mergeToMkv || embedSubtitle

            // Subtitle options
            if (downloadSubtitle || embedSubtitle) {
                val subOpts = SubtitleOptionBuilder.buildForMediaWithSubtitles(
                    subtitleLanguage = subtitleLanguage,
                    convertSubtitle = convertSubtitle,
                    autoSubtitle = autoSubtitle,
                    autoTranslatedSubtitles = autoTranslatedSubtitles,
                    embedSubtitle = embedSubtitle,
                )
                applySubtitleOptions(
                    request = this@apply,
                    options = subOpts,
                    isMkv = effectiveMkv,
                    keepSubtitle = keepSubtitle,
                )
            }

            // Container format (remux to MKV when embedding soft-subs to avoid mov_text codec failures)
            if (effectiveMkv) {
                addOption("--remux-video", "mkv")
                addOption("--merge-output-format", "mkv")
            } else {
                addOption("--merge-output-format", "mp4/mkv")
            }

            if (embedThumbnail) {
                addOption("--embed-thumbnail")
            }

            if (videoClips.isEmpty()) {
                addOption("--embed-chapters")
            }
        }
    }

    /**
     * Applies all audio-specific options to the request.
     */
    fun applyAudioOptions(
        request: YoutubeDLRequest,
        preferences: DownloadPreferences,
        id: String = "",
        playlistUrl: String = "",
        appContext: Context = context,
    ): YoutubeDLRequest = request.apply {
        if (preferences.skipDownload) {
            addOption("--skip-download")
            val subOpts = SubtitleOptionBuilder.buildForSubtitleOnlyDownload(
                subtitleLanguage = preferences.subtitleLanguage,
                convertSubtitle = preferences.convertSubtitle,
                autoSubtitle = preferences.autoSubtitle,
                autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
            )
            applySubtitleOptions(this, subOpts)
            return@apply
        }

        preferences.run {
            addOption("-x")

            if (downloadSubtitle) {
                val subOpts = SubtitleOptionBuilder.buildForMediaWithSubtitles(
                    subtitleLanguage = subtitleLanguage,
                    convertSubtitle = convertSubtitle,
                    autoSubtitle = autoSubtitle,
                    autoTranslatedSubtitles = autoTranslatedSubtitles,
                    embedSubtitle = false,
                )
                applySubtitleOptions(this@apply, subOpts)
            }

            if (formatIdString.isNotEmpty()) {
                addOption("-f", formatIdString)
                if (mergeAudioStream) {
                    addOption("--audio-multistreams")
                }
            } else {
                addOption("-f", "bestaudio/best")
                val audioSorter = FormatSelectorBuilder.toAudioFormatSorter(preferences)
                applyFormatSorter(this@apply, preferences, audioSorter)
            }

            if (convertAudio) {
                when (audioConvertFormat) {
                    CONVERT_MP3 -> addOption("--audio-format", "mp3")
                    CONVERT_M4A -> addOption("--audio-format", "m4a")
                    CONVERT_OPUS -> addOption("--audio-format", "opus")
                }
            }

            if (embedMetadata) {
                addOption("--embed-metadata")
                addOption("--embed-thumbnail")
                addOption("--convert-thumbnails", "jpg")

                if (cropArtwork && id.isNotEmpty()) {
                    val configFile = appContext.getConfigFile(id)
                    FileUtil.writeContentToFile(CROP_ARTWORK_COMMAND, configFile)
                    addOption("--config", configFile.absolutePath)
                }
            }

            addOption("--parse-metadata", "%(release_year,upload_date)s:%(meta_date)s")
            if (playlistUrl.isNotEmpty()) {
                addOption("--parse-metadata", "%(album,playlist,title)s:%(meta_album)s")
                addOption("--parse-metadata", "%(track_number,playlist_index)d:%(meta_track)s")
            } else {
                addOption("--parse-metadata", "%(album,title)s:%(meta_album)s")
            }
        }
    }

    /**
     * Builds request for custom command templates.
     */
    fun buildCustomCommandRequest(
        urlList: List<String>,
        template: CommandTemplate,
        preferences: DownloadPreferences,
        appContext: Context = context,
    ): YoutubeDLRequest {
        val request = YoutubeDLRequest(urlList)
        with(request) {
            preferences.commandDirectory.takeIf { it.isNotEmpty() }?.let { addOption("-P", it) }
            addOption("--newline")
            if (preferences.aria2c) {
                NetworkOptionBuilder.applyDownloaderAcceleration(this, true, preferences.concurrentFragments)
            }
            if (preferences.forceRedownload) {
                addOption("--force-overwrites")
            } else if (preferences.useDownloadArchive) {
                addOption("--download-archive", appContext.getArchiveFile().absolutePath)
            }
            if (preferences.restrictFilenames) {
                addOption("--restrict-filenames")
            }
            addOption(
                "--config-locations",
                FileUtil.writeContentToFile(template.template, appContext.getConfigFile()).absolutePath,
            )
            FFmpegManager.getFFmpegExecutable(appContext)?.let { ffmpegFile ->
                addOption("--ffmpeg-location", ffmpegFile.absolutePath)
            }
            if (preferences.cookies) {
                NetworkOptionBuilder.applyCookies(this, preferences.userAgentString, appContext)
            }
        }
        return request
    }

    private fun applySubtitleOptions(
        request: YoutubeDLRequest,
        options: SubtitleOptionBuilder.SubtitleOptions,
        isMkv: Boolean = true,
        keepSubtitle: Boolean = false,
    ) {
        if (options.writeSubs) request.addOption("--write-subs")
        if (options.writeAutoSubs) request.addOption("--write-auto-subs")
        if (options.subLangs.isNotEmpty()) request.addOption("--sub-langs", options.subLangs)
        if (options.subFormat.isNotEmpty()) request.addOption("--sub-format", options.subFormat)
        // If user wants to keep external subtitle files alongside embedded subtitles,
        // skip yt-dlp --embed-subs (which deletes external files) and let PostDownloadCoordinator mux cleanly via FFmpeg.
        if (options.embedSubs && !keepSubtitle) {
            request.addOption("--embed-subs")
            val fmt = if (isMkv) {
                if (options.convertSubs.equals("lrc", ignoreCase = true)) "srt" else options.convertSubs
            } else {
                "srt"
            }
            if (fmt.isNotEmpty()) {
                request.addOption("--convert-subs", fmt)
            }
        } else if (options.convertSubs.isNotEmpty()) {
            val fmt = if (options.embedSubs && options.convertSubs.equals("lrc", ignoreCase = true)) "srt" else options.convertSubs
            request.addOption("--convert-subs", fmt)
        }
        request.addOption("--no-abort-on-error")
        request.addOption("--ignore-errors")
    }

    private fun applyFormatSorter(
        request: YoutubeDLRequest,
        preferences: DownloadPreferences,
        sorter: String,
    ) {
        if (preferences.formatSorting && preferences.sortingFields.isNotEmpty()) {
            request.addOption("-S", preferences.sortingFields)
        } else if (sorter.isNotEmpty()) {
            request.addOption("-S", sorter)
        }
    }
}
