package com.junkfood.seal.ui.page.downloadv2.configure

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junkfood.seal.R
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.TaskFactory
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.component.MediaImage
import com.junkfood.seal.ui.component.PlaylistItem
import com.junkfood.seal.ui.component.SealModalBottomSheet
import com.junkfood.seal.ui.theme.AmbientGlowBox
import com.junkfood.seal.util.toHttpsUrl
import com.junkfood.seal.ui.page.download.PlaylistSelectionDialog
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SelectionState
import com.junkfood.seal.ui.page.settings.format.AudioQuickSettingsDialog
import com.junkfood.seal.ui.page.settings.format.SubtitleQuickSettingsDialog
import com.junkfood.seal.ui.page.settings.format.VideoQuickSettingsDialog
import com.junkfood.seal.util.AUDIO_CONVERSION_FORMAT
import com.junkfood.seal.util.AUDIO_CONVERT
import com.junkfood.seal.util.AUDIO_FORMAT
import com.junkfood.seal.util.AUDIO_QUALITY
import com.junkfood.seal.util.CONVERT_SUBTITLE
import com.junkfood.seal.util.DEFAULT
import com.junkfood.seal.util.DownloadType
import com.junkfood.seal.util.DownloadType.Audio
import com.junkfood.seal.util.DownloadType.Video
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.EXTRACT_AUDIO
import com.junkfood.seal.util.FORMAT_SELECTION
import com.junkfood.seal.util.FORMAT_SORTING
import com.junkfood.seal.util.NOT_SPECIFIED
import com.junkfood.seal.util.PlaylistResult
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.PreferenceUtil.updateInt
import com.junkfood.seal.util.PreferenceUtil.updateString
import com.junkfood.seal.util.SUBTITLE_LANGUAGE
import com.junkfood.seal.util.USE_CUSTOM_AUDIO_PRESET
import com.junkfood.seal.util.VIDEO_FORMAT
import com.junkfood.seal.util.VIDEO_QUALITY
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistSelectionPage(
    state: SelectionState.PlaylistSelection,
    downloader: DownloaderV2 = koinInject(),
    onActionPost: (com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action) -> Unit = {},
    onNavigateToCookieGeneratorPage: (String) -> Unit = {},
    onDismissRequest: () -> Unit = {},
) {
    var preferences by remember(state) {
        mutableStateOf(state.preferences)
    }
    var showVideoPresetDialog by remember { mutableStateOf(false) }
    var showAudioPresetDialog by remember { mutableStateOf(false) }
    var showSubtitlePresetDialog by remember { mutableStateOf(false) }
    var taskList by remember { mutableStateOf(emptyList<TaskFactory.TaskWithState>()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

    var showConfigurationSheet by remember { mutableStateOf(false) }

    val configureSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val onDismissConfigurationSheet: () -> Unit = {
        showConfigurationSheet = false
    }

    SealModalBottomSheet(
        sheetState = sheetState,
        contentPadding = PaddingValues(),
        onDismissRequest = onBack,
    ) {
        val currentGlobalType = PreferenceUtil.getDownloadType()
        val initialPlaylistType = when (state.initialDownloadType) {
            Audio, Video, DownloadType.Subtitle -> state.initialDownloadType
            else -> when {
                state.preferences.skipDownload && state.preferences.downloadSubtitle -> DownloadType.Subtitle
                state.preferences.extractAudio -> Audio
                currentGlobalType == Audio || currentGlobalType == Video || currentGlobalType == DownloadType.Subtitle -> currentGlobalType
                currentGlobalType == null -> null
                else -> Video
            }
        }

        AnimatedContent(
            targetState = showConfigurationSheet,
            label = "PlaylistSheetContent",
        ) { inConfigure ->
            if (!inConfigure) {
                PlaylistSelectionPageImpl(
                    result = state.result,
                    preferences = preferences,
                    onDismissRequest = onBack,
                ) {
                    taskList = it
                    showConfigurationSheet = true
                }
            } else {
                ConfigurePagePlaylistVariant(
                    modifier = Modifier,
                    initialDownloadType = initialPlaylistType,
                    initialUseFormatSelection = FORMAT_SELECTION.getBoolean(),
                    initialForceRedownload = state.preferences.forceRedownload,
                    batchCount = taskList.size,
                    preferences = preferences,
                    onPreferencesUpdate = { preferences = it },
                    onPresetEdit = { type ->
                        when (type) {
                            Audio -> showAudioPresetDialog = true

                            Video -> showVideoPresetDialog = true

                            DownloadType.Subtitle -> showSubtitlePresetDialog = true

                            else -> {}
                        }
                    },
                    onNavigateToCookieGeneratorPage = { cookieUrl ->
                        showConfigurationSheet = false
                        onNavigateToCookieGeneratorPage(cookieUrl)
                    },
                    onDismissRequest = onDismissConfigurationSheet,
                    onDownload = { type, useFormatSelection ->
                        PreferenceUtil.updateDownloadType(type)
                        EXTRACT_AUDIO.updateBoolean(type == Audio)
                        FORMAT_SELECTION.updateBoolean(useFormatSelection)
                        val updatedPreferences = preferences.copy(
                            downloadPlaylist = true,
                            extractAudio = type == Audio,
                            skipDownload = type == DownloadType.Subtitle,
                            downloadSubtitle = if (type == DownloadType.Subtitle) true else preferences.downloadSubtitle,
                            autoSubtitle = preferences.autoSubtitle,
                            autoTranslatedSubtitles = preferences.autoTranslatedSubtitles,
                        )

                        val selectedIndices = taskList.mapNotNull {
                            (it.task.type as? com.junkfood.seal.download.Task.TypeInfo.Playlist)?.index
                        }.sorted()
                        val playlistUrl = state.result.originalUrl ?: state.result.webpageUrl.toString()
                        val updatedTasks = if (selectedIndices.isNotEmpty() && !state.result.entries.isNullOrEmpty()) {
                            TaskFactory.createWithPlaylistResult(
                                playlistUrl = playlistUrl,
                                indexList = selectedIndices,
                                playlistResult = state.result,
                                preferences = updatedPreferences,
                            )
                        } else {
                            val isSubOnly = type == DownloadType.Subtitle
                            taskList.map {
                                val oldState = it.state
                                val oldViewState = oldState.viewState
                                it.copy(
                                    task = it.task.copy(preferences = updatedPreferences),
                                    state = oldState.copy(
                                        viewState = oldViewState.copy(
                                            isSubOnly = isSubOnly,
                                            title = if (isSubOnly && !oldViewState.title.startsWith("[Subtitle]")) "[Subtitle] ${oldViewState.title}" else oldViewState.title
                                        )
                                    )
                                )
                            }
                        }

                        if (useFormatSelection) {
                            val firstUrl = updatedTasks.firstOrNull()?.task?.url
                            if (firstUrl != null) {
                                if (type == DownloadType.Subtitle) {
                                    onActionPost(
                                        com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action.FetchPlaylistSubtitleFormats(
                                            firstVideoUrl = firstUrl,
                                            preferences = updatedPreferences,
                                            playlistTasks = updatedTasks
                                        )
                                    )
                                } else {
                                    onActionPost(
                                        com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action.FetchFormats(
                                            url = firstUrl,
                                            audioOnly = type == Audio,
                                            preferences = updatedPreferences,
                                            playlistTasks = updatedTasks,
                                        )
                                    )
                                }
                            }
                            showConfigurationSheet = false
                        } else {
                            updatedTasks.forEach(downloader::enqueue)
                            showConfigurationSheet = false
                            onBack()
                        }
                    },
                )
            }
        }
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
                preferences = DownloadUtil.DownloadPreferences.createFromPreferences()
                    .copy(forceRedownload = preferences.forceRedownload)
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
                preferences = DownloadUtil.DownloadPreferences.createFromPreferences()
                    .copy(forceRedownload = preferences.forceRedownload)
            },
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
                preferences = DownloadUtil.DownloadPreferences.createFromPreferences()
                    .copy(forceRedownload = preferences.forceRedownload)
            },
            onDismissRequest = { showSubtitlePresetDialog = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistSelectionPageImpl(
    result: PlaylistResult,
    preferences: DownloadUtil.DownloadPreferences = DownloadUtil.DownloadPreferences.createFromPreferences(),
    onDismissRequest: () -> Unit = {},
    onConfirmSelection: (List<TaskFactory.TaskWithState>) -> Unit,
) {
    val view = LocalView.current

    val selectedItems =
        rememberSaveable(
            saver =
                listSaver<MutableList<Int>, Int>(
                    save = {
                        if (it.isNotEmpty()) {
                            it.toList()
                        } else {
                            emptyList()
                        }
                    },
                    restore = { it.toMutableStateList() },
                )
        ) {
            mutableStateListOf()
        }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var showDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val playlistCount = result.entries?.size ?: 0

    val indexedEntries = remember(result.entries) {
        (result.entries ?: emptyList()).mapIndexed { indexFromZero, entry ->
            (indexFromZero + 1) to entry
        }
    }

    val filteredEntries = remember(indexedEntries, searchQuery) {
        if (searchQuery.isBlank()) indexedEntries
        else {
            indexedEntries.filter { (index, entry) ->
                index.toString().contains(searchQuery.trim(), ignoreCase = true) ||
                    entry.title?.contains(searchQuery, ignoreCase = true) == true ||
                    entry.channel?.contains(searchQuery, ignoreCase = true) == true ||
                    entry.uploader?.contains(searchQuery, ignoreCase = true) == true
            }
        }
    }
    val filteredIndices = remember(filteredEntries) { filteredEntries.map { it.first } }
    val allFilteredSelected =
        filteredIndices.isNotEmpty() && filteredIndices.all { selectedItems.contains(it) }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                title = {
                    Text(
                        text =
                            if (selectedItems.isEmpty())
                                stringResource(id = R.string.download_playlist)
                            else
                                stringResource(id = R.string.selected_item_count)
                                    .format(selectedItems.size),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDismissRequest) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.close))
                    }
                },
                actions = {
                    val safePlaylistUrl =
                        result.originalUrl?.takeIf { it.isNotBlank() && it != "null" }
                            ?: result.webpageUrl?.takeIf { it.isNotBlank() && it != "null" }
                            ?: ""
                    if (selectedItems.isEmpty() && playlistCount > 0 && safePlaylistUrl.isNotBlank()) {
                        FilledTonalButton(
                            modifier = Modifier.padding(end = 8.dp),
                            onClick = {
                                view.slightHapticFeedback()
                                val allIndices = (1..playlistCount).toList()
                                selectedItems.clear()
                                selectedItems.addAll(allIndices)
                                onConfirmSelection(
                                    TaskFactory.createWithPlaylistResult(
                                        playlistUrl = safePlaylistUrl,
                                        indexList = allIndices,
                                        playlistResult = result,
                                        preferences = preferences,
                                    )
                                )
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FileDownload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.download_all_count, playlistCount))
                        }
                    } else {
                        TextButton(
                            modifier = Modifier.padding(end = 8.dp),
                            onClick = {
                                view.slightHapticFeedback()
                                onConfirmSelection(
                                    TaskFactory.createWithPlaylistResult(
                                        playlistUrl = safePlaylistUrl,
                                        indexList = selectedItems.sorted(),
                                        playlistResult = result,
                                        preferences = preferences,
                                    )
                                )
                            },
                            enabled = selectedItems.isNotEmpty() && safePlaylistUrl.isNotBlank(),
                        ) {
                            Text(text = stringResource(R.string.start_download))
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.Center,
            ) {
                HorizontalDivider(modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier =
                            Modifier.selectable(
                                selected = allFilteredSelected,
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = {
                                    view.slightHapticFeedback()
                                    if (allFilteredSelected) {
                                        selectedItems.removeAll(filteredIndices.toSet())
                                    } else {
                                        val existing = selectedItems.toSet()
                                        selectedItems.addAll(filteredIndices.filter { it !in existing })
                                    }
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            modifier = Modifier.padding(16.dp),
                            checked = allFilteredSelected,
                            onCheckedChange = null,
                        )
                        Text(
                            text =
                                if (searchQuery.isBlank()) {
                                    stringResource(R.string.select_all)
                                } else if (allFilteredSelected) {
                                    stringResource(R.string.deselect_all_matching)
                                } else {
                                    stringResource(R.string.select_all_matching, filteredIndices.size)
                                },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        modifier = Modifier.padding(end = 4.dp),
                        onClick = {
                            view.slightHapticFeedback()
                            val currentSet = selectedItems.toSet()
                            val toSelect = filteredIndices.filter { it !in currentSet }
                            selectedItems.removeAll(filteredIndices.toSet())
                            selectedItems.addAll(toSelect)
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = stringResource(R.string.invert_selection),
                        )
                    }
                    IconButton(
                        modifier = Modifier.padding(end = 4.dp),
                        enabled = playlistCount > 0,
                        onClick = {
                            view.slightHapticFeedback()

                            showDialog = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                            contentDescription = stringResource(R.string.download_range_selection),
                        )
                    }
                }
            }
        },
    ) { paddings ->
        Column(modifier = Modifier.padding(paddings)) {
            com.junkfood.seal.ui.component.SealSearchBar(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                text = searchQuery,
                autoFocus = false,
                placeholderText = stringResource(R.string.search),
                onValueChange = { searchQuery = it },
            )
            LazyColumn {
                item(key = "header_desc") {
                    val coverThumb =
                        remember(result.entries) {
                            result.entries?.firstNotNullOfOrNull { entry ->
                                entry.thumbnails?.lastOrNull()?.url?.takeIf { it.isNotBlank() }?.toHttpsUrl()
                            } ?: ""
                        }
                    AmbientGlowBox(
                        model = coverThumb.takeIf { it.isNotBlank() },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        intensity = 0.9f,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (coverThumb.isNotBlank()) {
                                    MediaImage(
                                        modifier = Modifier.width(104.dp).clip(RoundedCornerShape(10.dp)),
                                        imageModel = coverThumb,
                                        isAudio = false,
                                        contentDescription = null,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = result.title.orEmpty().ifBlank { stringResource(R.string.playlist) },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val creator = result.channel ?: result.uploader ?: ""
                                    if (creator.isNotBlank() && creator != "null") {
                                        Text(
                                            text = creator,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.download_selection_desc).format(
                                            listOfNotNull(
                                                result.title?.takeIf { it.isNotBlank() },
                                                playlistCount.takeIf { it > 0 }?.toString(),
                                            ).joinToString(" • ").ifBlank { playlistCount.toString() }
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredEntries.isEmpty()) {
                    item(key = "empty_search") {
                        Text(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            text = stringResource(R.string.no_matching_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                itemsIndexed(
                    items = filteredEntries,
                    key = { _, (index, _) -> index },
                ) { _, (index, entry) ->
                    TooltipBox(
                        state = rememberTooltipState(),
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
                        tooltip = { PlainTooltip { Text(text = entry.title?.let { "$index. $it" } ?: index.toString()) } },
                    ) {
                        PlaylistItem(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            imageModel = entry.thumbnails?.lastOrNull()?.url?.toHttpsUrl() ?: "",
                            title = entry.title?.let { "$index. $it" } ?: index.toString(),
                            author =
                                entry.channel
                                    ?: entry.uploader
                                    ?: result.channel
                                    ?: result.uploader,
                            selected = selectedItems.contains(index),
                            onClick = {
                                if (selectedItems.contains(index)) selectedItems.remove(index)
                                else selectedItems.add(index)
                            },
                        )
                    }
                }
            }
        }
    }
    if (showDialog) {
        PlaylistSelectionDialog(
            playlistInfo = result,
            onDismissRequest = { showDialog = false },
            onConfirm = {
                selectedItems.clear()
                selectedItems.addAll(it)
            },
        )
    }
}
