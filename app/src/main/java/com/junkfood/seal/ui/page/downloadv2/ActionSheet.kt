package com.junkfood.seal.ui.page.downloadv2

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowUp
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.download.FakeDownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction
import com.junkfood.seal.download.Task.ViewState
import com.junkfood.seal.ui.common.AsyncImageImpl
import com.junkfood.seal.ui.common.LocalFixedColorRoles
import com.junkfood.seal.ui.common.cinematicGlass
import com.junkfood.seal.ui.common.formatters.DurationFormatter
import com.junkfood.seal.ui.common.formatters.FileSizeFormatter
import com.junkfood.seal.ui.component.ActionSheetItem
import com.junkfood.seal.ui.component.ActionSheetPrimaryButton
import com.junkfood.seal.ui.component.SealModalBottomSheet
import com.junkfood.seal.ui.page.downloadv2.configure.PreferencesMock
import com.junkfood.seal.ui.theme.AmbientGlowBox
import com.junkfood.seal.ui.theme.ErrorTonalPalettes
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.Format
import com.junkfood.seal.util.toBitrateText
import com.junkfood.seal.util.toFileSizeText
import com.junkfood.seal.util.toHttpsUrl
import com.junkfood.seal.util.toLocalizedString
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@Composable
private fun ShareButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.secondaryFixed,
        contentColor = LocalFixedColorRoles.current.onSecondaryFixedVariant,
        imageVector = Icons.Rounded.Share,
        text = stringResource(R.string.share),
        onClick = onClick,
    )
}

@Composable
private fun PlayButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.primaryFixed,
        contentColor = LocalFixedColorRoles.current.onPrimaryFixedVariant,
        imageVector = Icons.Rounded.PlayArrow,
        text = stringResource(R.string.open_file),
        onClick = onClick,
    )
}

@Composable
private fun ResumeButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.tertiaryFixed,
        contentColor = LocalFixedColorRoles.current.onTertiaryFixedVariant,
        imageVector = Icons.Outlined.RestartAlt,
        text = stringResource(R.string.resume),
        onClick = onClick,
    )
}

@Composable
private fun RedownloadButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.tertiaryFixed,
        contentColor = LocalFixedColorRoles.current.onTertiaryFixedVariant,
        imageVector = Icons.Outlined.RestartAlt,
        text = stringResource(R.string.redownload),
        onClick = onClick,
    )
}

@Composable
private fun AdjustSubtitleButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.secondaryFixed,
        contentColor = LocalFixedColorRoles.current.onSecondaryFixedVariant,
        imageVector = Icons.Outlined.Subtitles,
        text = stringResource(R.string.adjust_timing),
        onClick = onClick,
    )
}

@Composable
private fun PauseButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.secondaryFixed,
        contentColor = LocalFixedColorRoles.current.onSecondaryFixedVariant,
        imageVector = Icons.Outlined.Pause,
        text = stringResource(R.string.pause),
        onClick = onClick,
    )
}

@Composable
private fun PrioritizeButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.primaryFixed,
        contentColor = LocalFixedColorRoles.current.onPrimaryFixedVariant,
        imageVector = Icons.Outlined.KeyboardDoubleArrowUp,
        text = stringResource(R.string.prioritize_download),
        onClick = onClick,
    )
}

@Composable
private fun PreviewButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.tertiaryFixed,
        contentColor = LocalFixedColorRoles.current.onTertiaryFixedVariant,
        imageVector = Icons.Outlined.PlayCircleOutline,
        text = stringResource(R.string.preview_media),
        onClick = onClick,
    )
}

@Composable
private fun TrimButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.secondaryFixed,
        contentColor = LocalFixedColorRoles.current.onSecondaryFixedVariant,
        imageVector = Icons.Outlined.ContentCut,
        text = stringResource(R.string.trim_media),
        onClick = onClick,
    )
}

@Composable
private fun ErrorReportButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = ErrorTonalPalettes.accent1(80.0),
        contentColor = ErrorTonalPalettes.accent1(10.0),
        imageVector = Icons.Outlined.ErrorOutline,
        text = stringResource(R.string.copy_error_report),
        onClick = onClick,
    )
}

@Composable
private fun DeleteButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        imageVector = Icons.Outlined.Delete,
        outlineColor = MaterialTheme.colorScheme.outlineVariant,
        text = stringResource(R.string.delete),
        onClick = onClick,
    )
}

@Composable
private fun CancelButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        imageVector = Icons.Outlined.Cancel,
        text = stringResource(R.string.cancel),
        onClick = onClick,
    )
}

@Composable
private fun DownloadLogButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = LocalFixedColorRoles.current.secondaryFixed,
        contentColor = LocalFixedColorRoles.current.onSecondaryFixedVariant,
        imageVector = Icons.AutoMirrored.Outlined.TextSnippet,
        text = stringResource(R.string.show_logs),
        onClick = onClick,
    )
}

