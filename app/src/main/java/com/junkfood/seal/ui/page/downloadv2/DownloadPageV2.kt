package com.junkfood.seal.ui.page.downloadv2

import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.ui.common.GlassTier
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.common.LocalBottomNavBarPadding
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.LocalFixedColorRoles
import com.junkfood.seal.ui.common.LocalWindowWidthState
import com.junkfood.seal.ui.common.cinematicGlass
import com.junkfood.seal.ui.component.SealModalBottomSheet
import com.junkfood.seal.ui.component.SelectionGroupDefaults
import com.junkfood.seal.ui.component.SelectionGroupItem
import com.junkfood.seal.ui.component.SelectionGroupRow
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action
import com.junkfood.seal.ui.page.downloadv2.configure.Config
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialog
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.page.downloadv2.configure.FormatPage
import com.junkfood.seal.ui.page.downloadv2.configure.PlaylistSelectionPage
import com.junkfood.seal.ui.page.downloadv2.configure.PlaylistSyncDialog
import com.junkfood.seal.ui.page.downloadv2.configure.PreferencesMock
import com.junkfood.seal.ui.page.downloadv2.menu.DownloadPageMenuSheet
import com.junkfood.seal.ui.page.downloadv2.menu.SortOption
import com.junkfood.seal.ui.page.downloadv2.menu.ViewOptionsState
import com.junkfood.seal.ui.svg.DynamicColorImageVectors
import com.junkfood.seal.ui.svg.drawablevectors.download
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.util.CELLULAR_DOWNLOAD
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.ENABLE_EXPERIMENTAL_FEATURES
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.PreferenceUtil.updateInt
import com.junkfood.seal.util.PreferenceUtil.updateString
import com.junkfood.seal.util.QUEUE_SORT_OPTION
import com.junkfood.seal.util.QUEUE_VIEW_OPTIONS
import com.junkfood.seal.util.SocialMediaUrlNormalizer
import com.junkfood.seal.util.findURLsFromString
import com.junkfood.seal.util.getErrorReport
import com.junkfood.seal.util.makeToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private const val TAG = "DownloadPageV2"

/*
 * FIX: "Unresolved reference 'selected'" / "Unresolved reference 'retry'"
 *
 * SelectionHeader() referenced R.string.selected and R.string.retry, but those
 * string resource entries don't exist in res/values/strings.xml (or weren't
 * added yet), so aapt never generated those R.string fields for the compiler
 * to resolve. Rather than leaving the build broken, SelectionHeader below uses
 * plain literal strings for these two labels.
 *
 * To restore proper localization, add these two entries to
 * res/values/strings.xml (and any values-xx/strings.xml translations you keep)
 * and then switch the two literals back to stringResource(R.string.selected)
 * and stringResource(R.string.retry):
 *
 *   <string name="selected">selected</string>
 *   <string name="retry">Retry</string>
 */

private object ClipboardSessionTracker {
    @Volatile var lastInspectedTimestamp: Long = -1L
    @Volatile var lastDetectedCandidateUrl: String? = null
}

enum class Filter {
    All,
    Downloading,
    Finished,
    Video,
    Audio,
    Subtitle,
    Canceled;

    @Composable
    @ReadOnlyComposable
    fun label(): String =
        when (this) {
            All -> stringResource(R.string.all)
            Downloading -> stringResource(R.string.status_downloading)
            Finished -> stringResource(R.string.status_completed)
            Video -> stringResource(R.string.video)
            Audio -> stringResource(R.string.audio)
            Subtitle -> stringResource(R.string.subtitle)
            Canceled -> stringResource(R.string.status_canceled)
        }

    fun predict(entry: Pair<Task, Task.State>): Boolean {
        val (task, state) = entry
        val downloadState = state.downloadState
        return when (this) {
            All -> true
            Downloading -> {
                downloadState is FetchingInfo ||
                    downloadState is Idle ||
                    downloadState is ReadyWithInfo ||
                    downloadState is Running ||
                    (downloadState as? Task.DownloadState.Canceled)?.isPaused == true
            }
            Finished -> {
                downloadState is Completed
            }
            Video -> {
                !state.viewState.isSubOnly &&
                    !task.preferences.extractAudio &&
                    !(task.preferences.skipDownload && task.preferences.downloadSubtitle)
            }
            Audio -> {
                !state.viewState.isSubOnly &&
                    task.preferences.extractAudio &&
                    !task.preferences.skipDownload
            }
            Subtitle -> {
                task.preferences.skipDownload && task.preferences.downloadSubtitle || state.viewState.isSubOnly
            }
            Canceled -> {
                downloadState is Error || (downloadState is Task.DownloadState.Canceled && !downloadState.isPaused)
            }
        }
    }
}

sealed interface UiAction {
    data class OpenFile(val filePath: String?) : UiAction

    data class ShareFile(val filePath: String?) : UiAction

    data class OpenThumbnailURL(val url: String) : UiAction

    data object CopyVideoURL : UiAction

    data class OpenVideoURL(val url: String) : UiAction

    data object Cancel : UiAction

    data object Pause : UiAction

    data object Delete : UiAction

    data object Resume : UiAction

    data object Redownload : UiAction

    data class CopyErrorReport(val throwable: Throwable) : UiAction

    data class AdjustSubtitle(val filePath: String) : UiAction

    data object Prioritize : UiAction

    data class PreviewMedia(val filePath: String) : UiAction

    data class TrimMedia(val filePath: String) : UiAction
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadPageV2(
    modifier: Modifier = Modifier,
    onMenuOpen: (() -> Unit) = {},
    dialogViewModel: DownloadDialogViewModel,
    downloader: DownloaderV2 = koinInject(),
    onPostAction: (Action) -> Unit = { dialogViewModel.postAction(it) },
    onRequireDownloadPermission: ((() -> Unit) -> Unit) = { it() },
    onRequestBackgroundPermission: () -> Unit = {},
    onOpenProUpgrade: () -> Unit = {},
) {
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val pendingSyncUrl by dialogViewModel.pendingPlaylistSyncUrl.collectAsStateWithLifecycle()

    DownloadPageImplV2(
        modifier = modifier,
        taskDownloadStateMap = downloader.getTaskStateMap(),
        downloadCallback = {
            view.slightHapticFeedback()
            onPostAction(Action.ShowSheet())
        },
        externalPlaylistSyncUrl = pendingSyncUrl,
        onConsumeExternalPlaylistSyncUrl = { dialogViewModel.consumePlaylistSyncUrl() },
        onQuickDownloadUrl = { url ->
            view.slightHapticFeedback()
            onPostAction(
                Action.DownloadWithPreset(
                    urlList = listOf(url),
                    preferences = DownloadUtil.DownloadPreferences.createFromPreferences(),
                )
            )
        },
        onConfigureUrl = { url ->
            view.slightHapticFeedback()
            onPostAction(Action.ShowSheet(listOf(url), bypassConfigure = true))
        },
        onAllowCellularNow = {
            downloader.allowCellularOnceAndProcessQueue()
        },
        isMeteredBlockedCheck = { downloader.isMeteredNetworkBlocked() },
        onRequestBackgroundPermission = onRequestBackgroundPermission,
        hasPausedForBackgroundPermissionCheck = { downloader.hasTasksPausedForBackgroundPermission() },
        onRequireDownloadPermission = onRequireDownloadPermission,
        onMenuOpen = onMenuOpen,
        onOpenProUpgrade = onOpenProUpgrade,
        onRemoveTasks = { tasks -> downloader.removeAll(tasks) },
    ) { task, action ->
        view.slightHapticFeedback()
        when (action) {
            UiAction.Cancel -> downloader.cancel(task)
            UiAction.Pause -> downloader.pause(task)
            UiAction.Delete -> downloader.remove(task)
            UiAction.Resume -> onRequireDownloadPermission { downloader.restart(task) }
            UiAction.Redownload -> onRequireDownloadPermission { downloader.redownload(task) }
            UiAction.Prioritize -> {
                downloader.prioritize(task)
                context.makeToast(context.getString(R.string.priority_moved_to_top))
            }
            is UiAction.CopyErrorReport -> {
                clipboardManager.setText(
                    AnnotatedString(getErrorReport(action.throwable, task.url))
                )
                context.makeToast(R.string.error_copied)
            }
            UiAction.CopyVideoURL -> {
                clipboardManager.setText(AnnotatedString(task.url))
                context.makeToast(R.string.link_copied)
            }
            is UiAction.OpenFile -> {
                action.filePath?.let {
                    FileUtil.openFile(path = it) { context.makeToast(R.string.file_unavailable) }
                }
            }
            is UiAction.OpenThumbnailURL -> {
                uriHandler.openUri(action.url)
            }
            is UiAction.OpenVideoURL -> {
                uriHandler.openUri(action.url)
            }
            is UiAction.ShareFile -> {
                val shareTitle = context.getString(R.string.share)
                val shareIntent = FileUtil.createIntentForSharingFile(action.filePath)
                if (shareIntent != null) {
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, shareTitle))
                    }.onFailure {
                        context.makeToast(R.string.share_failed_msg)
                    }
                } else {
                    context.makeToast(R.string.share_failed_msg)
                }
            }
            else -> {}
        }
    }

}

