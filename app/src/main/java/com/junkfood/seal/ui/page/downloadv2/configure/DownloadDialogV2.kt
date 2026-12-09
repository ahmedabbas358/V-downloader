package com.junkfood.seal.ui.page.downloadv2.configure

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ModalBottomSheetValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NewLabel
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.HapticFeedback.longPressHapticFeedback
import com.junkfood.seal.ui.common.intState
import com.junkfood.seal.ui.common.motion.materialSharedAxisX
import com.junkfood.seal.ui.component.ButtonChip
import com.junkfood.seal.ui.component.DrawerSheetSubtitle
import com.junkfood.seal.ui.component.OutlinedButtonWithIcon
import com.junkfood.seal.ui.component.SealModalBottomSheet
import com.junkfood.seal.ui.component.SingleChoiceChip
import com.junkfood.seal.ui.component.SingleChoiceSegmentedButton
import com.junkfood.seal.ui.component.VideoFilterChip
import com.junkfood.seal.ui.page.command.TemplatePickerDialog
import com.junkfood.seal.ui.page.downloadv2.configure.ActionButton.Download
import com.junkfood.seal.ui.page.downloadv2.configure.ActionButton.FetchInfo
import com.junkfood.seal.ui.page.downloadv2.configure.ActionButton.StartTask
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SelectionState
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState.Configure
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState.Error
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState.InputUrl
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState.Loading
import com.junkfood.seal.ui.page.settings.command.CommandTemplateDialog
import com.junkfood.seal.ui.page.settings.format.AudioQuickSettingsDialog
import com.junkfood.seal.ui.page.settings.format.SubtitleQuickSettingsDialog
import com.junkfood.seal.ui.page.settings.format.VideoQuickSettingsDialog
import com.junkfood.seal.ui.page.settings.network.CookiesQuickSettingsDialog
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.util.ALLOW_REDOWNLOAD
import com.junkfood.seal.util.AUDIO_CONVERSION_FORMAT
import com.junkfood.seal.util.AUDIO_CONVERT
import com.junkfood.seal.util.AUDIO_FORMAT
import com.junkfood.seal.util.AUDIO_QUALITY
import com.junkfood.seal.util.AUTO_SUBTITLE
import com.junkfood.seal.util.AUTO_TRANSLATED_SUBTITLES
import com.junkfood.seal.util.CONVERT_ASS
import com.junkfood.seal.util.CONVERT_LRC
import com.junkfood.seal.util.CONVERT_M4A
import com.junkfood.seal.util.CONVERT_MP3
import com.junkfood.seal.util.CONVERT_SRT
import com.junkfood.seal.util.CONVERT_SUBTITLE
import com.junkfood.seal.util.CONVERT_VTT
import com.junkfood.seal.util.COOKIES
import com.junkfood.seal.util.CUSTOM_COMMAND
import com.junkfood.seal.util.DatabaseUtil
import com.junkfood.seal.util.DownloadType
import com.junkfood.seal.util.DownloadType.Audio
import com.junkfood.seal.util.DownloadType.Command
import com.junkfood.seal.util.DownloadType.Playlist
import com.junkfood.seal.util.DownloadType.Video
import com.junkfood.seal.util.DownloadType.entries
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.EMBED_SUBTITLE
import androidx.compose.material3.minimumInteractiveComponentSize
import com.junkfood.seal.util.DEFAULT
import com.junkfood.seal.util.EXTRACT_AUDIO
import com.junkfood.seal.util.FORMAT_SELECTION
import com.junkfood.seal.util.FORMAT_SORTING
import com.junkfood.seal.util.HIGH
import com.junkfood.seal.util.KEEP_SUBTITLE_FILES
import com.junkfood.seal.util.LOW
import com.junkfood.seal.util.MEDIUM
import com.junkfood.seal.util.NOT_CONVERT
import com.junkfood.seal.util.NOT_SPECIFIED
import com.junkfood.seal.util.PLAYLIST_NUMBERING
import com.junkfood.seal.util.PreferenceStrings
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.PreferenceUtil.updateInt
import com.junkfood.seal.util.PreferenceUtil.updateString
import com.junkfood.seal.util.SUBDIRECTORY_PLAYLIST_TITLE
import com.junkfood.seal.util.SUBTITLE
import com.junkfood.seal.util.SUBTITLE_LANGUAGE
import com.junkfood.seal.util.SubtitleFormat
import com.junkfood.seal.util.TEMPLATE_ID
import com.junkfood.seal.util.THUMBNAIL
import com.junkfood.seal.util.ToastUtil
import com.junkfood.seal.util.USE_CUSTOM_AUDIO_PRESET
import com.junkfood.seal.util.VIDEO_FORMAT
import com.junkfood.seal.util.VIDEO_QUALITY
import com.junkfood.seal.util.VideoInfo
import com.junkfood.seal.download.TaskFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun DownloadType.label(): String =
    stringResource(
        when (this) {
            Audio -> R.string.audio
            Video -> R.string.video
            Command -> R.string.commands
            Playlist -> R.string.playlist
            DownloadType.Subtitle -> R.string.subtitle
        }
    )

val PreferencesMock = DownloadUtil.DownloadPreferences.EMPTY

