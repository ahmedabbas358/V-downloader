package com.junkfood.seal.download.engine.subtitle.download

import android.content.Context
import android.util.Log
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.util.FFmpegManager
import com.junkfood.seal.download.engine.builder.NetworkOptionBuilder
import com.junkfood.seal.download.engine.builder.OutputTemplateBuilder
import com.junkfood.seal.download.engine.builder.SubtitleOptionBuilder
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClient
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClientStrategy
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeCompatibility
import com.junkfood.seal.download.engine.subtitle.conversion.SubtitleConverter
import com.junkfood.seal.download.engine.subtitle.model.SubtitleFailure
import com.junkfood.seal.download.engine.subtitle.discovery.LanguageMatcher
import com.junkfood.seal.download.engine.subtitle.model.SubtitleOutputFormat
import com.junkfood.seal.download.engine.subtitle.model.SubtitleProgress
import com.junkfood.seal.download.engine.subtitle.model.SubtitleSource
import com.junkfood.seal.download.engine.subtitle.model.SubtitleTrack
import com.junkfood.seal.download.engine.subtitle.validation.SubtitleValidator
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.NOT_CONVERT
import com.junkfood.seal.util.PLAYLIST_NUMBERING
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.SUBTITLE_LANGUAGE
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * SubtitleDownloader
 *
 * Implements high-speed, multi-strategy downloading and stream-level extraction of subtitle tracks.
 * Key strategies:
 * 1. Direct CDN HTTP Streaming Download when format URLs are available (pooled OkHttpClient).
 * 2. Specialized yt-dlp execution (--skip-download, direct subtitle extraction) with client fallbacks.
 * 3. Atomic file writes and deep syntax validation.
 */
object SubtitleDownloader {

    private const val TAG = "SubtitleDownloader"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun downloadSelectedTracks(
        url: String,
        videoId: String,
        title: String = "",
        tracks: List<SubtitleTrack>,
        destinationDir: File,
        preferences: DownloadPreferences,
        clientChain: List<YoutubeClient> = YoutubeClientStrategy.getClientChainForAttempt(1),
        playlistIndex: Int = 0,
        appContext: Context = context,
        onProgress: (SubtitleProgress) -> Unit = {}
    ): Result<List<File>> = downloadTracks(
        url = url,
        videoId = videoId,
        tracks = tracks,
        destinationDir = destinationDir,
        preferences = preferences,
        title = title,
        playlistIndex = playlistIndex,
        appContext = appContext,
        clientChain = clientChain,
        onProgress = onProgress
    )

