package com.junkfood.seal.download

import androidx.annotation.CheckResult
import com.junkfood.seal.download.engine.resilience.FileCollisionResolver
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.Format
import com.junkfood.seal.util.PlaylistResult
import com.junkfood.seal.util.VideoClip
import com.junkfood.seal.util.VideoInfo
import kotlin.math.roundToInt

object TaskFactory {
    /**
     * @return A [TaskWithState] with extra configurations made by user in the custom format
     *   selection page
     */
    @CheckResult
    fun createWithConfigurations(
        videoInfo: VideoInfo,
        formatList: List<Format>,
        videoClips: List<VideoClip>,
        splitByChapter: Boolean,
        newTitle: String,
        selectedSubtitles: List<String>,
        selectedAutoCaptions: List<String>,
        skipDownload: Boolean = false,
        subtitleFormat: Int = com.junkfood.seal.util.CONVERT_SUBTITLE.getInt(),
        embedSubtitle: Boolean = com.junkfood.seal.util.EMBED_SUBTITLE.getBoolean(),
        downloadSubtitleOverride: Boolean? = null,
        keepSubtitle: Boolean? = null,
        autoSubtitle: Boolean? = null,
        autoTranslatedSubtitles: Boolean? = null,
        forceRedownload: Boolean? = null,
        forceExtractAudio: Boolean? = null,
        subtitleLanguageOverride: String? = null,
        basePreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): TaskWithState {
        val fileSize = if (skipDownload) 0.0 else {
            formatList.fold(.0) { acc, format ->
                acc + (format.fileSize ?: format.fileSizeApprox ?: .0)
            }
        }

        val info =
            videoInfo
                .run { if (fileSize != .0) copy(fileSize = fileSize) else this }
                .run { if (newTitle.isNotEmpty()) copy(title = newTitle) else this }

        val audioOnlyFormats = formatList.filter { it.isAudioOnly() }
        val videoFormats = formatList.filter { it.containsVideo() }
        val isAudioOnlySelected = audioOnlyFormats.isNotEmpty() && videoFormats.isEmpty()
        val mergeAudioStream = audioOnlyFormats.size > 1
        val hasVideoOnlyFormat = videoFormats.any { it.isVideoOnly() || !it.containsAudio() }

        val formatId = when {
            videoFormats.isNotEmpty() && audioOnlyFormats.isNotEmpty() -> {
                val vId = videoFormats.joinToString("+") { it.formatId.toString() }
                val aId = audioOnlyFormats.joinToString("+") { it.formatId.toString() }
                "$vId+$aId"
            }
            videoFormats.isNotEmpty() && audioOnlyFormats.isEmpty() -> {
                val vId = videoFormats.joinToString("+") { it.formatId.toString() }
                com.junkfood.seal.download.engine.builder.FormatSelectorBuilder.ensureAudioMerged(vId)
            }
            videoFormats.isEmpty() && audioOnlyFormats.isNotEmpty() -> {
                audioOnlyFormats.joinToString("+") { it.formatId.toString() }
            }
            else -> ""
        }

        val chosenSubs = (selectedSubtitles + selectedAutoCaptions).distinct().filter { it.isNotBlank() }
        val subtitleLanguage = chosenSubs.joinToString(separator = ",")
        val hasSelectedSubs = subtitleLanguage.isNotEmpty()
        val hasSelectedAutoSubs = selectedAutoCaptions.any { it.isNotBlank() }

        val preferences =
            basePreferences
                .run {
                    val effectiveEmbedSubtitle =
                        if (skipDownload || isAudioOnlySelected || downloadSubtitleOverride == false) {
                            false
                        } else {
                            embedSubtitle
                        }
                    val effectiveDownloadSubtitle =
                        (downloadSubtitleOverride ?: (downloadSubtitle || skipDownload)) ||
                            hasSelectedSubs ||
                            effectiveEmbedSubtitle
                    val effectiveAutoSubtitle = when {
                        hasSelectedAutoSubs -> true
                        downloadSubtitleOverride == false -> false
                        else -> autoSubtitle ?: this.autoSubtitle
                    }
                    val effectiveAutoTranslated = autoTranslatedSubtitles ?: this.autoTranslatedSubtitles
                    val effectiveExtractAudio = when {
                        skipDownload -> false
                        forceExtractAudio != null -> forceExtractAudio
                        videoFormats.isNotEmpty() -> false
                        else -> extractAudio || isAudioOnlySelected
                    }
                    val resolvedSubtitleLanguage = when {
                        hasSelectedSubs -> subtitleLanguage
                        subtitleLanguageOverride != null -> subtitleLanguageOverride
                        else -> this.subtitleLanguage.ifEmpty {
                            com.junkfood.seal.util.SUBTITLE_LANGUAGE.getString()
                        }
                    }
                    copy(
                        formatIdString = if (skipDownload) "" else formatId,
                        videoClips = if (skipDownload) emptyList() else videoClips.filter { it.end > it.start },
                        splitByChapter = if (skipDownload) false else splitByChapter,
                        newTitle = newTitle,
                        mergeAudioStream = if (skipDownload) false else mergeAudioStream,
                        extractAudio = effectiveExtractAudio,
                        skipDownload = skipDownload,
                        downloadSubtitle = effectiveDownloadSubtitle,
                        convertSubtitle = subtitleFormat,
                        embedSubtitle = effectiveEmbedSubtitle,
                        keepSubtitle = keepSubtitle ?: this.keepSubtitle,
                        autoSubtitle = effectiveAutoSubtitle,
                        autoTranslatedSubtitles = effectiveAutoTranslated,
                        forceRedownload = forceRedownload ?: this.forceRedownload,
                        mergeToMkv = mergeToMkv || effectiveEmbedSubtitle,
                        subtitleLanguage = resolvedSubtitleLanguage,
                    )
                }

        val task = Task(url = info.originalUrl.toString(), preferences = preferences)
        val state =
            Task.State(
                downloadState = ReadyWithInfo,
                videoInfo = info,
                viewState =
                    Task.ViewState.fromVideoInfo(info = info, preferences = preferences)
                        .copy(videoFormats = videoFormats, audioOnlyFormats = audioOnlyFormats),
            )

        return TaskWithState(task, state)
    }