data class Config(
    val downloadType: DownloadType? =
        PreferenceUtil.getDownloadType()?.takeIf { CUSTOM_COMMAND.getBoolean() || it != Command },
    val typeEntries: List<DownloadType> =
        when (CUSTOM_COMMAND.getBoolean()) {
            true -> DownloadType.entries
            false -> DownloadType.entries - Command
        },
    val useFormatSelection: Boolean = FORMAT_SELECTION.getBoolean(),
    val savedLinks: Set<String> = PreferenceUtil.getSavedLinks(),
    val subtitleLanguage: String? = null,
    val downloadPath: String? = null,
) {
    companion object {
        fun updatePreferences(newValue: Config, oldValue: Config) {
            with(newValue) {
                if (downloadType != oldValue.downloadType) {
                    downloadType?.let {
                        PreferenceUtil.updateDownloadType(it)
                        EXTRACT_AUDIO.updateBoolean(it == Audio)
                    }
                }
                if (useFormatSelection != oldValue.useFormatSelection) {
                    FORMAT_SELECTION.updateBoolean(useFormatSelection)
                }
                if (savedLinks != oldValue.savedLinks) {
                    PreferenceUtil.updateSavedLinks(savedLinks)
                }
                if (subtitleLanguage != oldValue.subtitleLanguage) {
                    subtitleLanguage?.let { SUBTITLE_LANGUAGE.updateString(it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadDialog(
    modifier: Modifier = Modifier,
    config: Config,
    sheetState: SheetState,
    preferences: DownloadUtil.DownloadPreferences,
    onPreferencesUpdate: (DownloadUtil.DownloadPreferences) -> Unit,
    state: DownloadDialogViewModel.SheetState = InputUrl,
    onNavigateToCookieGeneratorPage: (String) -> Unit = {},
    onOpenProUpgrade: () -> Unit = {},
    onActionPost: (Action) -> Unit = {},
) {
    var showVideoPresetDialog by remember { mutableStateOf(false) }
    var showAudioPresetDialog by remember { mutableStateOf(false) }
    var showSubtitlePresetDialog by remember { mutableStateOf(false) }

    SealModalBottomSheet(
        sheetState = sheetState,
        contentPadding = PaddingValues(),
        onDismissRequest = { onActionPost(Action.HideSheet) },
    ) {
        DownloadDialogContent(
            modifier = modifier,
            state = state,
            config = config,
            preferences = preferences,
            onPreferencesUpdate = onPreferencesUpdate,
            onPresetEdit = { type ->
                when (type) {
                    Audio -> showAudioPresetDialog = true
                    Video -> showVideoPresetDialog = true
                    DownloadType.Subtitle -> showSubtitlePresetDialog = true
                    Playlist -> showVideoPresetDialog = true
                    else -> {}
                }
            },
            onNavigateToCookieGeneratorPage = onNavigateToCookieGeneratorPage,
            onOpenProUpgrade = onOpenProUpgrade,
            onActionPost = onActionPost,
        )
    }

    if (showSubtitlePresetDialog) {
        var lang by remember(preferences) { mutableStateOf(preferences.subtitleLanguage) }
        var format by remember(preferences) { mutableIntStateOf(preferences.convertSubtitle) }

        SubtitleQuickSettingsDialog(
            subtitleLanguage = lang,
            convertSubtitle = format,
            onLanguageSelect = { lang = it },
            onFormatSelect = { format = it },
            onSave = {
                SUBTITLE_LANGUAGE.updateString(lang)
                CONVERT_SUBTITLE.updateInt(format)
                val updated = DownloadUtil.DownloadPreferences.createFromPreferences()
                onPreferencesUpdate(updated.copy(forceRedownload = preferences.forceRedownload))
            },
            onDismissRequest = { showSubtitlePresetDialog = false },
        )
    }

    if (showVideoPresetDialog) {
        var res by remember(preferences) { mutableIntStateOf(preferences.videoResolution) }
        var format by remember(preferences) { mutableIntStateOf(preferences.videoFormat) }

        VideoQuickSettingsDialog(
            videoResolution = res,
            videoFormatPreference = format,
            onResolutionSelect = { res = it },
            onFormatSelect = { format = it },
            onDismissRequest = { showVideoPresetDialog = false },
            onSave = {
                FORMAT_SORTING.updateBoolean(false)
                VIDEO_FORMAT.updateInt(format)
                VIDEO_QUALITY.updateInt(res)
                val updated = DownloadUtil.DownloadPreferences.createFromPreferences()
                onPreferencesUpdate(updated.copy(forceRedownload = preferences.forceRedownload))
            },
        )
    }

    if (showAudioPresetDialog) {
        var quality by remember(preferences) { mutableIntStateOf(preferences.audioQuality) }
        var customPreset by
            remember(preferences) { mutableStateOf(preferences.useCustomAudioPreset) }
        var conversionFmt by
            remember(preferences) { mutableIntStateOf(preferences.audioConvertFormat) }
        var convertAudio by remember(preferences) { mutableStateOf(preferences.convertAudio) }
        var preferredFormat by remember(preferences) { mutableIntStateOf(preferences.audioFormat) }

        AudioQuickSettingsDialog(
            modifier = Modifier,
            preferences = preferences,
            audioQuality = quality,
            onQualitySelect = { quality = it },
            useCustomAudioPreset = customPreset,
            onCustomPresetToggle = { customPreset = it },
            convertAudio = convertAudio,
            onConvertToggled = { convertAudio = it },
            conversionFormat = conversionFmt,
            onConversionSelect = { conversionFmt = it },
            preferredFormat = preferredFormat,
            onPreferredSelect = { preferredFormat = it },
            onDismissRequest = { showAudioPresetDialog = false },
            onSave = {
                FORMAT_SORTING.updateBoolean(false)
                val effectiveQuality = if (customPreset) quality else NOT_SPECIFIED
                val effectiveFormat = if (customPreset) preferredFormat else DEFAULT
                val effectiveConvert = if (customPreset) convertAudio else false
                AUDIO_QUALITY.updateInt(effectiveQuality)
                USE_CUSTOM_AUDIO_PRESET.updateBoolean(customPreset)
                AUDIO_CONVERSION_FORMAT.updateInt(conversionFmt)
                AUDIO_CONVERT.updateBoolean(effectiveConvert)
                AUDIO_FORMAT.updateInt(effectiveFormat)
                val updated = DownloadUtil.DownloadPreferences.createFromPreferences()
                onPreferencesUpdate(updated.copy(forceRedownload = preferences.forceRedownload))
            },
        )
    }
}

@Composable
private fun ErrorPage(modifier: Modifier = Modifier, state: Error, onActionPost: (Action) -> Unit) {
    val view = LocalView.current
    val clipboardManager = LocalClipboardManager.current
    val url =
        state.action.run {
            when (this) {
                is Action.FetchFormats -> url
                is Action.FetchPlaylist -> url
                is Action.FetchPlaylistSubtitleFormats -> firstVideoUrl
                is Action.DownloadWithPreset -> urlList.firstOrNull().orEmpty()
                is Action.RunCommand -> url
                else -> ""
            }
        }
    var showDetails by remember { mutableStateOf(false) }
    val rawMessage = state.throwable.message?.trim().orEmpty().ifEmpty { state.throwable.javaClass.simpleName }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .heightIn(max = 540.dp)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = stringResource(R.string.fetch_info_error_msg),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        TextButton(
            onClick = { showDetails = !showDetails },
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Text(stringResource(R.string.technical_details))
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = if (showDetails) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(visible = showDetails) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .padding(bottom = 12.dp),
            ) {
                Text(
                    text = rawMessage,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                    overflow = TextOverflow.Clip,
                )
            }
        }

        androidx.compose.foundation.layout.FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButtonWithIcon(
                onClick = {
                    val backUrls =
                        when (val a = state.action) {
                            is Action.FetchFormats ->
                                a.playlistTasks.mapNotNull { it.task.url.takeIf { u -> u.isNotBlank() } }.ifEmpty { listOf(a.url) }
                            is Action.FetchPlaylist -> listOf(a.url)
                            is Action.FetchPlaylistSubtitleFormats ->
                                a.playlistTasks.mapNotNull { it.task.url.takeIf { u -> u.isNotBlank() } }.ifEmpty { listOf(a.firstVideoUrl) }
                            is Action.DownloadWithPreset -> a.urlList
                            is Action.RunCommand -> listOf(a.url)
                            else -> if (url.isNotBlank()) listOf(url) else null
                        }
                    onActionPost(Action.ShowSheet(backUrls))
                },
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                text = stringResource(R.string.back),
            )
            FilledTonalButton(onClick = { onActionPost(state.action) }) {
                Text(stringResource(R.string.retry))
            }
            Button(
                onClick = {
                    view.longPressHapticFeedback()
                    clipboardManager.setText(
                        AnnotatedString(
                            App.getVersionReport() + "\nURL: ${url}\n$rawMessage"
                        )
                    )
                    ToastUtil.makeToast(R.string.error_copied)
                }
            ) {
                Text(stringResource(R.string.copy_error_report))
            }
        }
    }
}

@Composable
private fun DownloadDialogContent(
    modifier: Modifier = Modifier,
    state: DownloadDialogViewModel.SheetState,
    config: Config,
    preferences: DownloadUtil.DownloadPreferences,
    onPreferencesUpdate: (DownloadUtil.DownloadPreferences) -> Unit,
    onPresetEdit: (DownloadType?) -> Unit,
    onNavigateToCookieGeneratorPage: (String) -> Unit = {},
    onOpenProUpgrade: () -> Unit = {},
    onActionPost: (Action) -> Unit,
) {
    AnimatedContent(
        modifier = modifier,
        targetState = state,
        label = "DownloadDialogContent",
        transitionSpec = {
            materialSharedAxisX(initialOffsetX = { it / 6 }, targetOffsetX = { -it / 6 })
        },
    ) { state ->
        when (state) {
            is Configure -> {
                check(state.urlList.isNotEmpty())
                if (state.urlList.size == 1) {
                    ConfigurePage(
                        url = state.urlList.first(),
                        config = config,
                        preferences = preferences,
                        initialForceRedownload = state.forceRedownload,
                        onPreferencesUpdate = onPreferencesUpdate,
                        onPresetEdit = onPresetEdit,
                        onConfigSave = {
                            Config.updatePreferences(newValue = it, oldValue = config)
                        },
                        onNavigateToCookieGeneratorPage = onNavigateToCookieGeneratorPage,
                        onOpenProUpgrade = onOpenProUpgrade,
                        onActionPost = { onActionPost(it) },
                    )
                } else {
                    val playlistInitialType = when (config.downloadType) {
                        Audio, Video, DownloadType.Subtitle -> config.downloadType
                        null -> null
                        else -> Video
                    }
                    ConfigurePagePlaylistVariant(
                        initialDownloadType = playlistInitialType,
                        initialUseFormatSelection = config.useFormatSelection,
                        initialForceRedownload = state.forceRedownload,
                        batchCount = state.urlList.size,
                        preferences = preferences,
                        onPreferencesUpdate = onPreferencesUpdate,
                        onPresetEdit = onPresetEdit,
                        onNavigateToCookieGeneratorPage = onNavigateToCookieGeneratorPage,
                        onDismissRequest = { onActionPost(Action.HideSheet) },
                    ) { selectedDownloadType, useFormatSelection ->
                        Config.updatePreferences(
                            newValue =
                                config.copy(
                                    useFormatSelection = useFormatSelection,
                                    downloadType = selectedDownloadType,
                                ),
                            oldValue = config,
                        )
                        val effectiveForce = preferences.forceRedownload
                        val sharedListId = state.urlList.firstNotNullOfOrNull { u ->
                            Regex("""[?&]list=([a-zA-Z0-9_-]+)""").find(u)?.groupValues?.get(1)
                        }
                        val batchContainsPlaylist = state.urlList.any { u ->
                            val isDirectSingle =
                                u.contains("watch?v=", ignoreCase = true) ||
                                    u.contains("youtu.be/", ignoreCase = true) ||
                                    u.contains("/shorts/", ignoreCase = true) ||
                                    u.contains("/live/", ignoreCase = true)
                            !isDirectSingle &&
                                (u.contains("list=", ignoreCase = true) || u.contains("/playlist", ignoreCase = true))
                        }
                        val allSharePlaylist =
                            !sharedListId.isNullOrBlank() &&
                                state.urlList.all { u -> u.contains(sharedListId, ignoreCase = true) }

                        if (useFormatSelection) {
                            val firstUrl = state.urlList.firstOrNull()
                            if (firstUrl != null) {
                                val updatedPrefs = preferences.copy(
                                    downloadPlaylist = false,
                                    extractAudio = selectedDownloadType == Audio,
                                    skipDownload = selectedDownloadType == DownloadType.Subtitle,
                                    downloadSubtitle = if (selectedDownloadType == DownloadType.Subtitle) true else preferences.downloadSubtitle,
                                    autoSubtitle = preferences.autoSubtitle,
                                    autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
                                    forceRedownload = effectiveForce,
                                )
                                val fallbackTitle = if (allSharePlaylist) "Playlist_$sharedListId" else ""
                                val batchTasks = state.urlList.mapIndexed { index, itemUrl ->
                                    val taskType: com.junkfood.seal.download.Task.TypeInfo =
                                        if (allSharePlaylist) {
                                            com.junkfood.seal.download.Task.TypeInfo.Playlist(
                                                index = index + 1,
                                                playlistTitle = fallbackTitle,
                                                playlistUrl = firstUrl,
                                            )
                                        } else {
                                            com.junkfood.seal.download.Task.TypeInfo.URL
                                        }
                                    val task = com.junkfood.seal.download.Task(
                                        url = itemUrl,
                                        preferences = updatedPrefs,
                                        type = taskType,
                                    )
                                    val itemState = com.junkfood.seal.download.Task.State(
                                        downloadState = com.junkfood.seal.download.Task.DownloadState.Idle,
                                        videoInfo = null,
                                        viewState = com.junkfood.seal.download.Task.ViewState(
                                            url = itemUrl,
                                            title = "",
                                            durationMs = 0L,
                                            fileSizeApproxBytes = 0L,
                                            thumbnailUrl = "",
                                        )
                                    )
                                    TaskFactory.TaskWithState(task, itemState)
                                }
                                if (selectedDownloadType == DownloadType.Subtitle) {
                                    onActionPost(
                                        Action.FetchPlaylistSubtitleFormats(
                                            firstVideoUrl = firstUrl,
                                            preferences = updatedPrefs,
                                            playlistTasks = batchTasks,
                                        )
                                    )
                                } else {
                                    onActionPost(
                                        Action.FetchFormats(
                                            url = firstUrl,
                                            audioOnly = selectedDownloadType == Audio,
                                            preferences = updatedPrefs,
                                            playlistTasks = batchTasks,
                                        )
                                    )
                                }
                            }
                        } else {
                            onActionPost(
                                Action.DownloadWithPreset(
                                    urlList = state.urlList,
                                    preferences = preferences.copy(
                                        downloadPlaylist = batchContainsPlaylist,
                                        extractAudio = selectedDownloadType == Audio,
                                        skipDownload = selectedDownloadType == DownloadType.Subtitle,
                                        downloadSubtitle = if (selectedDownloadType == DownloadType.Subtitle) true else preferences.downloadSubtitle,
                                        autoSubtitle = preferences.autoSubtitle,
                                        autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
                                        forceRedownload = effectiveForce,
                                    ),
                                )
                            )
                        }
                    }
                }
            }

            is Error -> {
                ErrorPage(state = state, onActionPost = onActionPost)
            }

            is Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.fetching_video_details),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButtonWithIcon(
                        onClick = { onActionPost(Action.Cancel) },
                        icon = Icons.Outlined.Cancel,
                        text = stringResource(R.string.cancel),
                    )
                }
            }

            InputUrl -> {
                InputUrlPage(
                    config = config,
                    onConfigUpdate = { Config.updatePreferences(newValue = it, oldValue = config) },
                    onActionPost = onActionPost,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun ErrorPreview() {
    SealModalBottomSheet(
        onDismissRequest = {},
        sheetState =
            with(LocalDensity.current) {
                SheetState(
                    initialValue = SheetValue.Expanded,
                    skipPartiallyExpanded = true,
                    velocityThreshold = { 56.dp.toPx() },
                    positionalThreshold = { 125.dp.toPx() },
                )
            },
    ) {
        ErrorPage(
            state =
                Error(
                    action =
                        Action.FetchFormats(
                            url = "",
                            audioOnly = true,
                            preferences = PreferencesMock,
                        ),
                    throwable = Exception("Not good"),
                ),
            onActionPost = {},
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatPage(
    modifier: Modifier = Modifier,
    state: SelectionState.FormatSelection,
    onDismissRequest: () -> Unit,
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
    )
    val scope = rememberCoroutineScope()
    val onBack: () -> Unit = {
        scope.launch {
            try {
                if (sheetState.isVisible) sheetState.hide()
            } catch (_: Throwable) {
            } finally {
                onDismissRequest()
            }
        }
    }
    BackHandler(onBack = onBack)

    SealModalBottomSheet(
        sheetState = sheetState,
        contentPadding = PaddingValues(),
        onDismissRequest = onBack,
    ) {
        FormatPage(
            modifier = modifier,
            videoInfo = state.info,
            playlistTasks = state.playlistTasks,
            audioOnly = state.audioOnly,
            isSubtitleOnly = state.isSubtitleOnly,
            preferences = state.preferences,
            onNavigateBack = onBack,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigurePagePreview() {
    SealTheme() {
        SealModalBottomSheet(
            sheetState =
                with(LocalDensity.current) {
                    SheetState(
                        initialValue = SheetValue.Expanded,
                        skipPartiallyExpanded = true,
                        velocityThreshold = { 56.dp.toPx() },
                        positionalThreshold = { 125.dp.toPx() },
                    )
                },
            onDismissRequest = {},
            contentPadding = PaddingValues(),
        ) {
            ConfigurePage(
                config =
                    Config(
                        downloadType = Audio,
                        useFormatSelection = true,
                        typeEntries = entries - Command,
                    ),
                preferences = PreferencesMock,
                onPreferencesUpdate = {},
                onConfigSave = {},
                onActionPost = {},
            )
        }
    }
}

@Composable
private fun ConfigurePage(
    modifier: Modifier = Modifier,
    url: String = "",
    config: Config,
    preferences: DownloadUtil.DownloadPreferences,
    initialForceRedownload: Boolean = false,
    onPreferencesUpdate: (DownloadUtil.DownloadPreferences) -> Unit,
    onPresetEdit: (DownloadType?) -> Unit = {},
    onConfigSave: (Config) -> Unit,
    onNavigateToCookieGeneratorPage: (String) -> Unit = {},
    onOpenProUpgrade: () -> Unit = {},
    onActionPost: (Action) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showCommandsGateDialog by remember { mutableStateOf(false) }

    // Fix: rememberSaveable للحفاظ على الحالة عند تغيير الإعدادات أو اللغة
    var selectedType by rememberSaveable(config.downloadType) {
        mutableStateOf(config.downloadType)
    }
    var useFormatSelection by rememberSaveable(config.useFormatSelection) {
        mutableStateOf(config.useFormatSelection)
    }

    // Fix: التأكد من أن selectedType ليس null قبل السماح بالمتابعة
    val canProceed = selectedType != null && selectedType in config.typeEntries

    var showTemplateSelectionDialog by remember { mutableStateOf(false) }
    var showTemplateCreatorDialog by remember { mutableStateOf(false) }
    var showTemplateEditorDialog by remember { mutableStateOf(false) }
    val templateList by DatabaseUtil.getTemplateFlow().collectAsStateWithLifecycle(emptyList())
    val selectedTemplateId by TEMPLATE_ID.intState
    val template =
        templateList.find { it.id == selectedTemplateId }
            ?: templateList.firstOrNull()
            ?: PreferenceUtil.getTemplateNonBlocking()

    var forceRedownloadOverride by rememberSaveable(url, initialForceRedownload) {
        mutableStateOf<Boolean?>(if (initialForceRedownload) true else null)
    }

    LaunchedEffect(url, initialForceRedownload) {
        val latest = DownloadUtil.DownloadPreferences.createFromPreferences()
        val effectiveForce =
            forceRedownloadOverride ?: (ALLOW_REDOWNLOAD.getBoolean() || initialForceRedownload)
        if (latest.forceRedownload != effectiveForce || preferences != latest) {
            onPreferencesUpdate(latest.copy(forceRedownload = effectiveForce))
        }
    }

    var isAlreadyDownloaded by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        isAlreadyDownloaded = if (url.isNotBlank()) {
            withContext(Dispatchers.IO) { DatabaseUtil.isUrlDownloaded(url) }
        } else {
            false
        }
    }

    // Fix: ترتيب المعدلات الصحيح + fillMaxWidth لتجنب تمدد غير متوقع
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onActionPost(Action.ShowSheet(null)) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    val hostLabel = remember(url) {
                        runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull().orEmpty()
                    }
                    if (hostLabel.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(
                                text = hostLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Header(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    title = stringResource(R.string.settings_before_download),
                    icon = Icons.Outlined.DoneAll,
                )
                if (isAlreadyDownloaded) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (preferences.forceRedownload) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = !preferences.forceRedownload
                                forceRedownloadOverride = next
                                onPreferencesUpdate(
                                    preferences.copy(forceRedownload = next)
                                )
                            },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (preferences.forceRedownload) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (preferences.forceRedownload) {
                                        R.string.already_downloaded_toggle_on
                                    } else {
                                        R.string.already_downloaded_hint
                                    }
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (preferences.forceRedownload) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                            )
                        }
                    }
                }
                DrawerSheetSubtitle(text = stringResource(id = R.string.download_type))
                DownloadTypeSelectionGroup(
                    typeEntries = config.typeEntries,
                    selectedType = selectedType,
                    onSelect = { selectedType = it },
                )
                if (selectedType == null) {
                    Text(
                        text = stringResource(R.string.select_download_type),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                    )
                }
                Column(modifier = Modifier.animateContentSize()) {
                    if (selectedType != Command) {
                        DrawerSheetSubtitle(
                            text = stringResource(id = R.string.format_selection),
                            modifier = Modifier,
                        )
                        val showPresetEdit =
                            !useFormatSelection &&
                                (selectedType == Video ||
                                    selectedType == Audio ||
                                    selectedType == DownloadType.Subtitle ||
                                    selectedType == Playlist)
                        Preset(
                            modifier = Modifier,
                            preference = preferences,
                            selected = !useFormatSelection,
                            downloadType = selectedType,
                            onClick = { useFormatSelection = false },
                            showEditIcon = showPresetEdit,
                            onEdit = { onPresetEdit(selectedType) },
                        )
                        AnimatedVisibility(visible = !useFormatSelection && selectedType != null) {
                            InlinePresetQuickBar(
                                selectedType = selectedType,
                                preferences = preferences,
                                onPreferencesUpdate = onPreferencesUpdate,
                            )
                        }
                        Custom(
                            selected = useFormatSelection,
                            enabled = true,
                            downloadType = selectedType,
                            onClick = { useFormatSelection = true },
                        )
                    } else {
                        if (showTemplateSelectionDialog) {
                            TemplatePickerDialog { showTemplateSelectionDialog = false }
                        }
                        if (showTemplateCreatorDialog) {
                            CommandTemplateDialog(
                                onDismissRequest = { showTemplateCreatorDialog = false },
                                confirmationCallback = { scope.launch { TEMPLATE_ID.updateInt(it) } },
                            )
                        }
                        if (showTemplateEditorDialog) {
                            CommandTemplateDialog(
                                commandTemplate = template,
                                onDismissRequest = { showTemplateEditorDialog = false },
                            )
                        }
                        DrawerSheetSubtitle(
                            text = stringResource(id = R.string.template_selection),
                            modifier = Modifier,
                        )
                        LazyRow(modifier = Modifier) {
                            item {
                                ButtonChip(
                                    icon = Icons.Outlined.Code,
                                    label = template.name,
                                    onClick = { showTemplateSelectionDialog = true },
                                )
                            }
                            item {
                                ButtonChip(
                                    icon = Icons.Outlined.NewLabel,
                                    label = stringResource(id = R.string.new_template),
                                    onClick = { showTemplateCreatorDialog = true },
                                )
                            }
                            item {
                                ButtonChip(
                                    icon = Icons.Outlined.Edit,
                                    label = stringResource(id = R.string.edit_template, template.name),
                                    onClick = {
                                        if (template.id == 0) {
                                            showTemplateCreatorDialog = true
                                        } else {
                                            showTemplateEditorDialog = true
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            val isPlaylistUrl = selectedType == Playlist ||
                ((url.contains("/playlist", ignoreCase = true) || url.contains("list=", ignoreCase = true)) && selectedType != Command)
            val optionSummary = buildOptionSummary(preferences = preferences, selectedType = selectedType)
            var expanded by remember { mutableStateOf(false) }
            ExpandableTitle(
                expanded = expanded,
                summary = optionSummary,
                onClick = { expanded = !expanded },
            ) {
                AdditionalSettings(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    isQuickDownload = false,
                    isPlaylist = isPlaylistUrl,
                    preference = preferences,
                    selectedType = selectedType,
                    useFormatSelection = useFormatSelection,
                    onNavigateToCookieGeneratorPage = onNavigateToCookieGeneratorPage,
                    onForceRedownloadToggle = { next -> forceRedownloadOverride = next },
                    onPreferenceUpdate = {
                        val updated = DownloadUtil.DownloadPreferences.createFromPreferences()
                        val resolvedForce = forceRedownloadOverride ?: updated.forceRedownload
                        onPreferencesUpdate(
                            if (updated.forceRedownload != resolvedForce) {
                                updated.copy(forceRedownload = resolvedForce)
                            } else updated
                        )
                    },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        val effectivePlaylistSelected = selectedType == Playlist ||
            (url.contains("/playlist", ignoreCase = true) &&
                !url.contains("watch?v=", ignoreCase = true) &&
                !url.contains("youtu.be/", ignoreCase = true))
        val downloadCtaSummary =
            when (selectedType) {
                Video ->
                    if (preferences.formatSorting && preferences.sortingFields.isNotEmpty()) {
                        preferences.sortingFields
                    } else {
                        PreferenceStrings.getVideoResolutionDesc(preferences.videoResolution)
                    }
                Audio ->
                    if (preferences.convertAudio) {
                        when (preferences.audioConvertFormat) {
                            CONVERT_MP3 -> "MP3"
                            CONVERT_M4A -> "M4A"
                            else -> "OPUS"
                        }
                    } else {
                        PreferenceStrings.getAudioQualityDesc(preferences.audioQuality)
                    }
                DownloadType.Subtitle ->
                    when (preferences.convertSubtitle) {
                        CONVERT_SRT -> "SRT"
                        CONVERT_VTT -> "VTT"
                        CONVERT_ASS -> "ASS"
                        CONVERT_LRC -> "LRC"
                        else -> stringResource(R.string.original_format)
                    }
                else -> ""
            }
        ActionButtons(
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp),
            canProceed = canProceed,
            selectedType = selectedType,
            useFormatSelection = useFormatSelection,
            downloadSummary = downloadCtaSummary,
            onCancel = { onActionPost(Action.HideSheet) },
            onDownload = {
                onConfigSave(
                    config.copy(
                        useFormatSelection = useFormatSelection,
                        downloadType = selectedType,
                    )
                )
                onActionPost(
                    Action.DownloadWithPreset(
                        urlList = listOf(url),
                        preferences = preferences.copy(
                            downloadPlaylist = effectivePlaylistSelected,
                            extractAudio = selectedType == Audio,
                            skipDownload = selectedType == DownloadType.Subtitle,
                            downloadSubtitle = if (selectedType == DownloadType.Subtitle) true else preferences.downloadSubtitle,
                            autoSubtitle = preferences.autoSubtitle,
                            autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
                        ),
                    )
                )
            },
            onFetchInfo = {
                onConfigSave(
                    config.copy(
                        useFormatSelection = useFormatSelection,
                        downloadType = selectedType,
                    )
                )
                val updatedPrefs = preferences.copy(
                    downloadPlaylist = effectivePlaylistSelected,
                    extractAudio = selectedType == Audio,
                    skipDownload = selectedType == DownloadType.Subtitle,
                    downloadSubtitle = if (selectedType == DownloadType.Subtitle) true else preferences.downloadSubtitle,
                    autoSubtitle = preferences.autoSubtitle,
                    autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
                )
                if (effectivePlaylistSelected) {
                    onActionPost(
                        Action.FetchPlaylist(
                            url = url,
                            preferences = updatedPrefs,
                            downloadType = selectedType,
                        )
                    )
                } else {
                    onActionPost(
                        Action.FetchFormats(
                            url = url,
                            audioOnly = selectedType == Audio,
                            preferences = updatedPrefs,
                        )
                    )
                }
            },
            onTaskStart = {
                if (
                    !com.junkfood.seal.billing.EntitlementRuntimeBridge.canUseFeature(
                        com.junkfood.seal.billing.ProFeature.CUSTOM_COMMANDS
                    )
                ) {
                    showCommandsGateDialog = true
                } else {
                    onConfigSave(
                        config.copy(
                            useFormatSelection = useFormatSelection,
                            downloadType = selectedType,
                        )
                    )
                    onActionPost(
                        Action.RunCommand(url = url, template = template, preferences = preferences)
                    )
                }
            },
        )
    }

    if (showCommandsGateDialog) {
        com.junkfood.seal.ui.component.ProFeatureGateDialog(
            featureTitle = stringResource(R.string.pro_feat_tools_title),
            featureDescription = stringResource(R.string.pro_gate_tasks_desc),
            showUpgradeAction = true,
            onDismissRequest = { showCommandsGateDialog = false },
            onOpenUpgrade = {
                onActionPost(Action.HideSheet)
                onOpenProUpgrade()
            },
        )
    }
}

@Composable
fun ConfigurePagePlaylistVariant(
    modifier: Modifier = Modifier,
    initialDownloadType: DownloadType?,
    initialUseFormatSelection: Boolean = false,
    initialForceRedownload: Boolean = false,
    batchCount: Int = 0,
    preferences: DownloadUtil.DownloadPreferences,
    onPreferencesUpdate: (DownloadUtil.DownloadPreferences) -> Unit,
    onPresetEdit: (DownloadType?) -> Unit = {},
    onNavigateToCookieGeneratorPage: (String) -> Unit = {},
    onDismissRequest: () -> Unit,
    onDownload: (DownloadType, Boolean) -> Unit,
) {
    var selectedType by rememberSaveable(initialDownloadType) { mutableStateOf(initialDownloadType) }
    var useFormatSelection by rememberSaveable(initialUseFormatSelection) {
        mutableStateOf(initialUseFormatSelection)
    }
    var forceRedownloadOverride by rememberSaveable(initialForceRedownload) {
        mutableStateOf<Boolean?>(if (initialForceRedownload) true else null)
    }
    LaunchedEffect(initialForceRedownload) {
        val latest = DownloadUtil.DownloadPreferences.createFromPreferences()
        val effectiveForce = forceRedownloadOverride ?: (ALLOW_REDOWNLOAD.getBoolean() || initialForceRedownload)
        if (latest.forceRedownload != effectiveForce || preferences != latest) {
            onPreferencesUpdate(latest.copy(forceRedownload = effectiveForce))
        }
    }
    val canProceed = selectedType != null

    // Fix: ترتيب المعدلات الصحيح + fillMaxWidth
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Header(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    title = stringResource(R.string.settings_before_download),
                    icon = Icons.Outlined.DoneAll,
                )
                if (batchCount > 1) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.batch_links_count, batchCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
                DrawerSheetSubtitle(text = stringResource(id = R.string.download_type))
                DownloadTypeSelectionGroup(
                    typeEntries = listOf(Video, Audio, DownloadType.Subtitle),
                    selectedType = selectedType,
                    onSelect = { selectedType = it },
                )
                if (selectedType == null) {
                    Text(
                        text = stringResource(R.string.select_download_type),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                    )
                }
                DrawerSheetSubtitle(
                    text = stringResource(id = R.string.format_selection),
                    modifier = Modifier,
                )
                Preset(
                    modifier = Modifier,
                    preference = preferences,
                    selected = !useFormatSelection,
                    downloadType = selectedType,
                    onClick = { useFormatSelection = false },
                    showEditIcon = !useFormatSelection && selectedType != null,
                    onEdit = { onPresetEdit(selectedType) },
                )
                AnimatedVisibility(visible = !useFormatSelection && selectedType != null) {
                    InlinePresetQuickBar(
                        selectedType = selectedType,
                        preferences = preferences,
                        onPreferencesUpdate = onPreferencesUpdate,
                    )
                }
                Custom(
                    selected = useFormatSelection,
                    enabled = true,
                    downloadType = selectedType,
                    onClick = { useFormatSelection = true },
                )
            }
            val optionSummary = buildOptionSummary(preferences = preferences, selectedType = selectedType)
            var expanded by remember { mutableStateOf(false) }
            ExpandableTitle(
                expanded = expanded,
                summary = optionSummary,
                onClick = { expanded = !expanded },
            ) {
                AdditionalSettings(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    isQuickDownload = false,
                    isPlaylist = true,
                    preference = preferences,
                    selectedType = selectedType,
                    useFormatSelection = useFormatSelection,
                    onNavigateToCookieGeneratorPage = onNavigateToCookieGeneratorPage,
                    onForceRedownloadToggle = { next -> forceRedownloadOverride = next },
                    onPreferenceUpdate = {
                        val updated = DownloadUtil.DownloadPreferences.createFromPreferences()
                        val resolvedForce = forceRedownloadOverride ?: updated.forceRedownload
                        onPreferencesUpdate(
                            if (updated.forceRedownload != resolvedForce) {
                                updated.copy(forceRedownload = resolvedForce)
                            } else updated
                        )
                    },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        ActionButtons(
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp),
            canProceed = canProceed,
            selectedType = selectedType,
            useFormatSelection = useFormatSelection,
            onCancel = onDismissRequest,
            onDownload = {
                selectedType?.let {
                    onDownload(it, useFormatSelection)
                }
            },
            onFetchInfo = {
                selectedType?.let {
                    onDownload(it, useFormatSelection)
                }
            },
            onTaskStart = {
                selectedType?.let {
                    onDownload(it, useFormatSelection)
                }
            },
        )
    }
}

@Composable
private fun buildOptionSummary(
    preferences: DownloadUtil.DownloadPreferences,
    selectedType: DownloadType?,
): String {
    val allLanguagesLabel = stringResource(R.string.all_languages)
    val cookiesLabel = stringResource(R.string.cookies)
    val redownloadLabel = stringResource(R.string.allow_redownload)
    return remember(preferences, selectedType, allLanguagesLabel, cookiesLabel, redownloadLabel) {
        buildList {
            if (selectedType != Audio && (preferences.downloadSubtitle || selectedType == DownloadType.Subtitle)) {
                add(PreferenceStrings.formatSubtitleLanguage(preferences.subtitleLanguage, allLanguagesLabel))
            }
            if (preferences.cookies) add(cookiesLabel)
            if (preferences.forceRedownload) add(redownloadLabel)
        }.joinToString(" • ")
    }
}

@Composable
private fun AdditionalSettings(
    modifier: Modifier = Modifier,
    isQuickDownload: Boolean,
    isPlaylist: Boolean = false,
    selectedType: DownloadType?,
    preference: DownloadUtil.DownloadPreferences,
    videoInfo: VideoInfo? = null,
    useFormatSelection: Boolean = false,
    onNavigateToCookieGeneratorPage: (String) -> Unit = {},
    onForceRedownloadToggle: ((Boolean) -> Unit)? = null,
    onPreferenceUpdate: () -> Unit,
) {
    val cookiesProfiles by DatabaseUtil.getCookiesFlow().collectAsStateWithLifecycle(emptyList())
    var showCookiesDialog by rememberSaveable { mutableStateOf(false) }

    with(preference) {
        Column(modifier = modifier) {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                if (cookiesProfiles.isNotEmpty()) {
                    VideoFilterChip(
                        selected = preference.cookies,
                        onClick = {
                            if (isQuickDownload) {
                                COOKIES.updateBoolean(!cookies)
                                onPreferenceUpdate()
                            } else {
                                showCookiesDialog = true
                            }
                        },
                        label = stringResource(id = R.string.cookies),
                    )
                }

                // Allow re-downloading an already downloaded URL (bypass archive / collision check and force overwrite)
                VideoFilterChip(
                    selected = forceRedownload,
                    enabled = true,
                    onClick = {
                        val next = !forceRedownload
                        ALLOW_REDOWNLOAD.updateBoolean(next)
                        onForceRedownloadToggle?.invoke(next)
                        onPreferenceUpdate()
                    },
                    label = stringResource(id = R.string.allow_redownload),
                )

                // Show "Download Subtitles" chip ONLY for Video / Playlist (never for Subtitle or Audio)
                if (selectedType == Video || selectedType == Playlist) {
                    VideoFilterChip(
                        selected = downloadSubtitle,
                        enabled = true,
                        onClick = {
                            SUBTITLE.updateBoolean(!downloadSubtitle)
                            onPreferenceUpdate()
                        },
                        label = stringResource(id = R.string.download_subtitles),
                    )
                    if (downloadSubtitle) {
                        VideoFilterChip(
                            selected = embedSubtitle,
                            enabled = true,
                            onClick = {
                                EMBED_SUBTITLE.updateBoolean(!embedSubtitle)
                                onPreferenceUpdate()
                            },
                            label = stringResource(id = R.string.embed_subtitles),
                        )
                        if (embedSubtitle) {
                            VideoFilterChip(
                                selected = keepSubtitle,
                                enabled = true,
                                onClick = {
                                    KEEP_SUBTITLE_FILES.updateBoolean(!keepSubtitle)
                                    onPreferenceUpdate()
                                },
                                label = stringResource(id = R.string.keep_subtitle_files),
                            )
                        }
                    }
                }

                // Auto captions & translated subtitles toggles
                val showSubtitleChips = when (selectedType) {
                    DownloadType.Subtitle -> true
                    Video, Playlist -> downloadSubtitle
                    else -> false
                }
                if (showSubtitleChips) {
                    VideoFilterChip(
                        selected = autoSubtitle,
                        enabled = true,
                        onClick = {
                            AUTO_SUBTITLE.updateBoolean(!autoSubtitle)
                            onPreferenceUpdate()
                        },
                        label = stringResource(R.string.auto_subtitle),
                    )
                    VideoFilterChip(
                        selected = autoTranslatedSubtitles,
                        enabled = true,
                        onClick = {
                            AUTO_TRANSLATED_SUBTITLES.updateBoolean(!autoTranslatedSubtitles)
                            onPreferenceUpdate()
                        },
                        label = stringResource(R.string.auto_translated_label),
                    )
                }

                // Playlist numbering & folder options — shown for playlists across Video, Audio, and Subtitle modes
                if ((isPlaylist || selectedType == Playlist) && selectedType != Command) {
                    VideoFilterChip(
                        selected = playlistNumbering,
                        enabled = true,
                        onClick = {
                            PLAYLIST_NUMBERING.updateBoolean(!playlistNumbering)
                            onPreferenceUpdate()
                        },
                        label = stringResource(R.string.playlist_numbering),
                    )
                    VideoFilterChip(
                        selected = subdirectoryPlaylistTitle,
                        enabled = true,
                        onClick = {
                            SUBDIRECTORY_PLAYLIST_TITLE.updateBoolean(!subdirectoryPlaylistTitle)
                            onPreferenceUpdate()
                        },
                        label = stringResource(R.string.subdirectory),
                    )
                }

                // Show "Create Thumbnail" ONLY for Video, Audio, Playlist (never for Subtitle or Command)
                if (selectedType != DownloadType.Subtitle && selectedType != Command) {
                    VideoFilterChip(
                        selected = createThumbnail,
                        enabled = true,
                        onClick = {
                            THUMBNAIL.updateBoolean(!createThumbnail)
                            onPreferenceUpdate()
                        },
                        label = stringResource(R.string.create_thumbnail),
                    )
                }
            }

            // Subtitle format selection (SRT, VTT, ASS, LRC) & Language Selector
            val showSubtitleDetails = when (selectedType) {
                DownloadType.Subtitle -> true
                Video, Playlist -> downloadSubtitle
                else -> false
            }
            if (showSubtitleDetails && selectedType != Command) {
                Spacer(modifier = Modifier.height(8.dp))

                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        text = stringResource(R.string.subtitle_format_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    val formats = listOf(
                        Pair(stringResource(R.string.original_format), NOT_CONVERT),
                        Pair("SRT", CONVERT_SRT),
                        Pair("VTT", CONVERT_VTT),
                        Pair("ASS", CONVERT_ASS),
                        Pair("LRC", CONVERT_LRC),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        formats.forEach { (name, code) ->
                            FilterChip(
                                selected = convertSubtitle == code,
                                onClick = {
                                    CONVERT_SUBTITLE.updateInt(code)
                                    onPreferenceUpdate()
                                },
                                label = { Text(name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                SubtitleLanguageSelector(
                    preference = preference,
                    videoInfo = videoInfo,
                    selected = false,
                    onLanguageChange = { newLang ->
                        SUBTITLE_LANGUAGE.updateString(newLang)
                        onPreferenceUpdate()
                    }
                )
            }
        }

        if (showCookiesDialog && cookiesProfiles.isNotEmpty()) {
            CookiesQuickSettingsDialog(
                onDismissRequest = { showCookiesDialog = false },
                onConfirm = {},
                cookieProfiles = cookiesProfiles,
                onCookieProfileClicked = { onNavigateToCookieGeneratorPage(it.url) },
                isCookiesEnabled = cookies,
                onCookiesToggled = {
                    COOKIES.updateBoolean(!cookies)
                    onPreferenceUpdate()
                },
            )
        }
    }
}

@Composable
fun ExpandableTitle(
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    summary: String = "",
    onClick: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column {
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(thickness = Dp.Hairline, modifier = Modifier.padding(horizontal = 20.dp))
        Column(
            modifier =
                modifier
                    .clickable(
                        onClick = onClick,
                        onClickLabel = stringResource(R.string.show_more_actions),
                    )
                    .padding(top = 12.dp, bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.width(24.dp))
                Text(
                    text = stringResource(R.string.additional_settings),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (!expanded && summary.isNotBlank()) {
                    Text(
                        text = " • $summary",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(32.dp))
            }
            AnimatedVisibility(expanded) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun SingleChoiceItem(
    modifier: Modifier = Modifier,
    title: String,
    desc: String,
    selected: Boolean,
    icon: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
) {
    val corner by
        animateDpAsState(
            if (selected) 28.dp else 16.dp,
            animationSpec = tween(120),
            label = "corner",
        )
    val color by
        animateColorAsState(
            if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLow,
            animationSpec = tween(120),
            label = "color",
        )

    Surface(
        selected = selected,
        onClick = onClick,
        color = color,
        shape = RoundedCornerShape(corner),
        border =
            if (selected) {
                androidx.compose.foundation.BorderStroke(
                    width = 1.25.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                )
            } else {
                androidx.compose.foundation.BorderStroke(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
            },
        modifier = modifier.padding(vertical = 4.dp).run { if (!enabled) alpha(0.32f) else this },
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    icon?.invoke()
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    minLines = 2,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 32.dp),
                )
            }
            action?.invoke()
        }
    }
}

@Composable
internal fun Header(modifier: Modifier = Modifier, icon: ImageVector, title: String) {
    Column(modifier = modifier) {
        Icon(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            imageVector = icon,
            contentDescription = null,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier =
                Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp, bottom = 8.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DownloadTypeSelectionGroup(
    modifier: Modifier = Modifier,
    typeEntries: List<DownloadType>,
    selectedType: DownloadType?,
    onSelect: (DownloadType) -> Unit,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        items(typeEntries) { type ->
            FilterChip(
                selected = selectedType == type,
                onClick = { onSelect(type) },
                label = {
                    Text(
                        text = type.label(),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = if (selectedType == type) {
                    {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else null,
            )
        }
    }
}

@Composable
private fun Preset(
    modifier: Modifier = Modifier,
    preference: DownloadUtil.DownloadPreferences,
    downloadType: DownloadType?,
    selected: Boolean,
    showEditIcon: Boolean,
    onEdit: () -> Unit,
    onClick: () -> Unit,
) {
    val description =
        when (downloadType) {
            Audio -> PreferenceStrings.getAudioPresetText(preference)
            Video -> PreferenceStrings.getVideoPresetText(preference)
            DownloadType.Subtitle -> PreferenceStrings.getSubtitlePresetText(preference)
            Command -> stringResource(R.string.custom_command)
            Playlist -> PreferenceStrings.getVideoPresetText(preference)
            else -> ""
        }

    SingleChoiceItem(
        modifier = modifier,
        title = stringResource(R.string.preset),
        desc = description,
        icon = {
            Icon(
                imageVector = if (selected) Icons.Filled.SettingsSuggest else Icons.Outlined.SettingsSuggest,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        selected = selected,
        action = if (showEditIcon) {
            {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = stringResource(R.string.edit),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else null,
        onClick = onClick,
    )
}

@Composable
private fun Custom(
    modifier: Modifier = Modifier,
    selected: Boolean,
    enabled: Boolean = true,
    downloadType: DownloadType? = null,
    onClick: () -> Unit,
) {
    val icon = when (downloadType) {
        Audio -> if (selected) Icons.Filled.MusicNote else Icons.Outlined.MusicNote
        DownloadType.Subtitle -> if (selected) Icons.Filled.Subtitles else Icons.Outlined.Subtitles
        else -> if (selected) Icons.Filled.VideoFile else Icons.Outlined.VideoFile
    }

    val desc = when (downloadType) {
        Audio -> stringResource(R.string.audio_format_sheet_desc)
        DownloadType.Subtitle -> stringResource(R.string.subtitle_format_sheet_desc)
        else -> stringResource(R.string.custom_format_selection_desc)
    }

    SingleChoiceItem(
        modifier = modifier,
        title = stringResource(R.string.custom),
        desc = desc,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        selected = selected,
        enabled = enabled,
        onClick = onClick,
    )
}

private enum class ActionButton {
    FetchInfo,
    Download,
    StartTask,
}

@Composable
private fun ActionButton.Icon() {
    Icon(
        imageVector =
            when (this) {
                FetchInfo -> Icons.AutoMirrored.Filled.ArrowForward
                Download -> Icons.Outlined.FileDownload
                StartTask -> Icons.Filled.DownloadDone
            },
        contentDescription = null,
        modifier = Modifier.size(18.dp),
    )
}

@Composable
private fun InlinePresetQuickBar(
    selectedType: DownloadType?,
    preferences: DownloadUtil.DownloadPreferences,
    onPreferencesUpdate: (DownloadUtil.DownloadPreferences) -> Unit,
) {
    fun refreshPrefs() {
        val updated = DownloadUtil.DownloadPreferences.createFromPreferences()
        onPreferencesUpdate(updated.copy(forceRedownload = preferences.forceRedownload))
    }

    when (selectedType) {
        Video,
        Playlist -> {
            val resolutions = listOf(0, 1, 2, 3, 4, 5, 6, 7)
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(resolutions.size) { idx ->
                    val resCode = resolutions[idx]
                    val isSelected = !preferences.formatSorting && preferences.videoResolution == resCode
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            FORMAT_SORTING.updateBoolean(false)
                            VIDEO_QUALITY.updateInt(resCode)
                            refreshPrefs()
                        },
                        label = {
                            Text(
                                text = PreferenceStrings.getVideoResolutionDesc(resCode),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
        }
        Audio -> {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val qualityOptions =
                    listOf(
                        NOT_SPECIFIED to null,
                        HIGH to "192k",
                        MEDIUM to "128k",
                        LOW to "64k",
                    )
                items(qualityOptions.size) { idx ->
                    val (code, shortLabel) = qualityOptions[idx]
                    val isSelected =
                        !preferences.formatSorting &&
                            !preferences.convertAudio &&
                            preferences.audioQuality == code
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            FORMAT_SORTING.updateBoolean(false)
                            AUDIO_CONVERT.updateBoolean(false)
                            AUDIO_QUALITY.updateInt(code)
                            if (code == NOT_SPECIFIED) {
                                AUDIO_FORMAT.updateInt(DEFAULT)
                                USE_CUSTOM_AUDIO_PRESET.updateBoolean(false)
                            } else {
                                USE_CUSTOM_AUDIO_PRESET.updateBoolean(true)
                            }
                            refreshPrefs()
                        },
                        label = {
                            Text(
                                text = shortLabel ?: stringResource(R.string.best_quality),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
                item {
                    val isMp3 = !preferences.formatSorting && preferences.convertAudio && preferences.audioConvertFormat == CONVERT_MP3
                    FilterChip(
                        selected = isMp3,
                        onClick = {
                            FORMAT_SORTING.updateBoolean(false)
                            AUDIO_CONVERT.updateBoolean(true)
                            AUDIO_CONVERSION_FORMAT.updateInt(CONVERT_MP3)
                            USE_CUSTOM_AUDIO_PRESET.updateBoolean(true)
                            refreshPrefs()
                        },
                        label = { Text("MP3", style = MaterialTheme.typography.labelSmall) },
                    )
                }
                item {
                    val isM4a = !preferences.formatSorting && preferences.convertAudio && preferences.audioConvertFormat == CONVERT_M4A
                    FilterChip(
                        selected = isM4a,
                        onClick = {
                            FORMAT_SORTING.updateBoolean(false)
                            AUDIO_CONVERT.updateBoolean(true)
                            AUDIO_CONVERSION_FORMAT.updateInt(CONVERT_M4A)
                            USE_CUSTOM_AUDIO_PRESET.updateBoolean(true)
                            refreshPrefs()
                        },
                        label = { Text("M4A", style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
        DownloadType.Subtitle -> {
            val subFormats =
                listOf(
                    CONVERT_SRT to "SRT",
                    CONVERT_VTT to "VTT",
                    CONVERT_ASS to "ASS",
                    NOT_CONVERT to null,
                )
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(subFormats.size) { idx ->
                    val (code, label) = subFormats[idx]
                    val isSelected = preferences.convertSubtitle == code
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            CONVERT_SUBTITLE.updateInt(code)
                            refreshPrefs()
                        },
                        label = {
                            Text(
                                text = label ?: stringResource(R.string.original_format),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
        }
        else -> {}
    }
}

@Composable
private fun ActionButton.Label(downloadSummary: String = "") {
    Text(
        when (this) {
            FetchInfo -> stringResource(R.string.proceed)
            Download ->
                if (downloadSummary.isNotBlank()) {
                    stringResource(R.string.download_summary_cta, downloadSummary)
                } else {
                    stringResource(R.string.download)
                }
            StartTask -> stringResource(R.string.start)
        },
        modifier = Modifier.padding(start = 8.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ActionButtons(
    modifier: Modifier = Modifier,
    canProceed: Boolean,
    selectedType: DownloadType?,
    useFormatSelection: Boolean,
    downloadSummary: String = "",
    onCancel: () -> Unit,
    onFetchInfo: () -> Unit,
    onDownload: () -> Unit,
    onTaskStart: () -> Unit,
) {
    val action =
        if (selectedType == Command) {
            StartTask
        } else if (selectedType == Playlist || useFormatSelection) {
            FetchInfo
        } else {
            Download
        }

    Row(
        modifier = modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButtonWithIcon(
            onClick = onCancel,
            icon = Icons.Outlined.Cancel,
            text = stringResource(R.string.cancel),
        )
        Button(
            modifier = Modifier,
            onClick = {
                when (action) {
                    FetchInfo -> onFetchInfo()
                    Download -> onDownload()
                    StartTask -> onTaskStart()
                }
            },
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            enabled = canProceed,
        ) {
            AnimatedContent(
                targetState = action,
                label = "",
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220, delayMillis = 90))).togetherWith(
                        fadeOut(animationSpec = tween(90))
                    )
                },
            ) { action ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    action.Icon()
                    action.Label(downloadSummary = downloadSummary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleLanguageSelector(
    modifier: Modifier = Modifier,
    preference: DownloadUtil.DownloadPreferences,
    videoInfo: VideoInfo? = null,
    selected: Boolean = false,
    onLanguageChange: (String) -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }

    val currentLang = com.junkfood.seal.util.PreferenceStrings.getSubtitleLanguageDesc(
        preference.subtitleLanguage
    )

    SingleChoiceItem(
        modifier = modifier,
        title = stringResource(R.string.subtitle_language_selection),
        desc = currentLang,
        icon = { Icon(Icons.Outlined.Subtitles, null) },
        selected = selected,
        onClick = { showDialog = true },
    )

    if (showDialog) {
        SubtitleLanguagePickerDialog(
            initialLanguage = preference.subtitleLanguage,
            videoInfo = videoInfo,
            onDismissRequest = { showDialog = false },
            onConfirm = {
                onLanguageChange(it)
                showDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitleLanguagePickerDialog(
    initialLanguage: String,
    videoInfo: VideoInfo? = null,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val availableSubs: Map<String, List<SubtitleFormat>> = videoInfo?.subtitles ?: emptyMap()
    val availableAutoCaptions: Map<String, List<SubtitleFormat>> = videoInfo?.automaticCaptions ?: emptyMap()
    val hasFetchedSubs = availableSubs.isNotEmpty() || availableAutoCaptions.isNotEmpty()

    var selectedCodes by remember {
        mutableStateOf(
            initialLanguage.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        )
    }
    var customText by remember { mutableStateOf(initialLanguage) }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.subtitle_language_selection)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (hasFetchedSubs) {
                    Text(
                        text = stringResource(R.string.suggested),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        for ((code, formats) in availableSubs.entries.take(24)) {
                            val name = formats.firstOrNull()?.name ?: code
                            val isSelected = selectedCodes.contains(code)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedCodes = if (isSelected) selectedCodes - code else selectedCodes + code
                                    customText = selectedCodes.joinToString(",")
                                },
                                label = { Text("$name [$code]") }
                            )
                        }
                    }

                    if (availableAutoCaptions.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.auto_generated_subtitles),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            for ((code, formats) in availableAutoCaptions.entries.take(24)) {
                                val name = formats.firstOrNull()?.name ?: "$code (auto)"
                                val isSelected = selectedCodes.contains(code)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedCodes = if (isSelected) selectedCodes - code else selectedCodes + code
                                        customText = selectedCodes.joinToString(",")
                                    },
                                    label = { Text("$name [$code]") }
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    Text(
                        text = stringResource(R.string.select_language),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 12.dp)
                    ) {
                        val presets = listOf(
                            "ar" to "العربية",
                            "en" to "English",
                            "fr" to "Français",
                            "es" to "Español",
                            "all" to stringResource(R.string.all_languages),
                        )
                        presets.forEach { (code, label) ->
                            val isAllPreset = code == "all"
                            val isSelected = if (isAllPreset) {
                                selectedCodes.contains("all") || selectedCodes.isEmpty()
                            } else {
                                selectedCodes.contains(code)
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isAllPreset) {
                                        selectedCodes = setOf("all")
                                        customText = "all"
                                    } else {
                                        val cleaned = selectedCodes.filterNot { it.equals("all", ignoreCase = true) }.toSet()
                                        selectedCodes = if (isSelected) cleaned - code else cleaned + code
                                        customText = selectedCodes.joinToString(",")
                                    }
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = customText,
                    onValueChange = {
                        customText = it
                        selectedCodes = it.split(",").map { s -> s.trim() }.filter { s -> s.isNotEmpty() }.toSet()
                    },
                    label = { Text(stringResource(R.string.select_language)) },
                    placeholder = { Text(stringResource(R.string.subtitle_language_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val finalLang = customText.trim().ifEmpty {
                    if (selectedCodes.contains("all")) "all" else ""
                }
                onConfirm(finalLang)
            }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
