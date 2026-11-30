package com.junkfood.seal.ui.page.videolist

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.component.FilledTonalButtonWithIcon
import com.junkfood.seal.ui.component.LongTapTextButton
import com.junkfood.seal.ui.component.OutlinedButtonWithIcon
import com.junkfood.seal.ui.component.SealModalBottomSheet
import com.junkfood.seal.ui.theme.AmbientGlowBox
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.ToastUtil
import com.junkfood.seal.util.toHttpsUrl

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoDetailDrawer(
    sheetState: SheetState,
    info: DownloadedVideoInfo,
    isFileAvailable: Boolean = true,
    onDismissRequest: () -> Unit = {},
    onDelete: () -> Unit = {},
    onPlayFile: ((String) -> Unit)? = null,
    onTrimMedia: ((java.io.File) -> Unit)? = null,
    onAdjustSubtitle: ((java.io.File) -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    val view = LocalView.current
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current

    val onReDownload =
        remember(info) {
            {
                context.startActivity(
                    Intent(context, com.junkfood.seal.MainActivity::class.java).apply {
                        action = Intent.ACTION_SEND
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, info.videoUrl)
                        putExtra("force_redownload", true)
                    }
                )
            }
        }

    val localFile = remember(info.videoPath) {
        if (info.videoPath.startsWith("content://", ignoreCase = true)) null
        else java.io.File(info.videoPath).takeIf { it.exists() }
    }
    val canTrim = remember(localFile) {
        localFile != null && (FileUtil.isVideoFile(localFile) || FileUtil.isAudioFile(localFile))
    }
    val canAdjustSub = remember(localFile) {
        localFile != null && FileUtil.isSubtitleFile(localFile)
    }

    val shareTitle = stringResource(id = R.string.share)
    with(info) {
        VideoDetailDrawerImpl(
            sheetState = sheetState,
            title = videoTitle,
            author = videoAuthor,
            url = videoUrl,
            extractor = extractor,
            thumbnailUrl = thumbnailUrl.toHttpsUrl().ifBlank { videoPath },
            isFileAvailable = isFileAvailable,
            onReDownload = onReDownload,
            onDismissRequest = onDismissRequest,
            onPlayFile = if (isFileAvailable && onPlayFile != null) {
                {
                    view.slightHapticFeedback()
                    onDismissRequest()
                    onPlayFile(videoPath)
                }
            } else null,
            onDelete = {
                view.slightHapticFeedback()
                onDismissRequest()
                onDelete()
            },
            onOpenLink = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onDismissRequest()
                runCatching { uriHandler.openUri(videoUrl) }
            },
            onOpenExternal = {
                view.slightHapticFeedback()
                onDismissRequest()
                FileUtil.openFile(path = videoPath) {
                    ToastUtil.makeToastSuspend(context.getString(R.string.file_unavailable))
                }
            },
            onShareFile = {
                view.slightHapticFeedback()
                val shareIntent = FileUtil.createIntentForSharingFile(videoPath)
                if (shareIntent != null) {
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, shareTitle))
                    }.onFailure {
                        ToastUtil.makeToast(context.getString(R.string.share_failed_msg))
                    }
                } else {
                    ToastUtil.makeToast(context.getString(R.string.share_failed_msg))
                }
            },
            onTrimMedia = if (canTrim && onTrimMedia != null && localFile != null) {
                {
                    view.slightHapticFeedback()
                    onDismissRequest()
                    onTrimMedia(localFile)
                }
            } else null,
            onAdjustSubtitle = if (canAdjustSub && onAdjustSubtitle != null && localFile != null) {
                {
                    view.slightHapticFeedback()
                    onDismissRequest()
                    onAdjustSubtitle(localFile)
                }
            } else null,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoDetailDrawerImpl(
    sheetState: SheetState =
        with(LocalDensity.current) {
            SheetState(
                skipPartiallyExpanded = true,
                positionalThreshold = { 56.dp.toPx() },
                velocityThreshold = { 125.dp.toPx() },
                initialValue = SheetValue.Hidden,
            )
        },
    title: String = stringResource(id = R.string.video_title_sample_text),
    author: String = stringResource(id = R.string.video_creator_sample_text),
    url: String = "https://www.example.com",
    extractor: String = "",
    thumbnailUrl: String = "",
    onDismissRequest: () -> Unit = {},
    isFileAvailable: Boolean = true,
    onPlayFile: (() -> Unit)? = null,
    onReDownload: (() -> Unit) = {},
    onDelete: () -> Unit = {},
    onOpenLink: () -> Unit = {},
    onOpenExternal: (() -> Unit)? = null,
    onShareFile: () -> Unit = {},
    onTrimMedia: (() -> Unit)? = null,
    onAdjustSubtitle: (() -> Unit)? = null,
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    SealModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismissRequest,
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        AmbientGlowBox(
            model = thumbnailUrl.takeIf { it.isNotBlank() },
            intensity = 1.05f,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                if (extractor.isNotBlank() && extractor != "null") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        Text(
                            text = extractor,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
                SelectionContainer {
                    Text(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                if (author != "playlist" && author != "null" && author.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            text = author,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Row(modifier = Modifier.padding(vertical = 6.dp).fillMaxWidth()) {
            LongTapTextButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(url))
                    ToastUtil.makeToast(context.getString(R.string.link_copied))
                },
                onClickLabel = stringResource(id = R.string.copy_link),
                onLongClick = onOpenLink,
                onLongClickLabel = stringResource(R.string.open_url),
            ) {
                Icon(Icons.Outlined.Link, stringResource(R.string.video_url))
                Text(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    text = url,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 16.dp, bottom = 12.dp)
                    .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            OutlinedButtonWithIcon(
                onClick = onDelete,
                icon = Icons.Outlined.Delete,
                text = stringResource(R.string.remove),
            )
            if (isFileAvailable) {
                if (onPlayFile != null) {
                    FilledTonalButtonWithIcon(
                        onClick = onPlayFile,
                        icon = Icons.Outlined.PlayCircle,
                        text = stringResource(R.string.play_playback),
                    )
                }
                if (onTrimMedia != null) {
                    OutlinedButtonWithIcon(
                        onClick = onTrimMedia,
                        icon = Icons.Outlined.ContentCut,
                        text = stringResource(R.string.trim_media),
                    )
                }
                if (onAdjustSubtitle != null) {
                    OutlinedButtonWithIcon(
                        onClick = onAdjustSubtitle,
                        icon = Icons.Outlined.Subtitles,
                        text = stringResource(R.string.subtitle_adjust_title),
                    )
                }
                if (onOpenExternal != null) {
                    OutlinedButtonWithIcon(
                        onClick = onOpenExternal,
                        icon = Icons.AutoMirrored.Outlined.OpenInNew,
                        text = stringResource(R.string.open_with),
                    )
                }
                FilledTonalButtonWithIcon(
                    onClick = onShareFile,
                    icon = Icons.Outlined.Share,
                    text = stringResource(R.string.share),
                )
            } else {
                FilledTonalButtonWithIcon(
                    onClick = onReDownload,
                    icon = Icons.Outlined.FileDownload,
                    text = stringResource(R.string.redownload),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ),
                )
            }
        }
    }
}