    /** @return List of [TaskWithState]s created from playlist items */
    @CheckResult
    fun createWithPlaylistResult(
        playlistUrl: String,
        indexList: List<Int>,
        playlistResult: PlaylistResult,
        preferences: DownloadPreferences,
    ): List<TaskWithState> {
        checkNotNull(playlistResult.entries)
        val indexEntryMap = indexList.associateWith { index -> playlistResult.entries[index - 1] }

        val sanitizedPreferences = if (preferences.skipDownload) {
            preferences.copy(
                formatIdString = "",
                extractAudio = false,
                mergeAudioStream = false,
                splitByChapter = false,
                videoClips = emptyList(),
                downloadSubtitle = true,
                autoSubtitle = preferences.autoSubtitle,
                subtitleLanguage = preferences.subtitleLanguage,
                autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
                convertSubtitle = preferences.convertSubtitle,
                playlistNumbering = preferences.playlistNumbering,
            )
        } else {
            preferences.copy(
                extractAudio = preferences.extractAudio,
                downloadSubtitle = preferences.downloadSubtitle || preferences.embedSubtitle,
                mergeToMkv = preferences.mergeToMkv || preferences.embedSubtitle,
                formatIdString = if (preferences.extractAudio) "" else (if (preferences.formatIdString.isNotEmpty()) com.junkfood.seal.download.engine.builder.FormatSelectorBuilder.ensureAudioMerged(preferences.formatIdString) else ""),
            )
        }

        val taskList =
            indexEntryMap.entries.mapNotNull { (index, entry) ->
                val rawTitle = entry.title.orEmpty().trim()
                val isUnavailableEntry =
                    rawTitle.equals("[Private video]", ignoreCase = true) ||
                        rawTitle.equals("[Deleted video]", ignoreCase = true) ||
                        entry.type.equals("playlist", ignoreCase = true)
                val entryUrlRaw = entry.url.orEmpty().trim()
                val itemUrl = when {
                    entryUrlRaw.startsWith("http://", ignoreCase = true) || entryUrlRaw.startsWith("https://", ignoreCase = true) -> entryUrlRaw
                    entryUrlRaw.startsWith("watch?v=", ignoreCase = true) -> "https://www.youtube.com/$entryUrlRaw"
                    !entry.id.isNullOrEmpty() -> "https://www.youtube.com/watch?v=${entry.id}"
                    else -> ""
                }
                if (isUnavailableEntry && itemUrl.isEmpty()) {
                    return@mapNotNull null
                }
                if (entry.type.equals("playlist", ignoreCase = true)) {
                    return@mapNotNull null
                }
                val isSubOnly = sanitizedPreferences.skipDownload && sanitizedPreferences.downloadSubtitle
                val baseTitle = rawTitle.ifEmpty { "${playlistResult.title} - $index" }
                val viewState =
                    Task.ViewState(
                        url = itemUrl,
                        title = if (isSubOnly) "[Subtitle] $baseTitle" else baseTitle,
                        durationMs = if (isSubOnly) null else (entry.duration?.times(1000)?.toLong()),
                        uploader = entry.uploader ?: entry.channel ?: playlistResult.channel ?: "",
                        thumbnailUrl = (entry.thumbnails?.lastOrNull()?.url) ?: "",
                        isSubOnly = isSubOnly,
                    )
                val task = Task(
                    url = itemUrl.ifEmpty { playlistUrl },
                    preferences = sanitizedPreferences,
                    type = Task.TypeInfo.Playlist(
                        index = index,
                        playlistTitle = playlistResult.title ?: "",
                        playlistUrl = playlistUrl
                    )
                )

                val precomputedInfo = if (isSubOnly && itemUrl.isNotBlank()) {
                    VideoInfo(
                        id = entry.id ?: FileCollisionResolver.extractVideoId(itemUrl, fallbackId = "item_$index"),
                        title = baseTitle,
                        webpageUrl = itemUrl,
                        originalUrl = itemUrl,
                        uploader = entry.uploader ?: entry.channel ?: playlistResult.channel ?: "",
                        thumbnail = entry.thumbnails?.lastOrNull()?.url,
                        extractor = "Youtube",
                        extractorKey = "Youtube",
                    )
                } else null

                val state =
                    Task.State(
                        downloadState = if (precomputedInfo != null) ReadyWithInfo else Idle,
                        videoInfo = precomputedInfo,
                        viewState = viewState
                    )
                TaskWithState(task, state)
            }

        return taskList
    }

    data class TaskWithState(val task: Task, val state: Task.State)
}