@Composable
private fun CopyURLButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        outlineColor = MaterialTheme.colorScheme.outlineVariant,
        imageVector = Icons.Outlined.ContentCopy,
        text = stringResource(R.string.copy_link),
        onClick = onClick,
    )
}

@Composable
private fun OpenVideoURLButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        outlineColor = MaterialTheme.colorScheme.outlineVariant,
        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
        text = stringResource(R.string.open_url),
        onClick = onClick,
    )
}

@Composable
private fun OpenThumbnailURLButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        outlineColor = MaterialTheme.colorScheme.outlineVariant,
        imageVector = Icons.Outlined.Image,
        text = stringResource(R.string.thumbnail),
        onClick = onClick,
    )
}

@Composable
private fun OpenFolderButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionSheetPrimaryButton(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        outlineColor = MaterialTheme.colorScheme.outlineVariant,
        imageVector = Icons.Outlined.FolderOpen,
        text = stringResource(R.string.open_folder),
        onClick = onClick,
    )
}

@Composable
fun Title(imageModel: Any?, title: String, author: String, downloadState: DownloadState) {
    val modelStr = imageModel?.toString().orEmpty().toHttpsUrl()
    AmbientGlowBox(
        model = modelStr.takeIf { it.isNotBlank() },
        intensity = 1.15f,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .cinematicGlass(cornerRadius = 18.dp, accentGlowAlpha = 0.14f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (modelStr.isNotBlank()) {
                AsyncImageImpl(
                    modifier =
                        Modifier.width(96.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp)),
                    model = modelStr,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f).height(IntrinsicSize.Min)) {
                Column {
                    Text(
                        text = title.ifBlank { stringResource(R.string.fetching_video_details) },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                    )
                    if (author.isNotBlank() && author != "null" && author != "playlist") {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Spacer(Modifier.height(8.dp))

                ListItemStateText(downloadState = downloadState)
            }
        }
    }
}

@Composable
fun SheetContent(
    task: Task,
    viewState: ViewState,
    downloadState: DownloadState,
    onDismissRequest: () -> Unit,
    onActionPost: (Task, UiAction) -> Unit,
) {
    LazyColumn {
        item {
            Title(
                imageModel = viewState.thumbnailUrl,
                title = viewState.title,
                author = viewState.uploader,
                downloadState = downloadState,
            )
        }

        item {
            LazyRow(
                modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                ActionButtons(
                    task = task,
                    downloadState = downloadState,
                    viewState = viewState,
                    onDismissRequest = onDismissRequest,
                    onActionPost = onActionPost,
                )
            }
        }

        item { ActionSheetInfo(task = task, viewState = viewState) }
    }
}

fun LazyListScope.ActionButtons(
    task: Task,
    downloadState: DownloadState,
    viewState: ViewState,
    onDismissRequest: () -> Unit,
    onActionPost: (Task, UiAction) -> Unit,
) {
    when (downloadState) {
        is Canceled -> {
            item(key = "ResumeButton") {
                ResumeButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.Resume)
                    onDismissRequest()
                }
            }
            item(key = "RedownloadButton") {
                RedownloadButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.Redownload)
                    onDismissRequest()
                }
            }
        }
        is Completed -> {
            val path = downloadState.filePath
            val isPlayableUri = !path.isNullOrBlank()
            val isLocalFile = isPlayableUri && !path!!.startsWith("content://") && File(path).exists()
            val isSubtitleFile = path != null && (
                path.endsWith(".srt", ignoreCase = true) ||
                    path.endsWith(".vtt", ignoreCase = true) ||
                    path.endsWith(".ass", ignoreCase = true) ||
                    path.endsWith(".lrc", ignoreCase = true)
            )
            if (isPlayableUri && (path!!.startsWith("content://") || File(path).exists())) {
                item(key = "PlayButton") {
                    PlayButton(modifier = Modifier.animateItem()) {
                        onActionPost(task, UiAction.OpenFile(path))
                        onDismissRequest()
                    }
                }
            }
            if (isLocalFile) {
                item(key = "OpenFolderButton") {
                    OpenFolderButton(modifier = Modifier.animateItem()) {
                        val folder = File(path!!).parentFile?.absolutePath ?: App.videoDownloadDir
                        FileUtil.openDirectory(folder)
                        onDismissRequest()
                    }
                }
            }
            if (isLocalFile && (FileUtil.isVideoFile(path!!) || FileUtil.isAudioFile(path) || isSubtitleFile)) {
                item(key = "PreviewButton") {
                    PreviewButton(modifier = Modifier.animateItem()) {
                        onActionPost(task, UiAction.PreviewMedia(path))
                        onDismissRequest()
                    }
                }
            }
            if (isPlayableUri) {
                item(key = "ShareButton") {
                    ShareButton(modifier = Modifier.animateItem()) {
                        onActionPost(task, UiAction.ShareFile(path))
                    }
                }
            }
            if (isLocalFile && (FileUtil.isVideoFile(path!!) || FileUtil.isAudioFile(path))) {
                item(key = "TrimButton") {
                    TrimButton(modifier = Modifier.animateItem()) {
                        onActionPost(task, UiAction.TrimMedia(path))
                        onDismissRequest()
                    }
                }
            }
            if (isLocalFile && (path!!.endsWith(".srt", ignoreCase = true) || path.endsWith(".vtt", ignoreCase = true))) {
                item(key = "AdjustSubtitleButton") {
                    AdjustSubtitleButton(modifier = Modifier.animateItem()) {
                        onActionPost(task, UiAction.AdjustSubtitle(path))
                        onDismissRequest()
                    }
                }
            }
            item(key = "RedownloadButton") {
                RedownloadButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.Redownload)
                    onDismissRequest()
                }
            }
        }
        is Error -> {
            item(key = "ResumeButton") {
                ResumeButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.Resume)
                    onDismissRequest()
                }
            }
            item(key = "RedownloadButton") {
                RedownloadButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.Redownload)
                    onDismissRequest()
                }
            }
            item(key = "ErrorReportButton") {
                ErrorReportButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.CopyErrorReport(downloadState.throwable))
                }
            }
        }
        is FetchingInfo,
        ReadyWithInfo,
        Idle,
        is Running -> {
            item(key = "PauseButton") {
                PauseButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.Pause)
                    onDismissRequest()
                }
            }
            if (downloadState !is Running) {
                item(key = "PrioritizeButton") {
                    PrioritizeButton(modifier = Modifier.animateItem()) {
                        onActionPost(task, UiAction.Prioritize)
                        onDismissRequest()
                    }
                }
            }
            item(key = "CancelButton") {
                CancelButton(modifier = Modifier.animateItem()) {
                    onActionPost(task, UiAction.Cancel)
                    onDismissRequest()
                }
            }
        }
    }
    val effectiveUrl = viewState.url.ifBlank { task.url }
    item(key = "DeleteButton") {
        DeleteButton(modifier = Modifier.animateItem()) {
            onActionPost(task, UiAction.Delete)
            onDismissRequest()
        }
    }
    if (effectiveUrl.isNotBlank()) {
        item(key = "CopyURLButton") {
            CopyURLButton(modifier = Modifier.animateItem()) {
                onActionPost(task, UiAction.CopyVideoURL)
            }
        }
    }
    if (effectiveUrl.startsWith("http", ignoreCase = true)) {
        item(key = "OpenVideoURLButton") {
            OpenVideoURLButton(modifier = Modifier.animateItem()) {
                onActionPost(task, UiAction.OpenVideoURL(effectiveUrl))
            }
        }
    }
    if (!viewState.thumbnailUrl.isNullOrEmpty() && viewState.thumbnailUrl.startsWith("http", ignoreCase = true)) {
        item(key = "OpenThumbnailURLButton") {
            OpenThumbnailURLButton(modifier = Modifier.animateItem()) {
                onActionPost(task, UiAction.OpenThumbnailURL(viewState.thumbnailUrl))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SheetPreview() {
    val sheetState =
        with(LocalDensity.current) {
            SheetState(
                initialValue = SheetValue.Expanded,
                skipPartiallyExpanded = true,
                velocityThreshold = { 56.dp.toPx() },
                positionalThreshold = { 125.dp.toPx() },
            )
        }

    var downloadState: DownloadState by remember { mutableStateOf(Running(Job(), "", 0.58f)) }

    val fakeStateList =
        listOf(
            Running(Job(), "", 0.58f),
            Error(throwable = Throwable(), RestartableAction.Download),
            FetchingInfo(Job(), ""),
            Canceled(RestartableAction.Download),
            ReadyWithInfo,
            Idle,
            Completed(null),
        )
    LaunchedEffect(Unit) {
        while (true) {
            fakeStateList.forEach {
                downloadState = it
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    val context = LocalContext.current
    val downloader = FakeDownloaderV2
    val scope = rememberCoroutineScope()

    val viewState =
        ViewState(
            title = "video title looooooooooooooooooooooooooooong title sample",
            uploader = "author loooooooooooooooooooooonggggggggggggggggg",
            videoFormats =
                listOf(
                    Format(
                        vcodec = "vp9",
                        resolution = "1280x720",
                        vbr = 129400.0,
                        fileSize = 11451400.0,
                    )
                ),
            audioOnlyFormats = listOf(Format(acodec = "mp4a", abr = 129.0, fileSize = 114514.0)),
        )

    SealTheme {
        Surface() {
            SealModalBottomSheet(
                contentPadding = PaddingValues(),
                onDismissRequest = {},
                sheetState = sheetState,
            ) {
                SheetContent(
                    task = Task(url = "https://www.example.com", preferences = PreferencesMock),
                    viewState = viewState,
                    downloadState = downloadState,
                    onDismissRequest = { scope.launch { sheetState.hide() } },
                ) { task, action ->
                }
            }
        }
    }
}

@Composable
fun ActionSheetInfo(modifier: Modifier = Modifier, task: Task, viewState: ViewState) {
    with(viewState) {
        Column(modifier = modifier) {
            HorizontalDivider()
            Text(
                stringResource(R.string.media_info),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
            )
            ActionSheetItem(
                text = {
                    Text(
                        task.timeCreated.toLocalizedString(),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val durationStr = durationMs?.takeIf { it > 0L }?.let { DurationFormatter.format(it) } ?: ""
                    val sizeStr = if (fileSizeApproxBytes > 0L) FileSizeFormatter.format(fileSizeApproxBytes) else ""
                    val details = listOf(durationStr, sizeStr).filter { it.isNotBlank() }.joinToString(" · ")
                    if (details.isNotBlank()) {
                        Text(
                            details,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Outlined.FileDownload, contentDescription = null)
                },
            )

            val dur = (durationMs ?: 0L) / 1000.0

            videoFormats?.forEachIndexed { _index, fmt ->
                val index = _index + 1
                val formatBitrate = fmt.tbr ?: fmt.vbr ?: fmt.abr ?: 0.0
                val estimatedSize = fmt.fileSize ?: fmt.fileSizeApprox ?: (formatBitrate.takeIf { it > 0.0 }?.times(dur * 125))
                val fileSizeText = estimatedSize.toFileSizeText()
                val bitRateText = fmt.vbr.toBitrateText()
                val codecText = fmt.vcodec?.substringBefore(delimiter = ".")?.uppercase(Locale.US) ?: ""

                val note = fmt.formatNote.orEmpty().ifBlank { fmt.resolution ?: "Video" }
                val title = "Video #$index · $note"
                val details =
                    listOfNotNull(
                        fmt.resolution?.takeIf { it.isNotBlank() },
                        codecText.takeIf { it.isNotBlank() },
                        bitRateText.takeIf { it.isNotBlank() },
                        fileSizeText.takeIf { it.isNotBlank() }
                    ).joinToString(separator = " · ")

                ActionSheetItem(
                    text = {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text(details, style = MaterialTheme.typography.bodySmall)
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Outlined.VideoFile, contentDescription = null)
                    },
                )
            }

            val audioFormats: List<Format> = buildList {
                videoFormats?.filter { it.containsAudio() }?.let { addAll(it) }
                audioOnlyFormats?.let { addAll(it) }
            }

            audioFormats.forEachIndexed { _index, fmt ->
                val index = _index + 1
                val formatBitrate = fmt.tbr ?: fmt.vbr ?: fmt.abr ?: 0.0
                val estimatedSize = fmt.fileSize ?: fmt.fileSizeApprox ?: (formatBitrate.takeIf { it > 0.0 }?.times(dur * 125))
                val fileSizeText = estimatedSize.toFileSizeText()
                val bitRateText = fmt.abr.toBitrateText()
                val codecText = fmt.acodec?.substringBefore(delimiter = ".")?.uppercase(Locale.US) ?: ""

                val note = fmt.formatNote.orEmpty().ifBlank { codecText.ifBlank { "Audio" } }
                val title = "Audio #$index · $note"
                val details =
                    listOfNotNull(
                        codecText.takeIf { it.isNotBlank() },
                        bitRateText.takeIf { it.isNotBlank() },
                        fileSizeText.takeIf { it.isNotBlank() }
                    ).joinToString(separator = " · ")

                ActionSheetItem(
                    text = {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text(details, style = MaterialTheme.typography.bodySmall)
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Outlined.AudioFile, contentDescription = null)
                    },
                )
            }

            val safeUrl = url.ifBlank { task.url }
            val safeSource = extractorKey.takeIf { it.isNotBlank() && it != "null" }
            if (safeSource != null || safeUrl.isNotBlank()) {
                ActionSheetItem(
                    text = {
                        Text(
                            text = if (safeSource != null) stringResource(R.string.source_label, safeSource)
                            else stringResource(R.string.video_url),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (safeUrl.isNotBlank()) {
                            Text(text = safeUrl, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    leadingIcon = { Icon(imageVector = Icons.Outlined.Link, contentDescription = null) },
                )
            }
        }
    }
}