    /**
     * Downloads the specified subtitle tracks to the target directory.
     */
    suspend fun downloadTracks(
        url: String,
        videoId: String,
        tracks: List<SubtitleTrack>,
        destinationDir: File,
        preferences: DownloadPreferences,
        title: String = "",
        playlistIndex: Int = 0,
        appContext: Context = context,
        clientChain: List<YoutubeClient> = YoutubeClientStrategy.getClientChainForAttempt(1),
        onProgress: (SubtitleProgress) -> Unit = {}
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            if (tracks.isEmpty()) {
                throw SubtitleFailure.NoSubtitles
            }

            destinationDir.mkdirs()
            val tempWorkDir = File(appContext.cacheDir, "sub_temp_${videoId}_${UUID.randomUUID().toString().take(8)}")
            tempWorkDir.mkdirs()

            val downloadedValidFiles = mutableListOf<File>()
            val isOriginalFormat = preferences.convertSubtitle == NOT_CONVERT
            val configuredTargetFormat = SubtitleOutputFormat.fromExtension(
                SubtitleOptionBuilder.getConvertSubsValue(preferences.convertSubtitle)
            )
            val cleanBaseTitle = FileUtil.cleanFileName(title)
                .removePrefix("[Subtitles] ")
                .removePrefix("[Subtitle] ")
                .replace(Regex("""^\d{2,4}\s*-\s*"""), "")
                .trim()
                .ifBlank { "Video_$videoId" }

            val existingValidFiles =
                tracks.map { track ->
                    val checkFormat = if (isOriginalFormat) {
                        SubtitleOutputFormat.fromExtension(track.formats.firstOrNull()?.ext ?: "vtt")
                    } else {
                        configuredTargetFormat
                    }
                    val expectedName =
                        buildSafeSubtitleFileName(
                            baseTitle = cleanBaseTitle,
                            tempGeneratedName = "${videoId}.${track.languageCode}.${checkFormat.extension}",
                            targetFormat = checkFormat,
                            videoId = videoId,
                            source = track.source,
                            playlistIndex = playlistIndex,
                            includePlaylistNumbering = preferences.playlistNumbering,
                        )
                    val existingFile = File(destinationDir, expectedName)
                    if (!preferences.forceRedownload &&
                        existingFile.exists() &&
                        SubtitleValidator.validateFile(existingFile, checkFormat).isSuccess
                    ) {
                        existingFile
                    } else {
                        null
                    }
                }

            val missingTracks = tracks.filterIndexed { index, _ -> 
                existingValidFiles[index] == null 
            }
            
            val validFiles = existingValidFiles.filterNotNull().toMutableList()

            if (missingTracks.isEmpty()) {
                tempWorkDir.deleteRecursively()
                onProgress(SubtitleProgress.Completed(validFiles.size))
                return@runCatching validFiles
            }

            try {
                // 1. Attempt ultra-fast parallel Direct CDN HTTP Stream Download for any tracks that have URLs
                val directDownloadedTempFiles = mutableListOf<File>()
                val tracksWithUrls =
                    missingTracks.filter {
                        it.directUrl != null || it.formats.any { f -> f.url.isNotBlank() }
                    }
                val directSucceededTrackKeys = mutableSetOf<String>()

                if (tracksWithUrls.isNotEmpty()) {
                    onProgress(
                        SubtitleProgress.Downloading(
                            tracksWithUrls.joinToString(",") { it.languageCode },
                            0.5f,
                        )
                    )
                    val httpSemaphore = Semaphore(4)
                    val downloadedPairs =
                        coroutineScope {
                            tracksWithUrls
                                .map { track ->
                                    async {
                                        httpSemaphore.withPermit {
                                            val downloadedFile =
                                                downloadTrackDirectlyViaHttp(
                                                    track = track,
                                                    tempWorkDir = tempWorkDir,
                                                    videoId = videoId,
                                                    useCookies = preferences.cookies,
                                                )
                                            if (
                                                downloadedFile != null &&
                                                    SubtitleValidator.validateFile(downloadedFile).isSuccess
                                            ) {
                                                "${track.languageCode}_${track.source.name}" to downloadedFile
                                            } else {
                                                downloadedFile?.delete()
                                                null
                                            }
                                        }
                                    }
                                }
                                .awaitAll()
                        }
                    downloadedPairs.filterNotNull().forEach { (key, file) ->
                        directSucceededTrackKeys.add(key)
                        directDownloadedTempFiles.add(file)
                    }
                }

                val remainingMissingTracks =
                    missingTracks.filterNot { "${it.languageCode}_${it.source.name}" in directSucceededTrackKeys }
                val directDownloadSucceeded = remainingMissingTracks.isEmpty()

                var extractorOutput: String? = null

                // 2. Fallback to yt-dlp process ONLY for remaining tracks without successful direct HTTP download
                if (!directDownloadSucceeded) {
                    val rawTargetLangs = remainingMissingTracks.joinToString(",") { it.languageCode }
                    val targetLangs = buildSubLangsOption(rawTargetLangs)
                    val hasAutoTrack =
                        remainingMissingTracks.any {
                            it.source == SubtitleSource.AUTO_GENERATED ||
                                it.source == SubtitleSource.TRANSLATED
                        }
                    val hasManualTrack =
                        remainingMissingTracks.any {
                            it.source == SubtitleSource.MANUAL || it.source == SubtitleSource.UNKNOWN
                        }

                    onProgress(SubtitleProgress.Downloading(rawTargetLangs, 0.4f))

                    val request = YoutubeDLRequest(url).apply {
                        addOption("--skip-download")
                        addOption("--ignore-no-formats-error")
                        addOption("--no-check-formats")
                        addOption("--no-write-comments")
                        addOption("--no-playlist")
                        addOption("--no-mtime")
                        addOption("--force-overwrites")

                        if (hasManualTrack) addOption("--write-subs")
                        if (hasAutoTrack) addOption("--write-auto-subs")

                        addOption("--sub-langs", targetLangs)
                        addOption("--sub-format", "vtt/srt/best/ass/lrc/srv3/srv2/srv1")

                        // Client strategy (skip JS player/configs/HLS/DASH manifests)
                        val extractorArgs = YoutubeClientStrategy.buildExtractorArgs(
                            clientChain = clientChain,
                            skipTranslatedSubs = !preferences.autoTranslatedSubtitles,
                            subtitleOnly = true,
                        )
                        addOption("--extractor-args", extractorArgs)

                        // Network options
                        if (preferences.cookies) {
                            NetworkOptionBuilder.applyCookies(
                                request = this,
                                userAgentString = preferences.userAgentString,
                                appContext = appContext,
                                applyDefaultUserAgent = !YoutubeCompatibility.isYouTubeUrl(url),
                            )
                        }
                        if (preferences.proxy) {
                            NetworkOptionBuilder.applyProxy(this, preferences.proxyUrl)
                        }
                        NetworkOptionBuilder.applyNetworkResilience(this, preferences.forceIpv4, preferences.debug, isInfoFetch = true)

                        // Output to temp working directory in cacheDir
                        addOption("-P", tempWorkDir.absolutePath)
                        addOption("-o", OutputTemplateBuilder.BASENAME)
                    }

                    // Execute yt-dlp process
                    val processId = "sub_${videoId}_${System.currentTimeMillis()}"
                    val response = runCatching {
                        YoutubeDL.getInstance().execute(request, processId) { progress, _, text ->
                            onProgress(SubtitleProgress.Downloading(targetLangs, 0.4f + (progress / 100f) * 0.4f))
                        }
                    }.getOrElse { th ->
                        if (th is YoutubeDL.CanceledException) {
                            throw SubtitleFailure.Canceled
                        }
                        throw SubtitleFailure.fromThrowable(th)
                    }
                    extractorOutput = response.out
                }

                onProgress(SubtitleProgress.Validating("Validating downloaded files..."))

                // 2. Discover and Validate all generated subtitle files in temp dir
                val tempFiles = tempWorkDir.listFiles()?.filter { file ->
                    file.isFile && !file.name.endsWith(".part") && !file.name.endsWith(".ytdl") && !file.name.endsWith(".tmp")
                } ?: emptyList()

                if (tempFiles.isEmpty()) {
                    if (!preferences.forceRedownload) {
                        val existingFiles = findExistingSubtitleFiles(
                            destinationDir = destinationDir,
                            baseTitle = cleanBaseTitle,
                            videoId = videoId,
                            targetFormat = configuredTargetFormat,
                            requestedLanguages = preferences.subtitleLanguage,
                        )
                        if (existingFiles.isNotEmpty()) {
                            validFiles.addAll(existingFiles)
                            onProgress(SubtitleProgress.Completed(validFiles.size))
                            return@runCatching validFiles
                        }
                    }
                    val msg = extractorOutput?.let { " Output: $it" } ?: ""
                    throw SubtitleFailure.InvalidSubtitle("No subtitle files generated by extractor.$msg")
                }

                val targetLangQuery = missingTracks.joinToString(",") { it.languageCode }
                val effectiveTempFiles = selectBestMatchingSubtitleFiles(
                    tempFiles = tempFiles,
                    requestedLangQuery = targetLangQuery.ifBlank { preferences.subtitleLanguage },
                )

                if (effectiveTempFiles.isEmpty()) {
                    throw SubtitleFailure.NoSubtitles
                }

                for (tempFile in effectiveTempFiles) {
                    val fileTargetFormat = if (isOriginalFormat) {
                        SubtitleOutputFormat.fromExtension(tempFile.extension)
                    } else {
                        configuredTargetFormat
                    }

                    // Skip re-validating tempFile when it just came from validated direct HTTP download
                    val cameFromDirectHttp = directDownloadedTempFiles.any { it.name == tempFile.name }
                    if (!cameFromDirectHttp) {
                        val validationRes = SubtitleValidator.validateFile(tempFile)
                        if (validationRes.isFailure) {
                            val failure = validationRes.exceptionOrNull()
                            if (failure is SubtitleFailure) throw failure
                            throw SubtitleFailure.InvalidSubtitle("Validation failed: ${failure?.message}")
                        }
                    }

                    // Format Conversion if needed
                    val needsConversion =
                        !isOriginalFormat && SubtitleOutputFormat.fromExtension(tempFile.extension) != fileTargetFormat
                    val convertedFile = if (needsConversion) {
                        onProgress(SubtitleProgress.Converting(fileTargetFormat.extension))
                        val converted = SubtitleConverter.convert(tempFile, fileTargetFormat).getOrThrow()
                        SubtitleValidator.validateFile(converted, fileTargetFormat).getOrThrow()
                        converted
                    } else {
                        tempFile
                    }

                    // 3. Move atomically to final destination with safe sanitized filename
                    val finalFileName =
                        buildSafeSubtitleFileName(
                            baseTitle = cleanBaseTitle,
                            tempGeneratedName = convertedFile.name,
                            targetFormat = fileTargetFormat,
                            videoId = videoId,
                            source = findSourceForGeneratedFile(convertedFile, tracks),
                            playlistIndex = playlistIndex,
                            includePlaylistNumbering = preferences.playlistNumbering,
                        )
                    val finalFile = File(destinationDir, finalFileName)
                    val finalPartFile = File(destinationDir, "$finalFileName.part")

                    if (finalPartFile.exists()) {
                        finalPartFile.delete()
                    }
                    convertedFile.copyTo(finalPartFile, overwrite = true)

                    if (finalFile.exists()) {
                        finalFile.delete()
                    }
                    if (!finalPartFile.renameTo(finalFile)) {
                        finalPartFile.copyTo(finalFile, overwrite = true)
                        finalPartFile.delete()
                    }
                    SubtitleValidator.validateFile(finalFile, fileTargetFormat).getOrThrow()
                    convertedFile.delete()

                    downloadedValidFiles.add(finalFile)
                    validFiles.add(finalFile)
                }

                onProgress(SubtitleProgress.Completed(validFiles.size))
                validFiles
            } finally {
                // Ensure temporary work directory is cleanly deleted
                tempWorkDir.deleteRecursively()
            }
        }
    }

    private fun buildSubLangsOption(requestedLangs: String): String {
        return SubtitleOptionBuilder.buildSubLangsOption(requestedLangs)
    }

    /**
     * Direct fallback that executes yt-dlp directly without format parsing
     * to ensure 100% download reliability.
     */
    suspend fun downloadSubtitlesDirectly(
        url: String,
        videoId: String,
        title: String,
        destinationDir: File,
        preferences: DownloadPreferences,
        playlistIndex: Int = 0,
        appContext: Context = context,
        onProgress: (SubtitleProgress) -> Unit = {}
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            destinationDir.mkdirs()
            val tempWorkDir = File(appContext.cacheDir, "sub_direct_${videoId}_${UUID.randomUUID().toString().take(8)}")
            tempWorkDir.mkdirs()

            try {
                val rawLang = preferences.subtitleLanguage.trim().ifBlank { "all" }
                val subLangs = buildSubLangsOption(rawLang)
                val isOriginalFormat = preferences.convertSubtitle == NOT_CONVERT
                val targetFormatStr = SubtitleOptionBuilder.getConvertSubsValue(preferences.convertSubtitle)
                val configuredTargetFormat = SubtitleOutputFormat.fromExtension(targetFormatStr)

                onProgress(SubtitleProgress.Downloading(rawLang, 0.3f))

                val shouldWriteAutoSubs = preferences.autoSubtitle || preferences.autoTranslatedSubtitles

                fun buildDirectRequest(
                    clientChain: List<YoutubeClient>,
                    skipTranslated: Boolean = !preferences.autoTranslatedSubtitles,
                ): YoutubeDLRequest =
                    YoutubeDLRequest(url).apply {
                        addOption("--skip-download")
                        addOption("--ignore-no-formats-error")
                        addOption("--no-check-formats")
                        addOption("--no-write-comments")
                        addOption("--no-playlist")
                        addOption("--no-mtime")
                        addOption("--force-overwrites")
                        addOption("--write-subs")
                        if (shouldWriteAutoSubs) {
                            addOption("--write-auto-subs")
                        }
                        addOption("--sub-langs", subLangs)
                        addOption("--sub-format", "vtt/srt/best/ass/lrc/srv3/srv2/srv1")
                        // Prefer pure-Kotlin SubtitleConverter for SRT/VTT to avoid invoking FFmpeg inside yt-dlp
                        val requiresExternalConvert =
                            targetFormatStr.isNotEmpty() &&
                                configuredTargetFormat != SubtitleOutputFormat.SRT &&
                                configuredTargetFormat != SubtitleOutputFormat.VTT
                        if (requiresExternalConvert) {
                            addOption("--convert-subs", targetFormatStr)
                        }
                        addOption("--add-header", "Accept-Language: " + SubtitleOptionBuilder.buildAcceptLanguageHeader(rawLang))
                        addOption("--no-abort-on-error")
                        addOption("--ignore-errors")

                        val extractorArgs = YoutubeClientStrategy.buildExtractorArgs(
                            clientChain = clientChain,
                            skipTranslatedSubs = skipTranslated,
                            subtitleOnly = true,
                        )
                        addOption("--extractor-args", extractorArgs)

                        if (requiresExternalConvert) {
                            FFmpegManager.getFFmpegExecutable(appContext)?.let { ffmpegFile ->
                                addOption("--ffmpeg-location", ffmpegFile.absolutePath)
                            }
                        }

                        if (preferences.cookies) {
                            NetworkOptionBuilder.applyCookies(
                                request = this,
                                userAgentString = preferences.userAgentString,
                                appContext = appContext,
                                applyDefaultUserAgent = !YoutubeCompatibility.isYouTubeUrl(url),
                            )
                        }
                        if (preferences.proxy) {
                            NetworkOptionBuilder.applyProxy(this, preferences.proxyUrl)
                        }
                        NetworkOptionBuilder.applyNetworkResilience(this, preferences.forceIpv4, preferences.debug, isInfoFetch = true)

                        addOption("-P", tempWorkDir.absolutePath)
                        addOption("-o", OutputTemplateBuilder.BASENAME)
                    }

                val processId = "sub_direct_${videoId}_${System.currentTimeMillis()}"
                runCatching {
                    YoutubeDL.getInstance().execute(
                        buildDirectRequest(YoutubeClientStrategy.getClientChainForAttempt(1)),
                        processId
                    ) { progress, _, _ ->
                        onProgress(SubtitleProgress.Downloading(subLangs, 0.3f + (progress / 100f) * 0.5f))
                    }
                }.onFailure { th ->
                    if (th is YoutubeDL.CanceledException || th is kotlinx.coroutines.CancellationException) {
                        throw SubtitleFailure.Canceled
                    }
                    Log.w(TAG, "Primary direct subtitle extraction failed (${th.message}), continuing to client fallback...")
                }

                val cleanBaseTitle = FileUtil.cleanFileName(title)
                    .removePrefix("[Subtitles] ")
                    .removePrefix("[Subtitle] ")
                    .replace(Regex("""^\d{2,4}\s*-\s*"""), "")
                    .trim()
                    .ifBlank { "Video_$videoId" }

                var tempFiles = tempWorkDir.listFiles()?.filter { file ->
                    file.isFile && !file.name.endsWith(".part") && !file.name.endsWith(".ytdl") && !file.name.endsWith(".tmp") && file.length() > 10L
                } ?: emptyList()

                // Client-only fallback: prefer MWEB/TV/WEB_EMBEDDED (which expose YouTube auto-translated tlang tracks
                // without hitting the broken WEB webpage_client path), still preserving exact user-requested subLangs.
                if (tempFiles.isEmpty()) {
                    Log.d(TAG, "Primary client extraction returned 0 files for '$subLangs', retrying MWEB/TV/WEB_EMBEDDED client chain...")
                    val altProcessId = "sub_direct_alt_${videoId}_${System.currentTimeMillis()}"
                    val webCaptionChain = listOf(
                        YoutubeClient.MWEB,
                        YoutubeClient.TV_SAMSUNG,
                        YoutubeClient.TV_DOWNGRADED,
                        YoutubeClient.WEB_EMBEDDED,
                        YoutubeClient.DEFAULT,
                        YoutubeClient.EXCLUDE_WEB,
                    )
                    runCatching {
                        YoutubeDL.getInstance().execute(
                            buildDirectRequest(webCaptionChain, skipTranslated = !preferences.autoTranslatedSubtitles),
                            altProcessId,
                            null
                        )
                    }.onFailure { th ->
                        if (th is YoutubeDL.CanceledException || th is kotlinx.coroutines.CancellationException) {
                            throw SubtitleFailure.Canceled
                        }
                    }
                    tempFiles = tempWorkDir.listFiles()?.filter { file ->
                        file.isFile && !file.name.endsWith(".part") && !file.name.endsWith(".ytdl") && !file.name.endsWith(".tmp") && file.length() > 10L
                    } ?: emptyList()
                }

                // Strictly filter to requested languages and deduplicate to 1 best file per language.
                // Never fall back to saving unmatched languages if requested languages were unavailable.
                val deduplicatedTempFiles = selectBestMatchingSubtitleFiles(
                    tempFiles = tempFiles,
                    requestedLangQuery = rawLang,
                )

                if (deduplicatedTempFiles.isEmpty()) {
                    if (!preferences.forceRedownload) {
                        val existingFiles = findExistingSubtitleFiles(
                            destinationDir = destinationDir,
                            baseTitle = cleanBaseTitle,
                            videoId = videoId,
                            targetFormat = configuredTargetFormat,
                            requestedLanguages = rawLang,
                        )
                        if (existingFiles.isNotEmpty()) {
                            onProgress(SubtitleProgress.Completed(existingFiles.size))
                            return@runCatching existingFiles
                        }
                    }
                    throw SubtitleFailure.NoSubtitles
                }

                val downloadedFiles = mutableListOf<File>()
                val effectiveSource = if (shouldWriteAutoSubs) SubtitleSource.AUTO_GENERATED else SubtitleSource.MANUAL

                for (tempFile in deduplicatedTempFiles) {
                    val fileTargetFormat = if (isOriginalFormat) {
                        SubtitleOutputFormat.fromExtension(tempFile.extension)
                    } else {
                        configuredTargetFormat
                    }
                    val convertedFile = if (!isOriginalFormat && SubtitleOutputFormat.fromExtension(tempFile.extension) != fileTargetFormat) {
                        onProgress(SubtitleProgress.Converting(fileTargetFormat.extension))
                        SubtitleConverter.convert(tempFile, fileTargetFormat).getOrElse { tempFile }
                    } else {
                        tempFile
                    }

                    val finalFileName = buildSafeSubtitleFileName(
                        baseTitle = cleanBaseTitle,
                        tempGeneratedName = convertedFile.name,
                        targetFormat = fileTargetFormat,
                        videoId = videoId,
                        source = effectiveSource,
                        playlistIndex = playlistIndex,
                        includePlaylistNumbering = preferences.playlistNumbering,
                    )
                    val finalFile = File(destinationDir, finalFileName)
                    convertedFile.copyTo(finalFile, overwrite = true)
                    convertedFile.delete()
                    downloadedFiles.add(finalFile)
                }

                onProgress(SubtitleProgress.Completed(downloadedFiles.size))
                downloadedFiles
            } finally {
                tempWorkDir.deleteRecursively()
            }
        }
    }

    /**
     * Extracts the BCP-47 language suffix from a yt-dlp/subtitle filename (e.g. "title.zh-Hant.srt" -> "zh-Hant").
     */
    fun extractLanguageTagFromFileName(fileName: String): String? {
        return Regex("""\.([a-zA-Z]{2,3}(?:-[a-zA-Z0-9_]+)*)\.[a-zA-Z0-9]+$""")
            .find(fileName)
            ?.groupValues
            ?.get(1)
    }

    /**
     * Filters temporary downloaded subtitle files strictly against [requestedLangQuery] and deduplicates
     * variants down to at most one best file per requested language (or per distinct language when "all").
     *
     * When specific languages are requested and none match, returns an empty list rather than
     * leaking unrelated subtitle languages into the user's directory.
     */
    fun selectBestMatchingSubtitleFiles(
        tempFiles: List<File>,
        requestedLangQuery: String,
    ): List<File> {
        if (tempFiles.isEmpty()) return emptyList()

        val trimmedQuery = requestedLangQuery.trim()
        val rawQueries = trimmedQuery.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val isAll = trimmedQuery.isEmpty() ||
                trimmedQuery.equals("all", ignoreCase = true) ||
                rawQueries.any { it.equals("all", ignoreCase = true) }

        if (isAll) {
            return tempFiles
                .groupBy { file ->
                    val tag = extractLanguageTagFromFileName(file.name)?.lowercase(Locale.US)
                    when {
                        tag == null -> file.nameWithoutExtension.lowercase(Locale.US)
                        tag.startsWith("zh-hant") -> "zh-hant"
                        tag.startsWith("zh-hans") -> "zh-hans"
                        else -> tag.substringBefore('-')
                    }
                }
                .values
                .mapNotNull { langGroup -> rankBestSubtitleCandidate(langGroup, preferredExactTag = null) }
        }

        val matchedBuckets = linkedMapOf<Int, MutableList<File>>()
        val unmatchedFiles = mutableListOf<File>()

        for (file in tempFiles) {
            val fileLangTag = extractLanguageTagFromFileName(file.name)
            val matchedIndex = if (fileLangTag != null) {
                rawQueries.indexOfFirst { query ->
                    LanguageMatcher.matchesLanguageTag(fileLangTag, query)
                }
            } else {
                -1
            }

            if (matchedIndex >= 0) {
                matchedBuckets.getOrPut(matchedIndex) { mutableListOf() }.add(file)
            } else {
                unmatchedFiles.add(file)
            }
        }

        // Delete rejected temp files immediately so they can never be picked up later
        unmatchedFiles.forEach { file -> runCatching { file.delete() } }

        if (matchedBuckets.isEmpty()) {
            return emptyList()
        }

        return matchedBuckets.entries
            .sortedBy { it.key }
            .mapNotNull { (queryIdx, candidates) ->
                val normalizedQuery = LanguageMatcher.normalizeLangCode(rawQueries[queryIdx])
                rankBestSubtitleCandidate(candidates, preferredExactTag = normalizedQuery)
            }
    }

    private fun rankBestSubtitleCandidate(
        candidates: List<File>,
        preferredExactTag: String?,
    ): File? {
        return candidates.minByOrNull { file ->
            val tag = extractLanguageTagFromFileName(file.name)?.let { LanguageMatcher.normalizeLangCode(it) }.orEmpty()
            val isExactMatch = preferredExactTag != null && tag == preferredExactTag
            val isOrig = tag.endsWith("-orig") || file.name.contains("-orig", ignoreCase = true)
            val isAuto = file.name.contains(".auto.", ignoreCase = true) || file.name.contains("auto", ignoreCase = true)
            (if (isExactMatch) 0 else 200) +
                (if (isOrig) 100 else 0) +
                (if (isAuto) 50 else 0) +
                tag.length * 4 +
                file.name.length
        }
    }

    /**
     * Scans the target directory for any existing valid subtitle file matching this video.
     */
    fun findExistingSubtitleFiles(
        destinationDir: File,
        baseTitle: String,
        videoId: String,
        targetFormat: SubtitleOutputFormat,
        requestedLanguages: String = "",
    ): List<File> {
        if (!destinationDir.exists() || !destinationDir.isDirectory) return emptyList()
        val cleanTitle = FileUtil.cleanFileName(baseTitle)
            .removePrefix("[Subtitles] ")
            .removePrefix("[Subtitle] ")
            .replace(Regex("""^\d{2,4}\s*-\s*"""), "")
            .trim()
        val cleanTitleLower = cleanTitle.lowercase(Locale.US)
        val videoIdLower = videoId.lowercase(Locale.US)

        return destinationDir.listFiles()?.filter { f ->
            if (!f.isFile || f.length() < 10L) return@filter false
            val nameLower = f.name.lowercase(Locale.US)
            val ext = f.extension.lowercase(Locale.US)
            val isSubExt = ext == "srt" || ext == "vtt" || ext == "ass" || ext == "lrc" || ext == targetFormat.extension
            val matchesVideo = (videoIdLower.length >= 4 && nameLower.contains(videoIdLower)) ||
                    (cleanTitleLower.length >= 6 && nameLower.startsWith(cleanTitleLower))
            val matchesRequestedLang = if (requestedLanguages.isBlank() || requestedLanguages.equals("all", ignoreCase = true)) {
                true
            } else {
                val tag = extractLanguageTagFromFileName(f.name)
                tag != null && LanguageMatcher.matchesAnyLanguageTag(tag, requestedLanguages)
            }
            isSubExt && matchesVideo && matchesRequestedLang && SubtitleValidator.validateFile(f).isSuccess
        } ?: emptyList()
    }

    /**
     * Generates a safe, non-traversing, sanitized filename for the subtitle file.
     */
    fun buildSafeSubtitleFileName(
        baseTitle: String,
        tempGeneratedName: String,
        targetFormat: SubtitleOutputFormat,
        videoId: String = "",
        source: SubtitleSource = SubtitleSource.UNKNOWN,
        playlistIndex: Int = 0,
        includePlaylistNumbering: Boolean = false,
    ): String {
        // Extract language suffix from generated temp file name (e.g., "title.ar.srt" -> ".ar")
        val langSuffix = extractLanguageTagFromFileName(tempGeneratedName)?.let { ".$it" } ?: ""

        val cleanTitle = FileUtil.cleanFileName(baseTitle)
            .removePrefix("[Subtitles] ")
            .removePrefix("[Subtitle] ")
            .replace(Regex("""[/\\:*?"<>|]"""), "_")
            .replace("..", "_")
            .replace(Regex("""^\d{2,4}\s*-\s*"""), "")
            .trim()
            .ifBlank { "Video_${videoId.ifBlank { "subtitle" }}" }

        val shouldNumber = includePlaylistNumbering && playlistIndex > 0
        val indexPrefix = if (shouldNumber) {
            "%03d - ".format(Locale.US, playlistIndex)
        } else {
            ""
        }

        return "$indexPrefix$cleanTitle$langSuffix.${targetFormat.extension}"
    }

    private fun findSourceForGeneratedFile(
        file: File,
        tracks: List<SubtitleTrack>,
    ): SubtitleSource {
        val name = file.name.lowercase(Locale.US)
        return tracks.firstOrNull { track ->
            val lang = track.languageCode.lowercase(Locale.US)
            name.contains(".$lang.") || name.contains(".$lang-") || name.contains("-$lang.")
        }?.source ?: tracks.firstOrNull()?.source ?: SubtitleSource.UNKNOWN
    }

    fun buildTranslatedTimedTextUrl(sourceTimedTextUrl: String, targetLang: String): String {
        val cleanTarget = targetLang.trim()
        val withFmt = if (sourceTimedTextUrl.contains("fmt=", ignoreCase = true)) {
            sourceTimedTextUrl.replace(Regex("""fmt=[^&]+""", RegexOption.IGNORE_CASE), "fmt=vtt")
        } else {
            val sep = if (sourceTimedTextUrl.contains('?')) '&' else '?'
            "$sourceTimedTextUrl${sep}fmt=vtt"
        }
        return if (withFmt.contains("tlang=", ignoreCase = true)) {
            withFmt.replace(Regex("""tlang=[^&]+""", RegexOption.IGNORE_CASE), "tlang=$cleanTarget")
        } else {
            val sep = if (withFmt.contains('?')) '&' else '?'
            "$withFmt${sep}tlang=$cleanTarget"
        }
    }

    /**
     * Synthesizes on-the-fly YouTube auto-translated [SubtitleTrack]s from available manual or
     * automatic timedtext tracks when YouTube offers auto-translation for a requested language
     * (e.g. translating an English course's captions to "ar") even if the pre-listed track map omitted it.
     */
    fun buildTranslatedFallbackTracks(
        videoInfo: com.junkfood.seal.util.VideoInfo,
        requestedLangs: String,
    ): List<SubtitleTrack> {
        val targetCodes = parseTargetLanguageCodes(requestedLangs)
        if (targetCodes.isEmpty()) return emptyList()

        // Prefer manual source timedtext track first, then original/English ASR timedtext track, then any ASR track.
        val sourceCandidates = sequence {
            videoInfo.subtitles.entries.sortedBy { if (it.key.startsWith("en", true)) 0 else 1 }.forEach {
                yield(it.key to it.value)
            }
            videoInfo.automaticCaptions.entries
                .sortedWith(
                    compareBy<Map.Entry<String, List<com.junkfood.seal.util.SubtitleFormat>>> {
                        if (it.value.any { f -> f.url.contains("tlang=", ignoreCase = true) }) 2
                        else if (it.key.endsWith("-orig", ignoreCase = true) || it.key.startsWith("en", ignoreCase = true)) 0
                        else 1
                    }.thenBy { it.key.length }
                )
                .forEach { yield(it.key to it.value) }
        }

        val timedTextEntry = sourceCandidates.firstOrNull { (_, formats) ->
            formats.any { it.url.contains("timedtext", ignoreCase = true) }
        } ?: return emptyList()

        val sourceFormat = timedTextEntry.second.firstOrNull { it.url.contains("timedtext", ignoreCase = true) }
            ?: return emptyList()
        return synthesizeTranslatedTracks(
            sourceLang = timedTextEntry.first,
            sourceUrl = sourceFormat.url,
            baseFormat = sourceFormat,
            targetCodes = targetCodes,
        )
    }

    /**
     * Synthesizes YouTube auto-translated [SubtitleTrack]s from an already-discovered track list
     * (e.g. playlist items whose initial VideoInfo lacked track maps until on-demand discovery ran).
     */
    fun buildTranslatedFallbackTracksFromTracks(
        tracks: List<SubtitleTrack>,
        requestedLangs: String,
    ): List<SubtitleTrack> {
        val targetCodes = parseTargetLanguageCodes(requestedLangs)
        if (targetCodes.isEmpty()) return emptyList()

        val bestSource = tracks
            .asSequence()
            .mapNotNull { track ->
                val fmt = track.formats.firstOrNull { it.url.contains("timedtext", ignoreCase = true) }
                val rawUrl = fmt?.url ?: track.directUrl?.takeIf { it.contains("timedtext", ignoreCase = true) }
                if (rawUrl.isNullOrBlank()) null else Triple(track, fmt, rawUrl)
            }
            .sortedWith(
                compareBy<Triple<SubtitleTrack, com.junkfood.seal.util.SubtitleFormat?, String>> { (track, _, url) ->
                    when {
                        !track.isAutomatic && !track.isTranslated && !url.contains("tlang=", ignoreCase = true) -> 0
                        !track.isTranslated && !url.contains("tlang=", ignoreCase = true) -> 1
                        else -> 2
                    }
                }.thenBy { (track, _, _) ->
                    when {
                        track.isOriginal || track.languageCode.endsWith("-orig", ignoreCase = true) -> 0
                        track.languageCode.startsWith("en", ignoreCase = true) -> 1
                        else -> 2
                    }
                }.thenBy { (track, _, _) -> track.languageCode.length }
            )
            .firstOrNull() ?: return emptyList()

        return synthesizeTranslatedTracks(
            sourceLang = bestSource.first.languageCode,
            sourceUrl = bestSource.third,
            baseFormat = bestSource.second,
            targetCodes = targetCodes,
        )
    }

    private fun parseTargetLanguageCodes(requestedLangs: String): List<String> {
        val trimmed = requestedLangs.trim()
        if (trimmed.isEmpty() || trimmed.equals("all", ignoreCase = true) || trimmed.equals("none", ignoreCase = true)) {
            return emptyList()
        }
        return trimmed.split(',')
            .mapNotNull { token ->
                val raw = token.trim()
                if (raw.isEmpty() || raw.equals("all", ignoreCase = true) || raw.startsWith("^") || raw.contains("orig")) {
                    null
                } else {
                    val base = raw.substringBefore('*').trimEnd('.', '-', '_').trim()
                    if (base.isEmpty()) null else LanguageMatcher.normalizeLangCode(base)
                }
            }
            .distinct()
    }

    private fun synthesizeTranslatedTracks(
        sourceLang: String,
        sourceUrl: String,
        baseFormat: com.junkfood.seal.util.SubtitleFormat?,
        targetCodes: List<String>,
    ): List<SubtitleTrack> =
        targetCodes.map { targetLang ->
            val translatedUrl = buildTranslatedTimedTextUrl(sourceUrl, targetLang)
            val synthesizedFormat = (baseFormat ?: com.junkfood.seal.util.SubtitleFormat(ext = "vtt", url = translatedUrl))
                .copy(ext = "vtt", url = translatedUrl)
            SubtitleTrack(
                languageCode = targetLang,
                languageName = targetLang,
                originalLanguageCode = LanguageMatcher.getBaseLanguageCode(sourceLang),
                isAutomatic = true,
                isTranslated = true,
                isOriginal = false,
                formats = listOf(synthesizedFormat),
                source = SubtitleSource.TRANSLATED,
                directUrl = translatedUrl,
            )
        }

    private suspend fun downloadTrackDirectlyViaHttp(
        track: SubtitleTrack,
        tempWorkDir: File,
        videoId: String,
        useCookies: Boolean = false,
    ): File? {
        val vttFormat = track.formats.firstOrNull { it.ext == "vtt" || it.url.contains("fmt=vtt") }
        val anyFormat = track.formats.firstOrNull { it.url.isNotBlank() }
        val rawUrl = vttFormat?.url ?: anyFormat?.url ?: track.directUrl ?: return null

        val targetUrl = if (rawUrl.contains("timedtext") && !rawUrl.contains("fmt=vtt")) {
            if (rawUrl.contains("fmt=")) {
                rawUrl.replace(Regex("""fmt=(?:srv\d|json3|ttml)"""), "fmt=vtt")
            } else {
                val sep = if (rawUrl.contains('?')) '&' else '?'
                "$rawUrl${sep}fmt=vtt"
            }
        } else {
            rawUrl
        }
        val ext = if (targetUrl.contains("fmt=vtt") || targetUrl.endsWith(".vtt")) "vtt" else (vttFormat?.ext ?: anyFormat?.ext ?: "vtt")
        val partFile = File(tempWorkDir, "${videoId}.${track.languageCode}.${ext}.part")
        val tempFile = File(tempWorkDir, "${videoId}.${track.languageCode}.${ext}")
        val cookieHeader =
            if (useCookies) {
                runCatching { android.webkit.CookieManager.getInstance()?.getCookie(targetUrl) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            } else {
                null
            }

        val requestBuilder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", NetworkOptionBuilder.MODERN_BROWSER_USER_AGENT)
            .header("Accept-Language", SubtitleOptionBuilder.buildAcceptLanguageHeader(track.languageCode))
        if (targetUrl.contains("youtube.com", ignoreCase = true) || targetUrl.contains("youtu.be", ignoreCase = true)) {
            requestBuilder
                .header("Referer", "https://www.youtube.com/")
                .header("Origin", "https://www.youtube.com")
        }
        if (!cookieHeader.isNullOrBlank()) {
            requestBuilder.header("Cookie", cookieHeader)
        }
        val httpRequest = requestBuilder.build()

        for (attempt in 1..2) {
            var shouldRetry = false
            try {
                httpClient.newCall(httpRequest).execute().use { response ->
                    val code = response.code
                    if (response.isSuccessful) {
                        val body = response.body ?: return null
                        partFile.delete()
                        body.byteStream().use { input ->
                            partFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                        if (partFile.exists() && partFile.length() > 20L && partFile.renameTo(tempFile)) {
                            return tempFile
                        }
                        partFile.delete()
                        tempFile.delete()
                        return null
                    }
                    Log.w(TAG, "Direct HTTP subtitle download HTTP $code for ${track.languageCode} (attempt $attempt)")
                    shouldRetry = (code == 429 || code >= 500) && attempt < 2
                }
            } catch (e: Exception) {
                partFile.delete()
                Log.w(TAG, "Direct HTTP subtitle download failed for ${track.languageCode} (attempt $attempt): ${e.message}")
                shouldRetry = attempt < 2
            }
            if (shouldRetry) {
                delay(300L)
            }
        }
        return null
    }
}