@Composable
private operator fun PaddingValues.plus(other: PaddingValues): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        top = calculateTopPadding() + other.calculateTopPadding(),
        bottom = calculateBottomPadding() + other.calculateBottomPadding(),
        start =
            calculateStartPadding(layoutDirection) + other.calculateStartPadding(layoutDirection),
        end = calculateEndPadding(layoutDirection) + other.calculateEndPadding(layoutDirection),
    )
}

private const val HeaderSpacingDp = 4

sealed interface QueueUiItem {
    data class SingleTask(val item: Pair<Task, Task.State>) : QueueUiItem
    data class PlaylistBatch(
        val playlistTitle: String,
        val playlistUrl: String = "",
        val batchType: PlaylistBatchType,
        val tasks: List<Pair<Task, Task.State>>
    ) : QueueUiItem
}

private sealed interface PendingQueueConfirmAction {
    val message: String
    data class TasksOnly(val tasks: List<Task>, override val message: String) : PendingQueueConfirmAction
    data class TasksAndFiles(
        val tasks: List<Task>,
        val filePaths: List<String>,
        override val message: String,
    ) : PendingQueueConfirmAction
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadPageImplV2(
    modifier: Modifier = Modifier,
    taskDownloadStateMap: SnapshotStateMap<Task, Task.State>,
    downloadCallback: () -> Unit = {},
    externalPlaylistSyncUrl: String? = null,
    onConsumeExternalPlaylistSyncUrl: () -> Unit = {},
    onQuickDownloadUrl: ((String) -> Unit)? = null,
    onConfigureUrl: ((String) -> Unit)? = null,
    onAllowCellularNow: (() -> Unit)? = null,
    isMeteredBlockedCheck: () -> Boolean = {
        !CELLULAR_DOWNLOAD.getBoolean() &&
            runCatching { App.connectivityManager.isActiveNetworkMetered }.getOrDefault(false)
    },
    onRequestBackgroundPermission: () -> Unit = {},
    hasPausedForBackgroundPermissionCheck: () -> Boolean = { false },
    onRequireDownloadPermission: ((() -> Unit) -> Unit) = { it() },
    onMenuOpen: (() -> Unit) = {},
    onOpenProUpgrade: () -> Unit = {},
    onRemoveTasks: ((List<Task>) -> Unit)? = null,
    onActionPost: (Task, UiAction) -> Unit,
) {
    val removeTasksBatch: (List<Task>) -> Unit = { list ->
        if (onRemoveTasks != null) {
            onRemoveTasks(list)
        } else {
            list.forEach { onActionPost(it, UiAction.Delete) }
        }
    }
    var activeFilter by rememberSaveable { mutableStateOf(Filter.All) }
    var sortOption by remember {
        mutableStateOf(
            SortOption.entries.getOrElse(QUEUE_SORT_OPTION.getInt()) { SortOption.DateNewest }
        )
    }
    var viewOptions by remember {
        mutableStateOf(parseQueueViewOptions(QUEUE_VIEW_OPTIONS.getString()))
    }
    fun updateSortOption(next: SortOption) {
        sortOption = next
        QUEUE_SORT_OPTION.updateInt(next.ordinal)
    }
    fun updateViewOptions(next: ViewOptionsState) {
        viewOptions = next
        QUEUE_VIEW_OPTIONS.updateString(encodeQueueViewOptions(next))
    }
    var pendingConfirmAction by remember { mutableStateOf<PendingQueueConfirmAction?>(null) }
    var isMenuSheetOpen by remember { mutableStateOf(false) }
    var showPlaylistSyncDialog by remember { mutableStateOf(false) }
    var playlistSyncInitialUrl by remember { mutableStateOf("") }
    LaunchedEffect(externalPlaylistSyncUrl) {
        if (!externalPlaylistSyncUrl.isNullOrBlank()) {
            playlistSyncInitialUrl = externalPlaylistSyncUrl
            showPlaylistSyncDialog = true
            onConsumeExternalPlaylistSyncUrl()
        }
    }
    var selectedTasks by remember { mutableStateOf<Set<Task>>(emptySet()) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var adjustingSubtitleFile by remember { mutableStateOf<java.io.File?>(null) }
    var previewMediaFile by remember { mutableStateOf<java.io.File?>(null) }
    var trimMediaFile by remember { mutableStateOf<java.io.File?>(null) }
    val isSelectionMode = selectedTasks.isNotEmpty()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val menuSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    var detectedClipboardUrl by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardUrls by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var lastHandledClipTimestamp by rememberSaveable { mutableLongStateOf(ClipboardSessionTracker.lastInspectedTimestamp) }
    var isMeteredBlocked by remember { mutableStateOf(false) }
    var canRunInBackground by remember {
        mutableStateOf(com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(context))
    }

    fun dismissClipboardBanner(url: String) {
        val normalized = SocialMediaUrlNormalizer.normalizeUrl(url)
        dismissedClipboardUrls = (dismissedClipboardUrls + url + normalized).distinct().takeLast(20)
        if (ClipboardSessionTracker.lastDetectedCandidateUrl == url ||
            ClipboardSessionTracker.lastDetectedCandidateUrl == normalized
        ) {
            ClipboardSessionTracker.lastDetectedCandidateUrl = null
        }
        detectedClipboardUrl = null
    }

    fun isUrlInQueueOrDismissed(candidate: String): Boolean {
        val normalized = SocialMediaUrlNormalizer.normalizeUrl(candidate)
        if (candidate in dismissedClipboardUrls || normalized in dismissedClipboardUrls) return true
        return taskDownloadStateMap.keys.any {
            it.url == candidate ||
                it.url == normalized ||
                SocialMediaUrlNormalizer.normalizeUrl(it.url) == normalized
        }
    }

    fun refreshSmartBanners() {
        isMeteredBlocked = isMeteredBlockedCheck()
        canRunInBackground =
            com.junkfood.seal.util.PermissionManager.canRunDownloadsInBackground(context)

        if (onQuickDownloadUrl == null && onConfigureUrl == null) {
            detectedClipboardUrl = null
            return
        }

        val sysClipboard =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        if (sysClipboard != null) {
            if (!sysClipboard.hasPrimaryClip()) {
                detectedClipboardUrl = null
                return
            }
            val clipDesc = sysClipboard.primaryClipDescription
            val isTextClip =
                clipDesc == null ||
                    clipDesc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                    clipDesc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) ||
                    clipDesc.hasMimeType("text/*")
            if (!isTextClip) {
                detectedClipboardUrl = null
                return
            }
            val clipTimestamp =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) clipDesc?.timestamp ?: -1L else -1L
            if (
                clipTimestamp > 0L &&
                    (clipTimestamp == lastHandledClipTimestamp ||
                        clipTimestamp == ClipboardSessionTracker.lastInspectedTimestamp)
            ) {
                lastHandledClipTimestamp = clipTimestamp
                val existing = detectedClipboardUrl ?: ClipboardSessionTracker.lastDetectedCandidateUrl
                detectedClipboardUrl =
                    if (existing != null && !isUrlInQueueOrDismissed(existing)) existing else null
                return
            }
            if (clipTimestamp > 0L) {
                lastHandledClipTimestamp = clipTimestamp
                ClipboardSessionTracker.lastInspectedTimestamp = clipTimestamp
            }
            // On Android 12+ (API 31+), inspect system TextClassifier confidence before calling getText()
            // so plain non-URL text never triggers an OS "pasted from clipboard" popup or unnecessary scan.
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    clipDesc != null &&
                    clipDesc.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE
            ) {
                val urlScore =
                    clipDesc.getConfidenceScore(android.view.textclassifier.TextClassifier.TYPE_URL)
                if (urlScore < 0.5f) {
                    ClipboardSessionTracker.lastDetectedCandidateUrl = null
                    detectedClipboardUrl = null
                    return
                }
            }
        }

