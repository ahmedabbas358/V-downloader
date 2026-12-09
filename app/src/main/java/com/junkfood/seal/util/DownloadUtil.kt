package com.junkfood.seal.util

import android.media.MediaCodecList
import android.os.Build
import android.util.Log
import androidx.annotation.CheckResult
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.CustomCommandRunner
import com.junkfood.seal.CustomCommandRunner.onProcessEnded
import com.junkfood.seal.CustomCommandRunner.onProcessStarted
import com.junkfood.seal.CustomCommandRunner.onTaskEnded
import com.junkfood.seal.CustomCommandRunner.onTaskError
import com.junkfood.seal.CustomCommandRunner.onTaskStarted
import com.junkfood.seal.CustomCommandRunner.toNotificationId
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.download.engine.DownloadTaskExecutor
import com.junkfood.seal.download.engine.builder.DownloadCommandBuilder
import com.junkfood.seal.download.engine.builder.FormatSelectorBuilder
import com.junkfood.seal.download.engine.builder.NetworkOptionBuilder
import com.junkfood.seal.download.engine.builder.OutputTemplateBuilder
import com.junkfood.seal.download.engine.postprocess.PostDownloadCoordinator
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClientStrategy
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeCompatibility
import com.junkfood.seal.ui.page.settings.network.Cookie
import com.junkfood.seal.util.FileUtil.getConfigFile
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object DownloadUtil {

    private val jsonFormat =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

    private const val TAG = "DownloadUtil"

    const val BASENAME = OutputTemplateBuilder.BASENAME
    const val EXTENSION = OutputTemplateBuilder.EXTENSION
    const val OUTPUT_TEMPLATE_DEFAULT = OutputTemplateBuilder.OUTPUT_TEMPLATE_DEFAULT
    const val OUTPUT_TEMPLATE_ID = OutputTemplateBuilder.OUTPUT_TEMPLATE_ID

    @CheckResult
    fun getPlaylistOrVideoInfo(
        playlistURL: String,
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
        taskKey: String = playlistURL,
    ): Result<YoutubeDLInfo> {
        ToastUtil.makeToastSuspend(context.getString(R.string.fetching_playlist_info))
        val request = DownloadCommandBuilder.buildInfoFetchRequest(
            url = playlistURL,
            preferences = downloadPreferences,
            playlistIndex = null,
            isFlatPlaylist = true,
        )
        var lastResult: Result<YoutubeDLInfo> =
            Result.failure(IllegalStateException("Failed to fetch playlist info"))
        for (attempt in 1..2) {
            val attemptKey = if (attempt == 1) taskKey else "${taskKey}_r$attempt"
            val attemptRes = YoutubeDL.runCatching {
                val rawOut = execute(request, attemptKey).out.trim()
                val playlistInfo = runCatching {
                    jsonFormat.decodeFromString<PlaylistResult>(rawOut)
                }.recoverCatching {
                    val firstLine = rawOut.lineSequence().firstOrNull { it.isNotBlank() } ?: rawOut
                    jsonFormat.decodeFromString<PlaylistResult>(firstLine)
                }.getOrThrow()

                if (playlistInfo.type != "playlist") {
                    runCatching {
                        jsonFormat.decodeFromString<VideoInfo>(rawOut)
                    }.recoverCatching {
                        val firstLine = rawOut.lineSequence().firstOrNull { it.isNotBlank() } ?: rawOut
                        jsonFormat.decodeFromString<VideoInfo>(firstLine)
                    }.getOrThrow()
                } else {
                    // Preserve index alignment while normalizing channel tabs or nested playlist URLs
                    playlistInfo
                }
            }
            if (attemptRes.isSuccess) return attemptRes
            lastResult = attemptRes
            val th = attemptRes.exceptionOrNull()
            if (th is YoutubeDL.CanceledException || th is kotlinx.coroutines.CancellationException) {
                return attemptRes
            }
            if (attempt < 2) {
                Thread.sleep(500L)
            }
        }
        return lastResult
    }

    @CheckResult
    fun fetchVideoInfoFromUrl(
        url: String,
        playlistIndex: Int? = null,
        taskKey: String? = null,
        preferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
        applyPresetFormatSelector: Boolean = false,
    ): Result<VideoInfo> {
        val request = DownloadCommandBuilder.buildInfoFetchRequest(
            url = url,
            preferences = preferences,
            playlistIndex = playlistIndex,
            isFlatPlaylist = false,
            applyPresetFormatSelector = applyPresetFormatSelector,
        )

        val result = runCatching {
            val response: YoutubeDLResponse =
                YoutubeDL.getInstance().execute(request, taskKey, null)
            val rawOutput = response.out.trim()

            // 1. Try decoding directly as single VideoInfo
            val decodedInfo = runCatching {
                jsonFormat.decodeFromString<VideoInfo>(rawOutput)
            }.recoverCatching {
                // If single parse failed, try first line (NDJSON)
                val firstLine = rawOutput.lineSequence().firstOrNull { it.isNotBlank() } ?: rawOutput
                jsonFormat.decodeFromString<VideoInfo>(firstLine)
            }.getOrThrow()

            // 2. If it's a playlist wrapper (common with Instagram Reels/Carousels/Posts), unwrap the first entry
            val effectiveInfo = if (decodedInfo.formats.isNullOrEmpty() && !decodedInfo.entries.isNullOrEmpty()) {
                val firstEntry = decodedInfo.entries.first()
                firstEntry.copy(
                    title = firstEntry.title.ifEmpty { decodedInfo.title },
                    thumbnail = firstEntry.thumbnail ?: decodedInfo.thumbnail,
                    webpageUrl = firstEntry.webpageUrl ?: decodedInfo.webpageUrl ?: url,
                    originalUrl = firstEntry.originalUrl ?: decodedInfo.originalUrl ?: url,
                    uploader = firstEntry.uploader ?: decodedInfo.uploader,
                )
            } else {
                decodedInfo
            }

            // 3. Fallback format synthesizer: if formats list is still null/empty but direct stream URL or basic video fields exist
            if (effectiveInfo.formats.isNullOrEmpty() && (!effectiveInfo.url.isNullOrEmpty() || !effectiveInfo.requestedFormats.isNullOrEmpty())) {
                val fallbackFormats = mutableListOf<Format>()
                effectiveInfo.requestedFormats?.let { fallbackFormats.addAll(it) }
                if (fallbackFormats.isEmpty() && !effectiveInfo.url.isNullOrEmpty()) {
                    fallbackFormats.add(
                        Format(
                            formatId = effectiveInfo.formatId ?: "default",
                            formatNote = effectiveInfo.formatNote ?: "Source Video",
                            ext = effectiveInfo.ext.ifBlank { "mp4" },
                            url = effectiveInfo.url,
                            vcodec = effectiveInfo.vcodec ?: "h264",
                            acodec = effectiveInfo.acodec ?: "aac",
                            width = effectiveInfo.width,
                            height = effectiveInfo.height,
                            fps = effectiveInfo.fps,
                            fileSize = effectiveInfo.fileSize,
                            fileSizeApprox = effectiveInfo.fileSizeApprox,
                        )
                    )
                }
                if (fallbackFormats.isNotEmpty()) {
                    effectiveInfo.copy(formats = fallbackFormats)
                } else {
                    effectiveInfo
                }
            } else {
                effectiveInfo
            }
        }

        if (result.isFailure) {
            val th = result.exceptionOrNull()
            val msg = th?.message.orEmpty()
            val isRequestedFormatError = msg.contains("Requested format", ignoreCase = true)
            val shouldRetryWithFallbackClients =
                th !is YoutubeDL.CanceledException &&
                    th !is kotlinx.coroutines.CancellationException &&
                    (
                        (YoutubeCompatibility.isYouTubeUrl(url) &&
                            (msg.contains("Video is private", ignoreCase = true) ||
                                msg.contains("Private video", ignoreCase = true) ||
                                msg.contains("Sign in", ignoreCase = true) ||
                                msg.contains("Precondition check failed", ignoreCase = true) ||
                                msg.contains("Failed to extract", ignoreCase = true) ||
                                msg.contains("403", ignoreCase = true) ||
                                isRequestedFormatError)) ||
                            (applyPresetFormatSelector && isRequestedFormatError)
                    )
            if (shouldRetryWithFallbackClients) {
                // Step 1: retry with fallback client chain while STILL honoring the user's preset format selector
                val shouldKeepPreset = applyPresetFormatSelector && YoutubeCompatibility.isYouTubeUrl(url)
                val fallbackRequest = DownloadCommandBuilder.buildInfoFetchRequest(
                    url = url,
                    preferences = preferences,
                    playlistIndex = playlistIndex,
                    isFlatPlaylist = false,
                    youtubeClientChain =
                        if (YoutubeCompatibility.isYouTubeUrl(url)) {
                            YoutubeClientStrategy.getFallbackClientChain()
                        } else {
                            null
                        },
                    applyPresetFormatSelector = shouldKeepPreset,
                )
                fun decodeInfoResponse(rawOutRaw: String): VideoInfo {
                    val rawOutput = rawOutRaw.trim()
                    val decodedInfo = runCatching {
                        jsonFormat.decodeFromString<VideoInfo>(rawOutput)
                    }.recoverCatching {
                        val firstLine = rawOutput.lineSequence().firstOrNull { it.isNotBlank() } ?: rawOutput
                        jsonFormat.decodeFromString<VideoInfo>(firstLine)
                    }.getOrThrow()
                    return if (decodedInfo.formats.isNullOrEmpty() && !decodedInfo.entries.isNullOrEmpty()) {
                        val firstEntry = decodedInfo.entries.first()
                        firstEntry.copy(
                            title = firstEntry.title.ifEmpty { decodedInfo.title },
                            thumbnail = firstEntry.thumbnail ?: decodedInfo.thumbnail,
                            webpageUrl = firstEntry.webpageUrl ?: decodedInfo.webpageUrl ?: url,
                            originalUrl = firstEntry.originalUrl ?: decodedInfo.originalUrl ?: url,
                            uploader = firstEntry.uploader ?: decodedInfo.uploader,
                        )
                    } else {
                        decodedInfo
                    }
                }
                val fallbackResult = runCatching {
                    val response = YoutubeDL.getInstance().execute(fallbackRequest, taskKey, null)
                    decodeInfoResponse(response.out)
                }
                if (fallbackResult.isSuccess) {
                    return fallbackResult
                }

                // Step 2: if preset selector still failed with "Requested format", inspect formats cleanly without preset -f
                if (isRequestedFormatError && shouldKeepPreset) {
                    val relaxedRequest = DownloadCommandBuilder.buildInfoFetchRequest(
                        url = url,
                        preferences = preferences,
                        playlistIndex = playlistIndex,
                        isFlatPlaylist = false,
                        youtubeClientChain = YoutubeClientStrategy.getFallbackClientChain(),
                        applyPresetFormatSelector = false,
                    )
                    val relaxedResult = runCatching {
                        val response = YoutubeDL.getInstance().execute(relaxedRequest, taskKey, null)
                        decodeInfoResponse(response.out)
                    }
                    if (relaxedResult.isSuccess) {
                        return relaxedResult
                    }
                }
            }
        }

        return result
    }

    @Serializable
    data class DownloadPreferences(
        val skipDownload: Boolean,
        val extractAudio: Boolean,
        val createThumbnail: Boolean,
        val downloadPlaylist: Boolean,
        val playlistNumbering: Boolean,
        val subdirectoryExtractor: Boolean,
        val subdirectoryPlaylistTitle: Boolean,
        val commandDirectory: String,
        val downloadSubtitle: Boolean,
        val embedSubtitle: Boolean,
        val keepSubtitle: Boolean,
        val subtitleLanguage: String,
        val autoSubtitle: Boolean,
        val autoTranslatedSubtitles: Boolean,
        val convertSubtitle: Int,
        val concurrentFragments: Int,
        val sponsorBlock: Boolean,
        val sponsorBlockCategory: String,
        val cookies: Boolean,
        val aria2c: Boolean,
        val useCustomAudioPreset: Boolean,
        val audioFormat: Int,
        val audioQuality: Int,
        val convertAudio: Boolean,
        val formatSorting: Boolean,
        val sortingFields: String,
        val audioConvertFormat: Int,
        val videoFormat: Int,
        val formatIdString: String,
        val videoResolution: Int,
        val privateMode: Boolean,
        val rateLimit: Boolean,
        val maxDownloadRate: String,
        val privateDirectory: Boolean,
        val cropArtwork: Boolean,
        val sdcard: Boolean,
        val sdcardUri: String,
        val embedThumbnail: Boolean,
        val videoClips: List<VideoClip>,
        val splitByChapter: Boolean,
        val debug: Boolean,
        val proxy: Boolean,
        val proxyUrl: String,
        val newTitle: String,
        val userAgentString: String,
        val outputTemplate: String,
        val useDownloadArchive: Boolean,
        val embedMetadata: Boolean,
        val restrictFilenames: Boolean,
        val supportAv1HardwareDecoding: Boolean,
        val forceIpv4: Boolean,
        val mergeAudioStream: Boolean,
        val mergeToMkv: Boolean,
        val forceRedownload: Boolean = false,
    ) {
        companion object {
            val EMPTY =
                DownloadPreferences(
                    skipDownload = false,
                    extractAudio = false,
                    createThumbnail = false,
                    downloadPlaylist = false,
                    playlistNumbering = false,
                    subdirectoryExtractor = false,
                    subdirectoryPlaylistTitle = false,
                    commandDirectory = "",
                    downloadSubtitle = false,
                    embedSubtitle = false,
                    keepSubtitle = false,
                    subtitleLanguage = "",
                    autoSubtitle = false,
                    autoTranslatedSubtitles = false,
                    convertSubtitle = 0,
                    concurrentFragments = 0,
                    sponsorBlock = false,
                    sponsorBlockCategory = "",
                    cookies = false,
                    aria2c = false,
                    audioFormat = 0,
                    audioQuality = 0,
                    convertAudio = false,
                    formatSorting = false,
                    sortingFields = "",
                    audioConvertFormat = 0,
                    videoFormat = 0,
                    formatIdString = "",
                    videoResolution = 0,
                    privateMode = false,
                    rateLimit = false,
                    maxDownloadRate = "",
                    privateDirectory = false,
                    cropArtwork = false,
                    sdcard = false,
                    sdcardUri = "",
                    embedThumbnail = false,
                    videoClips = emptyList(),
                    splitByChapter = false,
                    debug = false,
                    proxy = false,
                    proxyUrl = "",
                    newTitle = "",
                    userAgentString = "",
                    outputTemplate = "",
                    useDownloadArchive = false,
                    embedMetadata = false,
                    restrictFilenames = false,
                    supportAv1HardwareDecoding = false,
                    forceIpv4 = false,
                    mergeAudioStream = false,
                    mergeToMkv = false,
                    useCustomAudioPreset = false,
                    forceRedownload = false,
                )

            fun createFromPreferences(): DownloadPreferences {
                val downloadSubtitle = SUBTITLE.getBoolean()
                val embedSubtitle = EMBED_SUBTITLE.getBoolean()
                val isSubtitleMode = PreferenceUtil.getDownloadType() == DownloadType.Subtitle
                return DownloadPreferences(
                    skipDownload = isSubtitleMode,
                    extractAudio = EXTRACT_AUDIO.getBoolean(),
                    createThumbnail = THUMBNAIL.getBoolean(),
                    downloadPlaylist = PLAYLIST.getBoolean(),
                    playlistNumbering = PLAYLIST_NUMBERING.getBoolean(),
                    subdirectoryExtractor = SUBDIRECTORY_EXTRACTOR.getBoolean(),
                    subdirectoryPlaylistTitle = SUBDIRECTORY_PLAYLIST_TITLE.getBoolean(),
                    commandDirectory = COMMAND_DIRECTORY.getString(),
                    downloadSubtitle = downloadSubtitle,
                    embedSubtitle = embedSubtitle,
                    keepSubtitle = KEEP_SUBTITLE_FILES.getBoolean(),
                    subtitleLanguage = SUBTITLE_LANGUAGE.getString(),
                    autoSubtitle = AUTO_SUBTITLE.getBoolean(),
                    autoTranslatedSubtitles = AUTO_TRANSLATED_SUBTITLES.getBoolean(),
                    convertSubtitle = CONVERT_SUBTITLE.getInt(),
                    concurrentFragments = CONCURRENT.getInt(),
                    sponsorBlock = SPONSORBLOCK.getBoolean(),
                    sponsorBlockCategory = PreferenceUtil.getSponsorBlockCategories(),
                    cookies = COOKIES.getBoolean(),
                    aria2c = ARIA2C.getBoolean(),
                    useCustomAudioPreset = USE_CUSTOM_AUDIO_PRESET.getBoolean(),
                    audioFormat = AUDIO_FORMAT.getInt(),
                    audioQuality = AUDIO_QUALITY.getInt(),
                    convertAudio = AUDIO_CONVERT.getBoolean(),
                    formatSorting = FORMAT_SORTING.getBoolean(),
                    sortingFields = SORTING_FIELDS.getString(),
                    audioConvertFormat = PreferenceUtil.getAudioConvertFormat(),
                    videoFormat = PreferenceUtil.getVideoFormat(),
                    formatIdString = "",
                    videoResolution = PreferenceUtil.getVideoResolution(),
                    privateMode = PRIVATE_MODE.getBoolean(),
                    rateLimit = RATE_LIMIT.getBoolean(),
                    maxDownloadRate = PreferenceUtil.getMaxDownloadRate(),
                    privateDirectory = PRIVATE_DIRECTORY.getBoolean(),
                    cropArtwork = CROP_ARTWORK.getBoolean(),
                    sdcard = SDCARD_DOWNLOAD.getBoolean(),
                    sdcardUri = SDCARD_URI.getString(),
                    embedThumbnail = EMBED_THUMBNAIL.getBoolean(),
                    videoClips = emptyList(),
                    splitByChapter = false,
                    debug = DEBUG.getBoolean(),
                    proxy = PROXY.getBoolean(),
                    proxyUrl = PROXY_URL.getString(),
                    newTitle = "",
                    userAgentString =
                        USER_AGENT_STRING.run { if (USER_AGENT.getBoolean()) getString() else "" },
                    outputTemplate = OUTPUT_TEMPLATE.getString(),
                    useDownloadArchive = DOWNLOAD_ARCHIVE.getBoolean(),
                    embedMetadata = EMBED_METADATA.getBoolean(),
                    restrictFilenames = RESTRICT_FILENAMES.getBoolean(),
                    supportAv1HardwareDecoding = checkIfAv1HardwareAccelerated(),
                    forceIpv4 = FORCE_IPV4.getBoolean(),
                    mergeAudioStream = MERGE_MULTI_AUDIO_STREAM.getBoolean(),
                    mergeToMkv = embedSubtitle || MERGE_OUTPUT_MKV.getBoolean(),
                    forceRedownload = ALLOW_REDOWNLOAD.getBoolean(),
                )
            }
        }
    }

    @CheckResult
    fun getCookieListFromDatabase(): Result<List<Cookie>> =
        NetworkOptionBuilder.getCookieListFromDatabase()

    @CheckResult
    fun getCookiesContentFromDatabase(): Result<String> =
        NetworkOptionBuilder.getCookiesContentFromDatabase()

    fun List<Cookie>.toCookiesFileContent(): String =
        NetworkOptionBuilder.run { this@toCookiesFileContent.toCookiesFileContent() }

    @CheckResult
    fun DownloadPreferences.toFormatSorter(): String =
        FormatSelectorBuilder.toFormatSorter(this)

    fun isAudioOnlyDownload(preferences: DownloadPreferences, videoInfo: VideoInfo): Boolean {
        if (preferences.skipDownload) return false
        if (preferences.extractAudio) return true
        val fmtId = preferences.formatIdString
        if (fmtId.isNotEmpty()) {
            val selectedFmts = fmtId.split("+")
            val formats = videoInfo.formats.orEmpty()
            val hasVideo = selectedFmts.any { id ->
                formats.find { it.formatId.toString() == id }?.containsVideo() == true
            }
            val hasAudio = selectedFmts.any { id ->
                formats.find { it.formatId.toString() == id }?.isAudioOnly() == true
            }
            if (!hasVideo && hasAudio) return true
        }
        return videoInfo.vcodec == "none" && videoInfo.formats.orEmpty().none { it.containsVideo() }
    }

    @CheckResult
    fun downloadVideo(
        videoInfo: VideoInfo? = null,
        playlistUrl: String = "",
        playlistItem: Int = 0,
        taskId: String,
        downloadPreferences: DownloadPreferences,
        skipDownload: Boolean = false,
        isFallback: Boolean = false,
        fallbackPlaylistTitle: String = "",
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Result<List<String>> {
        if (videoInfo == null) {
            return Result.failure(Throwable(context.getString(R.string.fetch_info_error_msg)))
        }

        val url = videoInfo.webpageUrl ?: videoInfo.originalUrl ?: playlistUrl.ifEmpty {
            return Result.failure(Throwable(context.getString(R.string.fetch_info_error_msg)))
        }

        val isAudio = isAudioOnlyDownload(downloadPreferences, videoInfo)
        val request = DownloadCommandBuilder.buildDownloadRequest(
            url = url,
            videoInfo = videoInfo,
            preferences = downloadPreferences,
            isAudioDownload = isAudio,
            playlistItem = playlistItem,
            playlistUrl = playlistUrl,
            fallbackPlaylistTitle = fallbackPlaylistTitle,
            isFallback = isFallback,
            appContext = context,
        )

        val execResult = runCatching {
            YoutubeDL.getInstance().execute(
                request = request,
                processId = taskId,
                callback = { progress, eta, text ->
                    progressCallback?.invoke(progress, eta, text)
                }
            )
        }

        if (execResult.isFailure) {
            val th = execResult.exceptionOrNull()
            if (downloadPreferences.sponsorBlock && th?.message?.contains("SponsorBlock", ignoreCase = true) == true) {
                // Continue to post-processing
            } else {
                return Result.failure(th ?: Throwable("Download failed"))
            }
        }

        val basePath = OutputTemplateBuilder.resolveBaseDirectory(downloadPreferences, isAudio)
        return kotlinx.coroutines.runBlocking {
            PostDownloadCoordinator.handleDownloadCompletion(
                preferences = downloadPreferences,
                videoInfo = videoInfo,
                downloadPath = basePath,
                sdcardUri = downloadPreferences.sdcardUri,
                playlistItem = playlistItem,
                fallbackPlaylistTitle = fallbackPlaylistTitle,
                appContext = context,
            )
        }
    }

    @CheckResult
    fun executeCustomCommandTask(
        urlString: String,
        taskId: String,
        template: CommandTemplate,
        preferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit),
    ): Result<YoutubeDLResponse> {
        val urlList = urlString.split(Regex("[\n ]")).filter { it.isNotBlank() }
        val request = DownloadCommandBuilder.buildCustomCommandRequest(
            urlList = urlList,
            template = template,
            preferences = preferences,
            appContext = context,
        )

        return runCatching {
            YoutubeDL.getInstance().execute(
                request = request,
                processId = taskId,
                callback = { progress, eta, text ->
                    progressCallback(progress, eta, text)
                }
            )
        }
    }

    suspend fun executeCommandInBackground(
        url: String,
        template: CommandTemplate = PreferenceUtil.getTemplate(),
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ) {
        val taskId = CustomCommandRunner.makeKey(url = url, templateName = template.name)
        val notificationId = taskId.toNotificationId()
        val urlList = url.split(Regex("[\n ]")).filter { it.isNotBlank() }

        ToastUtil.makeToastSuspend(context.getString(R.string.start_execute))
        val request = DownloadCommandBuilder.buildCustomCommandRequest(
            urlList = urlList,
            template = template,
            preferences = downloadPreferences,
            appContext = context,
        )

        onProcessStarted()
        withContext(Dispatchers.Main) { onTaskStarted(template, url) }
        runCatching {
            val response = YoutubeDL.getInstance().execute(request = request, processId = taskId) {
                progress, _, text ->
                NotificationUtil.makeNotificationForCustomCommand(
                    notificationId = notificationId,
                    taskId = taskId,
                    progress = progress.toInt(),
                    templateName = template.name,
                    taskUrl = url,
                    text = text,
                )
                CustomCommandRunner.updateTaskOutput(
                    template = template,
                    url = url,
                    line = text,
                    progress = progress,
                )
            }
            onTaskEnded(template, url, response.out + "\n" + response.err)
        }.onFailure {
            it.printStackTrace()
            if (it is YoutubeDL.CanceledException) return@onFailure
            it.message.run {
                if (isNullOrEmpty()) onTaskEnded(template, url)
                else onTaskError(this, template, url)
            }
        }
        onProcessEnded()
    }

    private fun checkIfAv1HardwareAccelerated(): Boolean {
        if (PreferenceUtil.containsKey(AV1_HARDWARE_ACCELERATED)) {
            return AV1_HARDWARE_ACCELERATED.getBoolean()
        } else {
            val res =
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    false
                } else {
                    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                        info.supportedTypes.any { it.equals("video/av01", ignoreCase = true) } &&
                            info.isHardwareAccelerated
                    }
                }
            AV1_HARDWARE_ACCELERATED.updateBoolean(res)
            return res
        }
    }
}