        val clipText = clipboardManager.getText()?.text.orEmpty()
        val matched = findURLsFromString(clipText, firstMatchOnly = true).firstOrNull().orEmpty()
        val validCandidate =
            matched.takeIf {
                it.isNotBlank() &&
                    com.junkfood.seal.util.SocialMediaUrlNormalizer.isSmartBannerCandidate(
                        url = it,
                        sourceTextLength = clipText.length,
                    )
            }
        ClipboardSessionTracker.lastDetectedCandidateUrl = validCandidate
        detectedClipboardUrl =
            if (validCandidate != null && !isUrlInQueueOrDismissed(validCandidate)) {
                validCandidate
            } else {
                null
            }
    }

    LaunchedEffect(Unit) { refreshSmartBanners() }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSmartBanners()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val filteredMap by
        remember(activeFilter, sortOption, taskDownloadStateMap, searchQuery) {
            derivedStateOf {
                val filtered = taskDownloadStateMap.filter { (task, state) ->
                    val matchesFilter = activeFilter.predict(task to state)
                    val matchesSearch = searchQuery.isBlank() ||
                            state.viewState.title.contains(searchQuery, ignoreCase = true) ||
                            state.viewState.uploader.contains(searchQuery, ignoreCase = true) ||
                            task.url.contains(searchQuery, ignoreCase = true)
                    matchesFilter && matchesSearch
                }
                filtered.toList().sortedWith(Comparator { a, b ->
                    when (sortOption) {
                        SortOption.DateNewest -> b.first.timeCreated.compareTo(a.first.timeCreated)
                        SortOption.DateOldest -> a.first.timeCreated.compareTo(b.first.timeCreated)
                        SortOption.NameAZ -> a.second.viewState.title.compareTo(b.second.viewState.title, ignoreCase = true)
                        SortOption.NameZA -> b.second.viewState.title.compareTo(a.second.viewState.title, ignoreCase = true)
                        SortOption.SizeLargest -> b.second.viewState.fileSizeApproxBytes.compareTo(a.second.viewState.fileSizeApproxBytes)
                        SortOption.SizeSmallest -> a.second.viewState.fileSizeApproxBytes.compareTo(b.second.viewState.fileSizeApproxBytes)
                        SortOption.Status -> {
                            statusSortOrder(a.second.downloadState).compareTo(statusSortOrder(b.second.downloadState))
                        }
                    }
                })
            }
        }

    val queueUiItems by remember(filteredMap) {
        derivedStateOf {
            val result = mutableListOf<QueueUiItem>()
            val processedBatchKeys = mutableSetOf<Triple<String, String, PlaylistBatchType>>()

            // Group only genuine playlist tasks
            val allPlaylistGroups = mutableMapOf<Triple<String, String, PlaylistBatchType>, MutableList<Pair<Task, Task.State>>>()
            filteredMap.forEach { pair ->
                val task = pair.first
                val isSubtitle = task.preferences.skipDownload && task.preferences.downloadSubtitle
                val isAudio = task.preferences.extractAudio && !isSubtitle
                val playlistInfo = task.type as? Task.TypeInfo.Playlist
                val isPlaylist = playlistInfo != null && (playlistInfo.playlistUrl.isNotBlank() || playlistInfo.playlistTitle.isNotBlank())
                if (isPlaylist && playlistInfo != null) {
                    val batchType = when {
                        isSubtitle -> PlaylistBatchType.SUBTITLE
                        isAudio -> PlaylistBatchType.AUDIO
                        else -> PlaylistBatchType.VIDEO
                    }
                    val rawTitle = playlistInfo.playlistTitle.ifBlank { "Playlist" }
                    val playlistUrl = playlistInfo.playlistUrl
                    val key = Triple(rawTitle, playlistUrl, batchType)
                    allPlaylistGroups.getOrPut(key) { mutableListOf() }.add(pair)
                }
            }

            // Iterate in the exact sorted order
            filteredMap.forEach { pair ->
                val task = pair.first
                val isSubtitle = task.preferences.skipDownload && task.preferences.downloadSubtitle
                val isAudio = task.preferences.extractAudio && !isSubtitle
                val playlistInfo = task.type as? Task.TypeInfo.Playlist
                val isPlaylist = playlistInfo != null && (playlistInfo.playlistUrl.isNotBlank() || playlistInfo.playlistTitle.isNotBlank())
                if (isPlaylist && playlistInfo != null) {
                    val batchType = when {
                        isSubtitle -> PlaylistBatchType.SUBTITLE
                        isAudio -> PlaylistBatchType.AUDIO
                        else -> PlaylistBatchType.VIDEO
                    }
                    val rawTitle = playlistInfo.playlistTitle.ifBlank { "Playlist" }
                    val playlistUrl = playlistInfo.playlistUrl
                    val key = Triple(rawTitle, playlistUrl, batchType)

                    if (!processedBatchKeys.contains(key)) {
                        processedBatchKeys.add(key)
                        val tasks = allPlaylistGroups[key] ?: mutableListOf(pair)
                        if (tasks.size > 1) {
                            val sortedTasks = tasks.sortedBy { (it.first.type as? Task.TypeInfo.Playlist)?.index ?: 0 }
                            result.add(
                                QueueUiItem.PlaylistBatch(
                                    playlistTitle = rawTitle,
                                    playlistUrl = playlistUrl,
                                    batchType = batchType,
                                    tasks = sortedTasks,
                                )
                            )
                        } else {
                            result.add(QueueUiItem.SingleTask(pair))
                        }
                    }
                } else {
                    result.add(QueueUiItem.SingleTask(pair))
                }
            }

            result
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var selectedTask by remember { mutableStateOf<Task?>(null) }
    var sheetTaskSnapshot by remember { mutableStateOf<Pair<Task, Task.State>?>(null) }
    var isActionSheetHiding by remember { mutableStateOf(false) }
    var pendingAfterActionSheet by remember { mutableStateOf<(() -> Unit)?>(null) }
    val view = LocalView.current

    fun closeActionSheet(afterClose: (() -> Unit)? = null) {
        if (afterClose != null) {
            pendingAfterActionSheet = afterClose
        }
        if (isActionSheetHiding) return
        isActionSheetHiding = true
        scope.launch {
            try {
                if (sheetState.isVisible) {
                    sheetState.hide()
                }
            } catch (_: Throwable) {
            } finally {
                val pending = pendingAfterActionSheet
                pendingAfterActionSheet = null
                selectedTask = null
                sheetTaskSnapshot = null
                isActionSheetHiding = false
                pending?.invoke()
            }
        }
    }

    fun showActionSheet(task: Task) {
        view.slightHapticFeedback()
        pendingAfterActionSheet = null
        isActionSheetHiding = false
        sheetTaskSnapshot = taskDownloadStateMap[task]?.let { task to it }
        selectedTask = task
    }

    fun toggleSelection(task: Task) {
        selectedTasks = if (selectedTasks.contains(task)) {
            selectedTasks - task
        } else {
            selectedTasks + task
        }
    }

    LaunchedEffect(selectedTask, taskDownloadStateMap.size) {
        val currentSelected = selectedTask ?: return@LaunchedEffect
        val liveEntry = taskDownloadStateMap[currentSelected]
        if (liveEntry != null) {
            sheetTaskSnapshot = currentSelected to liveEntry
        } else if (!isActionSheetHiding) {
            closeActionSheet()
        }
    }

    val bottomNavPadding = LocalBottomNavBarPadding.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        floatingActionButtonPosition = if (isSelectionMode) androidx.compose.material3.FabPosition.Center else androidx.compose.material3.FabPosition.End,
        floatingActionButton = {
            if (isSelectionMode) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(bottom = bottomNavPadding),
                    contentAlignment = Alignment.Center
                ) {
                    SelectionBottomBar(
                        selectedCount = selectedTasks.size,
                        onPauseSelected = {
                            selectedTasks.forEach { onActionPost(it, UiAction.Pause) }
                            selectedTasks = emptySet()
                        },
                        onResumeSelected = {
                            selectedTasks.filter { taskDownloadStateMap[it]?.downloadState is Task.DownloadState.Restartable }
                                .forEach { onActionPost(it, UiAction.Resume) }
                            selectedTasks = emptySet()
                        },
                        onCancelSelected = {
                            selectedTasks.forEach { onActionPost(it, UiAction.Cancel) }
                            selectedTasks = emptySet()
                        },
                        onDeleteSelected = {
                            val list = selectedTasks.toList()
                            if (list.isNotEmpty()) {
                                pendingConfirmAction = PendingQueueConfirmAction.TasksOnly(
                                    tasks = list,
                                    message = context.getString(R.string.confirm_delete_queue_msg, list.size),
                                )
                            }
                        },
                        onSelectAll = {
                            val visibleTasks = filteredMap.map { it.first }.toSet()
                            selectedTasks = if (visibleTasks.isNotEmpty() && selectedTasks.containsAll(visibleTasks)) {
                                selectedTasks - visibleTasks
                            } else {
                                selectedTasks + visibleTasks
                            }
                        },
                        modifier = Modifier
                    )
                }
            } else {
                FABs(
                    modifier = Modifier.padding(bottom = bottomNavPadding + 14.dp),
                    downloadCallback = downloadCallback,
                )
            }
        },
    ) { windowInsetsPadding ->
        val lazyListState = rememberLazyGridState()
        val windowWidthSizeClass = LocalWindowWidthState.current
        val spacerHeight =
            with(LocalDensity.current) {
                if (windowWidthSizeClass != WindowWidthSizeClass.Compact) 0f
                else HeaderSpacingDp.dp.toPx()
            }
        var headerOffset by remember { mutableFloatStateOf(spacerHeight) }

        Column(
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (windowWidthSizeClass != WindowWidthSizeClass.Compact) Modifier
                        else
                            Modifier.nestedScroll(
                                connection =
                                    TopBarNestedScrollConnection(
                                        maxOffset = spacerHeight,
                                        flingAnimationSpec = rememberSplineBasedDecay(),
                                        offset = { headerOffset },
                                        onOffsetUpdate = { headerOffset = it },
                                    )
                            )
                    )
        ) {
            val isHeaderElevated by remember {
                derivedStateOf {
                    (headerOffset <= 0.1f && spacerHeight > 0f) || lazyListState.canScrollBackward
                }
            }
            val headerBgColor by androidx.compose.animation.animateColorAsState(
                targetValue =
                    if (isHeaderElevated) MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)
                    else Color.Transparent,
                animationSpec = tween(durationMillis = 200),
                label = "queueHeaderBg",
            )
            CompositionLocalProvider(LocalOverscrollFactory provides null) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(headerBgColor)
                            .statusBarsPadding()
                ) {
                    Spacer(Modifier.height(with(LocalDensity.current) { headerOffset.toDp() }))
                    if (isSelectionMode) {
                        SelectionHeader(
                            selectedCount = selectedTasks.size,
                            onClearSelection = { selectedTasks = emptySet() },
                            onInvertSelection = {
                                val visibleSet = filteredMap.map { it.first }.toSet()
                                selectedTasks = visibleSet - selectedTasks
                            },
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    } else {
                        Header(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            isSearching = isSearching,
                            onToggleSearch = { isSearching = it },
                            onMenuOpen = onMenuOpen,
                            onSyncClick = {
                                playlistSyncInitialUrl = ""
                                showPlaylistSyncDialog = true
                            },
                            onShowMenu = { isMenuSheetOpen = true },
                        )
                        SelectionGroupRow(
                            modifier =
                                Modifier.horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 14.dp, vertical = 2.dp)
                        ) {
                            listOf(Filter.All, Filter.Downloading, Filter.Finished, Filter.Canceled).forEach { filter ->
                                SelectionGroupItem(
                                    colors =
                                        SelectionGroupDefaults.colors(
                                            activeContainerColor =
                                                LocalFixedColorRoles.current.tertiaryFixed,
                                            activeContentColor =
                                                LocalFixedColorRoles.current.onTertiaryFixed,
                                        ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    selected = activeFilter == filter,
                                    onClick = {
                                        if (activeFilter == filter) {
                                            scope.launch { lazyListState.animateScrollToItem(0) }
                                            scope.launch {
                                                val initialValue = headerOffset
                                                AnimationState(initialValue = initialValue).animateTo(
                                                    spacerHeight
                                                ) {
                                                    headerOffset = value
                                                }
                                            }
                                        } else {
                                            activeFilter = filter
                                        }
                                    },
                                ) {
                                    Text(filter.label())
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (isHeaderElevated) {
                        HorizontalDivider(thickness = Dp.Hairline)
                    }
                }

                // Smart OS Integration Banners: Waiting for Wi-Fi + Clipboard Link Quick Action
                val hasWaitingTasks = filteredMap.any { (_, st) ->
                    st.downloadState == Idle ||
                        st.downloadState == ReadyWithInfo ||
                        (st.downloadState as? Canceled)?.isPaused == true
                }
                if (isMeteredBlocked && hasWaitingTasks && onAllowCellularNow != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WifiOff,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.waiting_for_wifi_hint),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    isMeteredBlocked = false
                                    onAllowCellularNow()
                                },
                            ) {
                                Text(stringResource(R.string.allow_cellular_once))
                            }
                        }
                    }
                }

                val hasRunningOrWaitingTasks = taskDownloadStateMap.values.any { st ->
                    st.downloadState == Idle ||
                        st.downloadState == ReadyWithInfo ||
                        st.downloadState is FetchingInfo ||
                        st.downloadState is Running
                }
                val hasPermissionPausedTasks = hasPausedForBackgroundPermissionCheck()
                if (!canRunInBackground && (hasRunningOrWaitingTasks || hasPermissionPausedTasks)) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.notif_perm_background_warning),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onRequestBackgroundPermission) {
                                Text(stringResource(R.string.grant_permission))
                            }
                        }
                    }
                }

                detectedClipboardUrl?.takeUnless { candidate ->
                    taskDownloadStateMap.keys.any {
                        it.url == candidate || SocialMediaUrlNormalizer.normalizeUrl(it.url) == candidate
                    }
                }?.let { clipUrl ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp)
                            .cinematicGlass(cornerRadius = 18.dp, accentGlowAlpha = 0.14f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentPaste,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.clipboard_link_detected),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = clipUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { dismissClipboardBanner(clipUrl) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.dismiss),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (onConfigureUrl != null || onQuickDownloadUrl != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (onConfigureUrl != null) {
                                        TextButton(
                                            onClick = {
                                                dismissClipboardBanner(clipUrl)
                                                onConfigureUrl(clipUrl)
                                            },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            Text(stringResource(R.string.clipboard_configure))
                                        }
                                    }
                                    if (onQuickDownloadUrl != null) {
                                        FilledTonalButton(
                                            onClick = {
                                                dismissClipboardBanner(clipUrl)
                                                onQuickDownloadUrl(clipUrl)
                                            },
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        ) {
                                            Text(stringResource(R.string.clipboard_quick_download))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val activeEntitlementRepo = remember {
                    org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<com.junkfood.seal.billing.EntitlementRepository>()
                }
                val activeRemotePolicy =
                    if (activeEntitlementRepo != null) {
                        activeEntitlementRepo.remotePolicyFlow.collectAsStateWithLifecycle().value
                    } else {
                        com.junkfood.seal.billing.RemoteControlPolicy.DEFAULT_CLOSED
                    }
                com.junkfood.seal.ui.component.RemoteAdminNoticeBanner(
                    policy = activeRemotePolicy,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )

                val activeEntries = taskDownloadStateMap.entries.filter { (_, st) ->
                    st.downloadState is Running || st.downloadState is FetchingInfo
                }
                val queuedEntries = taskDownloadStateMap.entries.filter { (_, st) ->
                    st.downloadState == Idle || st.downloadState == ReadyWithInfo
                }
                val pausedEntries = taskDownloadStateMap.entries.filter { (_, st) ->
                    (st.downloadState as? Canceled)?.isPaused == true
                }
                if (!isSelectionMode && (activeEntries.isNotEmpty() || queuedEntries.isNotEmpty() || pausedEntries.isNotEmpty())) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp)
                            .cinematicGlass(cornerRadius = 16.dp, accentGlowAlpha = 0.10f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(
                                        if (activeEntries.isNotEmpty()) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.secondary
                                    )
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(
                                    R.string.active_queue_summary,
                                    activeEntries.size,
                                    queuedEntries.size + pausedEntries.size,
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (activeEntries.isNotEmpty() || queuedEntries.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        view.slightHapticFeedback()
                                        (activeEntries + queuedEntries).forEach { (t, _) ->
                                            onActionPost(t, UiAction.Pause)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.pause_all),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            } else if (pausedEntries.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = {
                                        view.slightHapticFeedback()
                                        pausedEntries.forEach { (t, _) ->
                                            onActionPost(t, UiAction.Resume)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.resume_all),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }
                }

                val layoutDirection = LocalLayoutDirection.current
                LazyVerticalGrid(
                    modifier = Modifier,
                    state = lazyListState,
                    columns = GridCells.Adaptive(240.dp),
                    contentPadding =
                        PaddingValues(
                            start = 16.dp + windowInsetsPadding.calculateStartPadding(layoutDirection),
                            end = 16.dp + windowInsetsPadding.calculateEndPadding(layoutDirection),
                            top = 2.dp,
                            bottom = 136.dp + bottomNavPadding + windowInsetsPadding.calculateBottomPadding(),
                        ),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (taskDownloadStateMap.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            val searchMatchedEntries =
                                remember(taskDownloadStateMap.entries.toList(), searchQuery) {
                                    taskDownloadStateMap.entries.filter { (task, state) ->
                                        searchQuery.isBlank() ||
                                            state.viewState.title.contains(searchQuery, ignoreCase = true) ||
                                            state.viewState.uploader.contains(searchQuery, ignoreCase = true) ||
                                            task.url.contains(searchQuery, ignoreCase = true)
                                    }
                                }
                            val subtitleCount = searchMatchedEntries.count { (task, st) ->
                                (task.preferences.skipDownload && task.preferences.downloadSubtitle) || st.viewState.isSubOnly
                            }
                            val audioCount = searchMatchedEntries.count { (task, st) ->
                                !(task.preferences.skipDownload && task.preferences.downloadSubtitle) &&
                                    !st.viewState.isSubOnly &&
                                    task.preferences.extractAudio
                            }
                            val videoCount = (searchMatchedEntries.size - audioCount - subtitleCount).coerceAtLeast(0)
                            SubHeader(
                                modifier = Modifier,
                                activeFilter = activeFilter,
                                onFilterSelect = { activeFilter = it },
                                subtitleCount = subtitleCount,
                                videoCount = videoCount,
                                audioCount = audioCount,
                                isGridView = viewOptions.isGridView,
                                onToggleView = { updateViewOptions(viewOptions.copy(isGridView = !viewOptions.isGridView)) },
                            )
                        }
                    }

                    itemsIndexed(
                        items = queueUiItems,
                        key = { _, queueItem ->
                            when (queueItem) {
                                is QueueUiItem.PlaylistBatch -> "batch_${queueItem.batchType.name}_${queueItem.playlistUrl}_${queueItem.playlistTitle}"
                                is QueueUiItem.SingleTask -> queueItem.item.first.id
                            }
                        },
                        span = { _, queueItem ->
                            when (queueItem) {
                                is QueueUiItem.PlaylistBatch -> GridItemSpan(maxLineSpan)
                                is QueueUiItem.SingleTask -> if (viewOptions.isGridView) GridItemSpan(1) else GridItemSpan(maxLineSpan)
                            }
                        }
                    ) { _, queueItem ->
                        when (queueItem) {
                            is QueueUiItem.PlaylistBatch -> {
                                PlaylistBatchCard(
                                    modifier = Modifier.padding(bottom = 16.dp),
                                    playlistTitle = queueItem.playlistTitle,
                                    batchType = queueItem.batchType,
                                    tasks = queueItem.tasks,
                                    onActionPost = onActionPost,
                                    onRemoveBatch = removeTasksBatch,
                                    onShowActionSheet = { task -> showActionSheet(task) }
                                )
                            }
                            is QueueUiItem.SingleTask -> {
                                val task = queueItem.item.first
                                val state = queueItem.item.second
                                val dateText = remember(task.timeCreated) {
                                    android.text.format.DateUtils.getRelativeTimeSpanString(task.timeCreated).toString()
                                }
                                if (viewOptions.isGridView) {
                                    with(state.viewState) {
                                        VideoCardV2(
                                            modifier = Modifier.padding(bottom = 20.dp),
                                            viewState = this,
                                            isSelected = selectedTasks.contains(task),
                                            showSize = viewOptions.showSize,
                                            showDuration = viewOptions.showDuration,
                                            showSource = viewOptions.showSource,
                                            showQuality = viewOptions.showQuality,
                                            showDate = viewOptions.showDate,
                                            dateText = dateText,
                                            actionButton = {
                                                ActionButton(
                                                    modifier = Modifier,
                                                    downloadState = state.downloadState,
                                                ) { uiAction ->
                                                    if (uiAction is UiAction.OpenFile) {
                                                        val path = uiAction.filePath
                                                        val localFile =
                                                            if (!path.isNullOrBlank() && !path.startsWith("content://")) {
                                                                java.io.File(path).takeIf { it.exists() }
                                                            } else null
                                                        val canPreviewInApp =
                                                            ENABLE_EXPERIMENTAL_FEATURES.getBoolean() &&
                                                                localFile != null &&
                                                                (FileUtil.isVideoFile(localFile) ||
                                                                    FileUtil.isAudioFile(localFile) ||
                                                                    FileUtil.isSubtitleFile(localFile))
                                                        if (canPreviewInApp) {
                                                            previewMediaFile = localFile
                                                        } else {
                                                            onActionPost(task, uiAction)
                                                        }
                                                    } else {
                                                        onActionPost(task, uiAction)
                                                    }
                                                }
                                            },
                                            stateIndicator = {
                                                CardStateIndicator(
                                                    modifier = Modifier,
                                                    downloadState = state.downloadState,
                                                )
                                            },
                                            onLongClick = {
                                                view.slightHapticFeedback()
                                                toggleSelection(task)
                                            },
                                            onButtonClick = {
                                                if (isSelectionMode) toggleSelection(task) else showActionSheet(task)
                                            },
                                        )
                                    }
                                } else {
                                    VideoListItem(
                                        modifier = Modifier.padding(bottom = 16.dp),
                                        viewState = state.viewState,
                                        isSelected = selectedTasks.contains(task),
                                        showSize = viewOptions.showSize,
                                        showDuration = viewOptions.showDuration,
                                        showSource = viewOptions.showSource,
                                        showQuality = viewOptions.showQuality,
                                        showDate = viewOptions.showDate,
                                        dateText = dateText,
                                        stateIndicator = {
                                            ListItemStateText(
                                                modifier = Modifier.padding(top = 3.dp),
                                                downloadState = state.downloadState,
                                            )
                                        },
                                        onLongClick = {
                                            view.slightHapticFeedback()
                                            toggleSelection(task)
                                        },
                                        onButtonClick = {
                                            if (isSelectionMode) toggleSelection(task) else showActionSheet(task)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (queueUiItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(windowInsetsPadding)
                    .padding(top = 120.dp, bottom = bottomNavPadding + 64.dp),
            ) {
                if (taskDownloadStateMap.isEmpty()) {
                    DownloadQueuePlaceholder(
                        modifier =
                            Modifier.fillMaxHeight(0.60f).widthIn(max = 360.dp).align(Alignment.Center),
                        onStartDownload = downloadCallback,
                    )
                } else {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.no_matching_results),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                activeFilter = Filter.All
                                searchQuery = ""
                                isSearching = false
                            }
                        ) {
                            Text(stringResource(R.string.reset_filters))
                        }
                    }
                }
            }
        }
    }

    if (isMenuSheetOpen) {
        val closeMenu: () -> Unit = {
            scope.launch {
                try {
                    if (menuSheetState.isVisible) {
                        menuSheetState.hide()
                    }
                } catch (_: Throwable) {
                } finally {
                    isMenuSheetOpen = false
                }
            }
        }
        SealModalBottomSheet(
            sheetState = menuSheetState,
            contentPadding = PaddingValues(),
            onDismissRequest = closeMenu,
        ) {
            DownloadPageMenuSheet(
                activeFilter = activeFilter,
                sortOption = sortOption,
                onSortOptionChange = ::updateSortOption,
                viewOptions = viewOptions,
                onViewOptionsChange = ::updateViewOptions,
                onSelectAll = {
                    selectedTasks = filteredMap.map { it.first }.toSet()
                    closeMenu()
                },
                onDeleteSelected = {
                    val list = selectedTasks.toList()
                    if (list.isNotEmpty()) {
                        pendingConfirmAction = PendingQueueConfirmAction.TasksOnly(
                            tasks = list,
                            message = context.getString(R.string.confirm_delete_queue_msg, list.size),
                        )
                    }
                    closeMenu()
                },
                onDeleteCompleted = {
                    val list = filteredMap.filter { it.second.downloadState is Completed }.map { it.first }
                    if (list.isEmpty()) {
                        context.makeToast(R.string.no_completed_tasks)
                    } else {
                        pendingConfirmAction = PendingQueueConfirmAction.TasksOnly(
                            tasks = list,
                            message = context.getString(R.string.confirm_delete_visible_msg, list.size),
                        )
                    }
                    closeMenu()
                },
                onDeleteFailed = {
                    val list = filteredMap.filter { (_, st) ->
                        st.downloadState is Error ||
                            (st.downloadState as? Canceled)?.isPaused == false
                    }.map { it.first }
                    if (list.isEmpty()) {
                        context.makeToast(R.string.no_resumable_tasks)
                    } else {
                        pendingConfirmAction = PendingQueueConfirmAction.TasksOnly(
                            tasks = list,
                            message = context.getString(R.string.confirm_delete_queue_msg, list.size),
                        )
                    }
                    closeMenu()
                },
                onClearHistory = {
                    val list = filteredMap.map { it.first }
                    if (list.isNotEmpty()) {
                        pendingConfirmAction = PendingQueueConfirmAction.TasksOnly(
                            tasks = list,
                            message = context.getString(R.string.confirm_delete_visible_msg, list.size),
                        )
                    }
                    closeMenu()
                },
                onPauseAll = {
                    val activeList = filteredMap.filter { (_, st) ->
                        st.downloadState is Running ||
                            st.downloadState is FetchingInfo ||
                            st.downloadState is Idle ||
                            st.downloadState is ReadyWithInfo
                    }.map { it.first }
                    if (activeList.isEmpty()) {
                        context.makeToast(R.string.no_active_tasks)
                    } else {
                        activeList.forEach { onActionPost(it, UiAction.Pause) }
                    }
                    closeMenu()
                },
                onResumeAll = {
                    val list = filteredMap.filter { it.second.downloadState is Task.DownloadState.Restartable }.map { it.first }
                    if (list.isEmpty()) {
                        context.makeToast(R.string.no_resumable_tasks)
                    } else {
                        list.forEach { onActionPost(it, UiAction.Resume) }
                    }
                    closeMenu()
                },
                onRetryFailed = {
                    val list = filteredMap.filter { (_, st) ->
                        st.downloadState is Task.DownloadState.Restartable
                    }.map { it.first }
                    if (list.isEmpty()) {
                        context.makeToast(R.string.no_resumable_tasks)
                    } else {
                        list.forEach { onActionPost(it, UiAction.Resume) }
                    }
                    closeMenu()
                },
                onCancelSelected = {
                    val activeList = filteredMap.filter { (_, st) ->
                        st.downloadState is Running ||
                            st.downloadState is FetchingInfo ||
                            st.downloadState is Idle ||
                            st.downloadState is ReadyWithInfo
                    }.map { it.first }
                    if (activeList.isEmpty()) {
                        context.makeToast(R.string.no_active_tasks)
                    } else {
                        activeList.forEach { onActionPost(it, UiAction.Cancel) }
                    }
                    closeMenu()
                },
                onRetryAll = {
                    val list = filteredMap.filter { it.second.downloadState is Task.DownloadState.Restartable }.map { it.first }
                    if (list.isEmpty()) {
                        context.makeToast(R.string.no_resumable_tasks)
                    } else {
                        list.forEach { onActionPost(it, UiAction.Resume) }
                    }
                    closeMenu()
                },
                onDeleteAll = {
                    val list = filteredMap.map { it.first }
                    if (list.isNotEmpty()) {
                        pendingConfirmAction = PendingQueueConfirmAction.TasksOnly(
                            tasks = list,
                            message = context.getString(R.string.confirm_delete_queue_msg, list.size),
                        )
                    }
                    closeMenu()
                },
                onRedownloadAll = {
                    filteredMap.filter {
                        val ds = it.second.downloadState
                        ds is Completed || ds is Task.DownloadState.Restartable
                    }.forEach { onActionPost(it.first, UiAction.Redownload) }
                    closeMenu()
                },
                onDeleteHistory = {
                    val list = filteredMap.map { it.first }
                    if (list.isNotEmpty()) {
                        pendingConfirmAction = PendingQueueConfirmAction.TasksOnly(
                            tasks = list,
                            message = context.getString(R.string.confirm_delete_visible_msg, list.size),
                        )
                    }
                    closeMenu()
                },
                onDeleteFiles = {
                    val list = filteredMap.map { it.first }
                    val pathsToDelete =
                        filteredMap.mapNotNull { (_, state) ->
                            (state.downloadState as? Task.DownloadState.Completed)?.filePath
                        }
                    if (list.isNotEmpty()) {
                        pendingConfirmAction = PendingQueueConfirmAction.TasksAndFiles(
                            tasks = list,
                            filePaths = pathsToDelete,
                            message = context.getString(R.string.confirm_delete_files_msg, list.size),
                        )
                    }
                    closeMenu()
                }
            )
        }
    }

    pendingConfirmAction?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingConfirmAction = null },
            title = { Text(stringResource(R.string.confirm_delete_title)) },
            text = { Text(pending.message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (pending) {
                            is PendingQueueConfirmAction.TasksOnly -> {
                                removeTasksBatch(pending.tasks)
                            }
                            is PendingQueueConfirmAction.TasksAndFiles -> {
                                if (pending.filePaths.isNotEmpty()) {
                                    scope.launch(Dispatchers.IO) {
                                        pending.filePaths.forEach { path ->
                                            runCatching { FileUtil.deleteFile(path) }
                                        }
                                    }
                                }
                                removeTasksBatch(pending.tasks)
                            }
                        }
                        selectedTasks = emptySet()
                        pendingConfirmAction = null
                    }
                ) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmAction = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showPlaylistSyncDialog) {
        PlaylistSyncDialog(
            initialUrl = playlistSyncInitialUrl,
            preferences = DownloadUtil.DownloadPreferences.createFromPreferences(),
            onRequireDownloadPermission = onRequireDownloadPermission,
            onOpenProUpgrade = onOpenProUpgrade,
            onDismissRequest = {
                showPlaylistSyncDialog = false
                playlistSyncInitialUrl = ""
            }
        )
    }

    if (selectedTask != null) {
        val task = selectedTask!!
        val currentState = taskDownloadStateMap[task] ?: sheetTaskSnapshot?.takeIf { it.first == task }?.second
        if (currentState == null) {
            LaunchedEffect(task) {
                selectedTask = null
                sheetTaskSnapshot = null
            }
        } else {
            val (downloadState, _, viewState) = currentState
            SealModalBottomSheet(
                sheetState = sheetState,
                contentPadding = PaddingValues(),
                onDismissRequest = { closeActionSheet() },
            ) {
                SheetContent(
                    task = task,
                    downloadState = downloadState,
                    viewState = viewState,
                    onDismissRequest = { closeActionSheet() },
                    onActionPost = { t, a ->
                        when (a) {
                            is UiAction.Delete -> closeActionSheet { onActionPost(t, UiAction.Delete) }
                            is UiAction.AdjustSubtitle -> adjustingSubtitleFile = java.io.File(a.filePath)
                            is UiAction.PreviewMedia -> previewMediaFile = java.io.File(a.filePath)
                            is UiAction.TrimMedia -> trimMediaFile = java.io.File(a.filePath)
                            is UiAction.OpenFile -> {
                                val path = a.filePath
                                val localFile =
                                    if (!path.isNullOrBlank() && !path.startsWith("content://")) {
                                        java.io.File(path).takeIf { it.exists() }
                                    } else null
                                val canPreviewInApp =
                                    ENABLE_EXPERIMENTAL_FEATURES.getBoolean() &&
                                        localFile != null &&
                                        (FileUtil.isVideoFile(localFile) ||
                                            FileUtil.isAudioFile(localFile) ||
                                            FileUtil.isSubtitleFile(localFile))
                                if (canPreviewInApp) {
                                    previewMediaFile = localFile
                                } else {
                                    onActionPost(t, a)
                                }
                            }
                            else -> onActionPost(t, a)
                        }
                    },
                )
            }
        }
    }

    if (adjustingSubtitleFile != null) {
        com.junkfood.seal.ui.component.SubtitleAdjustDialog(
            file = adjustingSubtitleFile!!,
            onDismissRequest = { adjustingSubtitleFile = null }
        )
    }

    if (previewMediaFile != null) {
        val previewFile = previewMediaFile!!
        val isSubtitle =
            previewFile.extension.lowercase() in setOf("srt", "vtt", "ass", "lrc")
        if (isSubtitle) {
            com.junkfood.seal.ui.component.SubtitlePreviewDialog(
                file = previewFile,
                onDismissRequest = { previewMediaFile = null },
            )
        } else {
            com.junkfood.seal.ui.component.MediaPreviewDialog(
                file = previewFile,
                onDismissRequest = { previewMediaFile = null },
            )
        }
    }

    if (trimMediaFile != null) {
        com.junkfood.seal.ui.component.MediaTrimmerDialog(
            file = trimMediaFile!!,
            onDismissRequest = { trimMediaFile = null }
        )
    }
}

@Composable
private fun SelectionHeader(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onInvertSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClearSelection) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.cancel),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.selected_count, selectedCount),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onInvertSelection) {
            Icon(
                imageVector = Icons.Outlined.SwapHoriz,
                contentDescription = stringResource(R.string.invert_selection),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SelectionBottomBar(
    selectedCount: Int,
    onPauseSelected: () -> Unit,
    onResumeSelected: () -> Unit,
    onCancelSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .cinematicGlass(
                cornerRadius = 22.dp,
                tier = GlassTier.Overlay,
                accentGlowAlpha = 0.14f,
            )
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSelectAll)
                    .padding(6.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Outlined.List,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(stringResource(R.string.select_all), style = MaterialTheme.typography.labelSmall)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onPauseSelected)
                    .padding(6.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Outlined.Pause,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(stringResource(R.string.pause), style = MaterialTheme.typography.labelSmall)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onResumeSelected)
                    .padding(6.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(stringResource(R.string.resume), style = MaterialTheme.typography.labelSmall)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onCancelSelected)
                    .padding(6.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Outlined.Cancel,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelSmall)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDeleteSelected)
                    .padding(6.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Outlined.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(stringResource(R.string.delete), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
fun Header(
    modifier: Modifier = Modifier,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    isSearching: Boolean = false,
    onToggleSearch: (Boolean) -> Unit = {},
    onMenuOpen: () -> Unit = {},
    onSyncClick: () -> Unit = {},
    onShowMenu: () -> Unit = {},
) {
    val windowWidthSizeClass = LocalWindowWidthState.current
    when (windowWidthSizeClass) {
        WindowWidthSizeClass.Expanded -> {
            HeaderExpanded(
                modifier = modifier,
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                isSearching = isSearching,
                onToggleSearch = onToggleSearch,
                onSyncClick = onSyncClick,
                onShowMenu = onShowMenu,
            )
        }
        else -> {
            HeaderCompact(
                modifier = modifier,
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                isSearching = isSearching,
                onToggleSearch = onToggleSearch,
                onMenuOpen = onMenuOpen,
                onSyncClick = onSyncClick,
                onShowMenu = onShowMenu,
            )
        }
    }
}

@Composable
private fun HeaderCompact(
    modifier: Modifier = Modifier,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSearching: Boolean,
    onToggleSearch: (Boolean) -> Unit,
    onMenuOpen: () -> Unit,
    onSyncClick: () -> Unit = {},
    onShowMenu: () -> Unit = {},
) {
    Row(modifier = modifier.height(54.dp), verticalAlignment = Alignment.CenterVertically) {
        if (isSearching) {
            IconButton(onClick = { onToggleSearch(false); onSearchQueryChange("") }) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            androidx.compose.material3.TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyMedium) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            )
            if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.clear),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        } else {
            Surface(
                onClick = onMenuOpen,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Menu,
                        contentDescription = stringResource(R.string.show_navigation_drawer),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                stringResource(R.string.download_queue),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style =
                    MaterialTheme.typography.titleLarge.copy(
                        fontSize = 18.sp,
                        letterSpacing = (-0.2).sp,
                        fontWeight = FontWeight.Bold,
                    ),
                modifier = Modifier.weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                IconButton(
                    onClick = onSyncClick,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = stringResource(R.string.smart_playlist_sync),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onToggleSearch(true) },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onShowMenu,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = stringResource(R.string.menu_control_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderExpanded(
    modifier: Modifier = Modifier,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSearching: Boolean,
    onToggleSearch: (Boolean) -> Unit,
    onSyncClick: () -> Unit = {},
    onShowMenu: () -> Unit = {},
) {
    Row(modifier = modifier.height(54.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            stringResource(R.string.download_queue),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isSearching) {
            androidx.compose.material3.TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.search)) },
                singleLine = true,
                modifier = Modifier.width(280.dp),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            )
            IconButton(onClick = { onToggleSearch(false); onSearchQueryChange("") }) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            IconButton(onClick = onSyncClick) {
                Icon(
                    imageVector = Icons.Outlined.Sync,
                    contentDescription = stringResource(R.string.smart_playlist_sync),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onToggleSearch(true) }) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.search),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onShowMenu) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = stringResource(R.string.menu_control_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
fun FABs(
    modifier: Modifier = Modifier,
    downloadCallback: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") syncCallback: () -> Unit = {},
) {
    val expanded = LocalWindowWidthState.current != WindowWidthSizeClass.Compact
    Column(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.End
    ) {
        FloatingActionButton(
            onClick = downloadCallback,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            content = {
                if (expanded) {
                    Row(
                        modifier = Modifier.widthIn(min = 80.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.download))
                    }
                } else {
                    Icon(
                        Icons.Outlined.FileDownload,
                        contentDescription = stringResource(R.string.download),
                    )
                }
            },
            modifier = Modifier,
        )
    }
}

@Composable
@Preview
private fun DownloadQueuePlaceholder(
    modifier: Modifier = Modifier,
    onStartDownload: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier) {
        ConstraintLayout {
            val (image, text) = createRefs()
            val showImage =
                with(LocalDensity.current) {
                    this@BoxWithConstraints.constraints.maxHeight >= 240.dp.toPx()
                }
            if (showImage) {
                Image(
                    painter = rememberVectorPainter(image = DynamicColorImageVectors.download()),
                    contentDescription = null,
                    modifier =
                        Modifier.fillMaxHeight(0.46f).widthIn(max = 220.dp).constrainAs(image) {
                            top.linkTo(parent.top)
                            bottom.linkTo(parent.bottom)
                            start.linkTo(parent.start)
                            end.linkTo(parent.end)
                        },
                )
            } else {
                Spacer(Modifier.height(72.dp).constrainAs(image) { top.linkTo(parent.top) })
            }
            Column(
                modifier = Modifier.constrainAs(text) { top.linkTo(image.bottom, margin = 24.dp) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.you_ll_find_your_downloads_here),
                    modifier = Modifier.padding(horizontal = 24.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.download_hint),
                    modifier = Modifier.padding(top = 4.dp).padding(horizontal = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (onStartDownload != null) {
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton(
                        onClick = onStartDownload,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.new_task),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterBadgeChip(
    icon: ImageVector,
    count: Int,
    label: String,
    isSelected: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        tonalElevation = if (isSelected) 4.dp else 1.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = contentColor
            )
            Text(
                text = "$count $label",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.5.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = contentColor
            )
        }
    }
}

@Composable
fun SubHeader(
    modifier: Modifier = Modifier,
    containerColor: Color =
        MaterialTheme.colorScheme.run {
            if (LocalDarkTheme.current.isDarkTheme()) surfaceContainer else surfaceContainerLowest
        },
    activeFilter: Filter = Filter.All,
    onFilterSelect: (Filter) -> Unit = {},
    subtitleCount: Int = 0,
    videoCount: Int = 0,
    audioCount: Int = 0,
    isGridView: Boolean = true,
    onToggleView: () -> Unit,
) {
    val totalCount = videoCount + audioCount + subtitleCount

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // High-contrast interactive type statistics chips
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (videoCount > 0) {
                FilterBadgeChip(
                    icon = Icons.Outlined.VideoFile,
                    count = videoCount,
                    label = stringResource(R.string.video_filter),
                    isSelected = activeFilter == Filter.Video,
                    containerColor = if (activeFilter == Filter.Video) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (activeFilter == Filter.Video) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    onClick = { onFilterSelect(if (activeFilter == Filter.Video) Filter.All else Filter.Video) }
                )
            }
            if (audioCount > 0) {
                FilterBadgeChip(
                    icon = Icons.Outlined.AudioFile,
                    count = audioCount,
                    label = stringResource(R.string.audio_filter),
                    isSelected = activeFilter == Filter.Audio,
                    containerColor = if (activeFilter == Filter.Audio) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (activeFilter == Filter.Audio) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
                    onClick = { onFilterSelect(if (activeFilter == Filter.Audio) Filter.All else Filter.Audio) }
                )
            }
            if (subtitleCount > 0) {
                FilterBadgeChip(
                    icon = Icons.Outlined.Subtitles,
                    count = subtitleCount,
                    label = stringResource(R.string.subtitle_filter),
                    isSelected = activeFilter == Filter.Subtitle,
                    containerColor = if (activeFilter == Filter.Subtitle) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (activeFilter == Filter.Subtitle) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    onClick = { onFilterSelect(if (activeFilter == Filter.Subtitle) Filter.All else Filter.Subtitle) }
                )
            }
            if (totalCount == 0) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.empty_queue),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        FilledTonalIconButton(
            onClick = onToggleView,
            modifier = Modifier.minimumInteractiveComponentSize(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = containerColor),
        ) {
            Icon(
                imageVector = if (isGridView) Icons.AutoMirrored.Outlined.List else Icons.Outlined.GridView,
                contentDescription = stringResource(if (isGridView) R.string.show_as_list else R.string.show_as_grid),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

internal class DownloadPageV2Test {
    private val mockDownloader =
        object : DownloaderV2 {
            private val map = mutableStateMapOf<Task, Task.State>()

            init {
                val viewState =
                    Task.ViewState(title = "Sample title", uploader = "dummy video uploader")
                val list =
                    listOf(
                        Task.State(Idle, null, viewState),
                        Task.State(Canceled(Task.RestartableAction.Download), null, viewState),
                        Task.State(Completed(null), null, viewState),
                    )
                map.run {
                    repeat(9) {
                        put(Task(url = "$it", preferences = PreferencesMock), list[it % 3])
                    }
                }
                val scope = CoroutineScope(SupervisorJob())

                scope.launch(Dispatchers.Default) {
                    while (true) {
                        delay(1000)
                        val newEntries =
                            map.toMap().map { (task, state) ->
                                val newDownloadState =
                                    when (state.downloadState) {
                                        is Canceled -> Idle
                                        is Completed -> Idle
                                        is Error -> Idle
                                        is FetchingInfo -> ReadyWithInfo
                                        Idle -> FetchingInfo(Job(), task.id)
                                        ReadyWithInfo -> Running(Job(), task.id)
                                        is Running -> {
                                            val preState: Running = state.downloadState
                                            if (preState.progress >= 1f) Completed(null)
                                            else preState.copy(progress = preState.progress + 0.1f)
                                        }
                                    }
                                task to state.copy(downloadState = newDownloadState)
                            }
                        Snapshot.withMutableSnapshot {
                            newEntries.forEach { (task, state) ->
                                delay(100)
                                map[task] = state
                            }
                        }
                    }
                }
            }

            override fun getTaskStateMap(): SnapshotStateMap<Task, Task.State> {
                return map
            }

            override fun cancel(task: Task): Boolean {
                return false
            }

            override fun pause(task: Task): Boolean {
                return false
            }

            override fun restart(task: Task) {}

            override fun enqueue(task: Task) {}

            override fun enqueue(task: Task, state: Task.State) {}

            override fun remove(task: Task): Boolean {
                return true
            }

            override fun prioritize(task: Task) {}
        }

    @Composable
    @Preview(name = "Light", uiMode = Configuration.UI_MODE_NIGHT_NO)
    @Preview(name = "Tablet", device = "spec:width=600dp,height=800dp,dpi=240")
    private fun Preview() {

        val downloader: DownloaderV2 = mockDownloader
        SealTheme {
            Column() {
                DownloadPageImplV2(
                    taskDownloadStateMap = downloader.getTaskStateMap(),
                    onActionPost = { task, state -> },
                    onMenuOpen = {},
                )
            }
        }
    }
}

private fun parseQueueViewOptions(raw: String): ViewOptionsState {
    if (raw.isBlank()) return ViewOptionsState()
    val parts = raw.split(",")
    if (parts.size < 6) return ViewOptionsState()
    return ViewOptionsState(
        isGridView = parts[0].toBooleanStrictOrNull() ?: true,
        showSize = parts[1].toBooleanStrictOrNull() ?: true,
        showQuality = parts[2].toBooleanStrictOrNull() ?: true,
        showDate = parts[3].toBooleanStrictOrNull() ?: true,
        showDuration = parts[4].toBooleanStrictOrNull() ?: true,
        showSource = parts[5].toBooleanStrictOrNull() ?: true,
    )
}

private fun encodeQueueViewOptions(state: ViewOptionsState): String =
    listOf(
        state.isGridView,
        state.showSize,
        state.showQuality,
        state.showDate,
        state.showDuration,
        state.showSource,
    ).joinToString(",")

private fun statusSortOrder(state: Task.DownloadState): Int =
    when (state) {
        is Task.DownloadState.Running -> 0
        is Task.DownloadState.FetchingInfo -> 1
        is Task.DownloadState.ReadyWithInfo -> 2
        Task.DownloadState.Idle -> 3
        is Task.DownloadState.Canceled -> if (state.isPaused) 4 else 6
        is Task.DownloadState.Error -> 5
        is Task.DownloadState.Completed -> 7
    }
