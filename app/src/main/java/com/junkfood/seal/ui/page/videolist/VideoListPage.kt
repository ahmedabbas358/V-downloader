package com.junkfood.seal.ui.page.videolist

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.database.backup.BackupUtil
import com.junkfood.seal.database.backup.BackupUtil.BackupDestination.Clipboard
import com.junkfood.seal.database.backup.BackupUtil.BackupDestination.File
import com.junkfood.seal.database.backup.BackupUtil.toJsonString
import com.junkfood.seal.database.backup.BackupUtil.toURLListString
import com.junkfood.seal.ui.common.LocalBottomNavBarPadding
import com.junkfood.seal.ui.common.cinematicGlassChip
import com.junkfood.seal.ui.common.formatters.FileSizeFormatter
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.common.LocalWindowWidthState
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.component.CheckBoxItem
import com.junkfood.seal.ui.component.ConfirmButton
import com.junkfood.seal.ui.component.DismissButton
import com.junkfood.seal.ui.component.MediaListItem
import com.junkfood.seal.ui.component.SealDialog
import com.junkfood.seal.ui.component.SealSearchBar
import com.junkfood.seal.ui.component.VideoFilterChip
import com.junkfood.seal.ui.svg.DynamicColorImageVectors
import com.junkfood.seal.ui.svg.drawablevectors.videoSteaming
import com.junkfood.seal.util.AUDIO_REGEX
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.Format
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.ENABLE_EXPERIMENTAL_FEATURES
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.ToastUtil
import com.junkfood.seal.util.toFileSizeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel

private val audioPathRegex = Regex(AUDIO_REGEX)

fun DownloadedVideoInfo.filterByType(
    videoFilter: Boolean = false,
    audioFilter: Boolean = true,
): Boolean {
    return when {
        videoFilter == audioFilter -> true
        audioFilter -> this.videoPath.contains(audioPathRegex)
        else -> !this.videoPath.contains(audioPathRegex)
    }
}

fun DownloadedVideoInfo.filterSort(
    viewState: VideoListViewModel.VideoListViewState,
): Boolean {
    return filterByType(videoFilter = viewState.videoFilter, audioFilter = viewState.audioFilter) &&
        filterByExtractor(viewState.activeExtractor)
}

fun DownloadedVideoInfo.filterByExtractor(extractor: String?): Boolean {
    return extractor.isNullOrEmpty() || (this.extractor == extractor)
}

private const val TAG = "VideoListPage"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoListPage(
    viewModel: VideoListViewModel = koinViewModel(),
    onNavigateBack: () -> Unit,
    onMenuOpen: (() -> Unit)? = null,
    onPlayVideo: (String) -> Unit = {}
) {
    val viewState by viewModel.stateFlow.collectAsStateWithLifecycle()
    val fullVideoList by viewModel.videoListFlow.collectAsStateWithLifecycle(emptyList())
    val searchedVideoList by
        viewModel.searchedVideoListFlow.collectAsStateWithLifecycle(emptyList())

    val videoList = if (viewState.isSearching) searchedVideoList else fullVideoList
    val filterSet by viewModel.filterSetFlow.collectAsState(mutableSetOf())

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    val scope = rememberCoroutineScope()
    val softKeyboardController = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    val fileSizeMap by
        viewModel.fileSizeMapFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hostState = remember { SnackbarHostState() }

    var currentVideoInfo by remember { mutableStateOf(DownloadedVideoInfo()) }

    var isSelectEnabled by remember { mutableStateOf(false) }
    var showRemoveMultipleItemsDialog by remember { mutableStateOf(false) }

    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var trimmingMediaFile by remember { mutableStateOf<java.io.File?>(null) }
    var adjustingSubtitleFile by remember { mutableStateOf<java.io.File?>(null) }

    val lazyGridState = rememberLazyGridState()

    @Composable
    fun FilterChips(modifier: Modifier = Modifier) {
        Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup()) {
            Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                VideoFilterChip(
                    selected = viewState.audioFilter,
                    onClick = { viewModel.clickAudioFilter() },
                    label = stringResource(id = R.string.audio),
                )

                VideoFilterChip(
                    selected = viewState.videoFilter,
                    onClick = { viewModel.clickVideoFilter() },
                    label = stringResource(id = R.string.video),
                )
                if (filterSet.size > 1) {
                    VerticalDivider(
                        modifier =
                            Modifier.padding(horizontal = 6.dp)
                                .height(24.dp)
                                .width(1f.dp)
                                .align(Alignment.CenterVertically),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    )
                    filterSet.forEach { extractor ->
                        VideoFilterChip(
                            selected = viewState.activeExtractor == extractor,
                            onClick = { viewModel.clickExtractorFilter(extractor) },
                            label = extractor,
                        )
                    }
                }
            }
        }
    }

    val selectedItemIds = remember { mutableStateListOf<Int>() }

    LaunchedEffect(fullVideoList) {
        val validIds = fullVideoList.map { it.id }.toSet()
        selectedItemIds.removeAll { it !in validIds }
    }

    LaunchedEffect(isSelectEnabled) {
        if (!isSelectEnabled) {
            delay(200)
            selectedItemIds.clear()
        }
    }

    val selectedVideoCount by remember {
        derivedStateOf {
            fullVideoList.count { info ->
                selectedItemIds.contains(info.id) &&
                    info.filterByType(videoFilter = true, audioFilter = false)
            }
        }
    }
    val selectedAudioCount by remember {
        derivedStateOf {
            fullVideoList.count { info ->
                selectedItemIds.contains(info.id) &&
                    info.filterByType(videoFilter = false, audioFilter = true)
            }
        }
    }

    val selectedFileSizeSum by remember {
        derivedStateOf {
            selectedItemIds.fold(0L) { acc: Long, id: Int ->
                acc + fileSizeMap.getOrElse(id) { 0L }
            }
        }
    }

    val visibleVideoList by remember(videoList, viewState, fileSizeMap) {
        derivedStateOf {
            val filtered = videoList.filter { it.filterSort(viewState) }
            when (viewState.sortOption) {
                1 -> filtered.reversed()
                2 -> filtered.sortedBy { it.videoTitle.lowercase() }
                3 -> filtered.sortedByDescending { fileSizeMap[it.id] ?: 0L }
                else -> filtered
            }
        }
    }

    val visibleItemCount = visibleVideoList.size

    val checkBoxState by remember(visibleVideoList, selectedItemIds.size) {
        derivedStateOf {
            val visibleIds = visibleVideoList.map { it.id }
            val anySelected = visibleIds.any { selectedItemIds.contains(it) }
            val allSelected = visibleIds.isNotEmpty() && visibleIds.all { selectedItemIds.contains(it) }
            when {
                allSelected -> ToggleableState.On
                anySelected -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
            }
        }
    }

    var showRemoveDialog by remember { mutableStateOf(false) }
    var showBottomSheet by remember { mutableStateOf(false) }

    BackHandler(isSelectEnabled || viewState.isSearching) {
        if (isSelectEnabled) {
            isSelectEnabled = false
        } else {
            viewModel.toggleSearch(false)
        }
    }

    LaunchedEffect(showBottomSheet, isSelectEnabled) {
        if (showBottomSheet || isSelectEnabled) {
            softKeyboardController?.hide()
        }
    }

    val totalLibraryBytes by remember(fullVideoList, fileSizeMap) {
        derivedStateOf {
            fullVideoList.sumOf { info -> fileSizeMap[info.id] ?: 0L }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        modifier = Modifier,
                        text = stringResource(R.string.downloads_history),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style =
                            MaterialTheme.typography.titleLarge.copy(
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                    )
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                navigationIcon = {
                    if (onMenuOpen != null) {
                        IconButton(onClick = onMenuOpen) {
                            Icon(
                                imageVector = Icons.Outlined.Menu,
                                contentDescription = stringResource(R.string.show_navigation_drawer),
                            )
                        }
                    } else {
                        BackButton { onNavigateBack() }
                    }
                },
                actions = {
                    Row {
                        if (fullVideoList.isNotEmpty()) {
                            IconToggleButton(
                                modifier = Modifier,
                                onCheckedChange = {
                                    view.slightHapticFeedback()
                                    viewModel.toggleSearch(it)
                                    if (it) {
                                        scope.launch {
                                            delay(50)
                                            lazyGridState.animateScrollToItem(0)
                                        }
                                    }
                                },
                                checked = viewState.isSearching,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = stringResource(R.string.search),
                                )
                            }
                            IconButton(onClick = {
                                view.slightHapticFeedback()
                                viewModel.toggleGridView()
                            }) {
                                Icon(
                                    imageVector = if (viewState.isGridView) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                                    contentDescription = stringResource(
                                        if (viewState.isGridView) R.string.view_list else R.string.view_grid
                                    ),
                                )
                            }
                            var sortExpanded by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { sortExpanded = true }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Sort,
                                        contentDescription = stringResource(R.string.sort_by),
                                    )
                                }
                                DropdownMenu(
                                    expanded = sortExpanded,
                                    onDismissRequest = { sortExpanded = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    listOf(
                                        0 to R.string.sort_newest,
                                        1 to R.string.sort_oldest,
                                        2 to R.string.sort_name,
                                        3 to R.string.sort_size,
                                    ).forEach { (opt, labelRes) ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(labelRes)) },
                                            trailingIcon = if (viewState.sortOption == opt) {
                                                { Icon(Icons.Outlined.Check, contentDescription = null) }
                                            } else null,
                                            onClick = {
                                                viewModel.updateSortOption(opt)
                                                sortExpanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        var expanded by remember { mutableStateOf(false) }
                        Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                            IconButton(onClick = { expanded = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription =
                                        stringResource(id = R.string.show_more_actions),
                                )
                            }
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                if (fullVideoList.isNotEmpty()) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.CleaningServices,
                                                contentDescription = null,
                                            )
                                        },
                                        text = { Text(stringResource(R.string.clean_missing_entries)) },
                                        onClick = {
                                            expanded = false
                                            viewModel.cleanMissingEntries(fullVideoList, fileSizeMap) { removed ->
                                                val msg = if (removed > 0) {
                                                    context.getString(R.string.clean_missing_done, removed)
                                                } else {
                                                    context.getString(R.string.clean_missing_none)
                                                }
                                                ToastUtil.makeToast(msg)
                                            }
                                        },
                                    )
                                }
                                if (visibleItemCount > 0) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector =
                                                    Icons.AutoMirrored.Outlined.DriveFileMove,
                                                contentDescription = null,
                                            )
                                        },
                                        text = {
                                            Text(text = stringResource(id = R.string.export_backup))
                                        },
                                        onClick = {
                                            showExportDialog = true
                                            expanded = false
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Restore,
                                            contentDescription = null,
                                        )
                                    },
                                    text = {
                                        Text(text = stringResource(id = R.string.import_backup))
                                    },
                                    onClick = {
                                        showImportDialog = true
                                        expanded = false
                                    },
                                )
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            AnimatedVisibility(
                isSelectEnabled,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                BottomAppBar(
                    modifier = Modifier.padding(bottom = LocalBottomNavBarPadding.current),
                    windowInsets = WindowInsets(0),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    val selectAllText = stringResource(R.string.select_all)
                    TriStateCheckbox(
                        modifier = Modifier.semantics { this.contentDescription = selectAllText },
                        state = checkBoxState,
                        onClick = {
                            view.slightHapticFeedback()
                            val visibleIds = visibleVideoList.map { it.id }.toSet()
                            when (checkBoxState) {
                                ToggleableState.On -> selectedItemIds.removeAll(visibleIds)
                                else -> {
                                    visibleVideoList.forEach { item ->
                                        if (!selectedItemIds.contains(item.id)) {
                                            selectedItemIds.add(item.id)
                                        }
                                    }
                                }
                            }
                        },
                    )
                    Text(
                        modifier = Modifier.weight(1f),
                        text =
                            stringResource(R.string.multiselect_item_count)
                                .format(selectedVideoCount, selectedAudioCount),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    IconButton(
                        onClick = {
                            view.slightHapticFeedback()
                            showRemoveMultipleItemsDialog = true
                        },
                        enabled = selectedItemIds.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = stringResource(id = R.string.remove),
                        )
                    }
                }
            }
        },
        snackbarHost = {
            SnackbarHost(
                hostState = hostState,
                modifier = Modifier.padding(bottom = LocalBottomNavBarPadding.current),
            )
        },
    ) { innerPadding ->
        if (fullVideoList.isEmpty())
            Box(modifier = Modifier.fillMaxSize()) {
                val painter =
                    rememberVectorPainter(image = DynamicColorImageVectors.videoSteaming())
                Column(
                    modifier = Modifier.align(Alignment.Center).widthIn(max = 360.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painter,
                        contentDescription = null,
                        modifier =
                            Modifier.padding(vertical = 20.dp)
                                .fillMaxWidth(0.5f)
                                .widthIn(max = 240.dp),
                    )
                    Text(
                        text = stringResource(R.string.no_downloaded_media),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

        val cellCount =
            when {
                viewState.isGridView && LocalWindowWidthState.current == WindowWidthSizeClass.Expanded -> 3
                viewState.isGridView -> 2
                LocalWindowWidthState.current == WindowWidthSizeClass.Expanded -> 2
                else -> 1
            }
        val span: (LazyGridItemSpanScope) -> GridItemSpan = { GridItemSpan(cellCount) }
        val bottomNavPadding = LocalBottomNavBarPadding.current
        LazyVerticalGrid(
            columns = GridCells.Fixed(cellCount),
            modifier = Modifier,
            state = lazyGridState,
            contentPadding =
                PaddingValues(
                    start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(LocalLayoutDirection.current),
                    bottom = innerPadding.calculateBottomPadding() + bottomNavPadding + 16.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(if (viewState.isGridView) 4.dp else 0.dp),
        ) {
            if (fullVideoList.isNotEmpty()) {
                item(span = span) {
                    Column {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .cinematicGlassChip(cornerRadius = 14.dp, selected = false)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VideoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(16.dp).height(16.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.library_storage_summary,
                                    fullVideoList.size,
                                    FileSizeFormatter.format(totalLibraryBytes),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        AnimatedVisibility(visible = viewState.isSearching) {
                            SealSearchBar(
                                modifier =
                                    Modifier.padding(horizontal = 12.dp).padding(vertical = 8.dp),
                                text = viewState.searchText,
                                placeholderText = stringResource(R.string.search_in_downloads),
                                onValueChange = viewModel::updateSearchText,
                            )
                        }
                        FilterChips(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                }
                if (visibleItemCount == 0) {
                    item(span = span) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.no_matching_results),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    if (viewState.isSearching) viewModel.toggleSearch(false)
                                    viewState.activeExtractor?.let { viewModel.clickExtractorFilter(it) }
                                    if (viewState.videoFilter) viewModel.clickVideoFilter()
                                    if (viewState.audioFilter) viewModel.clickAudioFilter()
                                }
                            ) {
                                Text(stringResource(R.string.reset_filters))
                            }
                        }
                    }
                }
            }
            items(
                items = visibleVideoList,
                key = { it.id },
                contentType = { it.videoPath.contains(AUDIO_REGEX) },
            ) { info ->
                with(info) {
                    MediaListItem(
                        modifier = Modifier.animateItem(),
                        title = videoTitle,
                        author = videoAuthor,
                        thumbnailUrl = thumbnailUrl,
                        videoPath = videoPath,
                        videoFileSize = fileSizeMap.getOrElse(id) { 0L },
                        videoUrl = videoUrl,
                        isGridMode = viewState.isGridView,
                        isSelectEnabled = { isSelectEnabled },
                        isSelected = { selectedItemIds.contains(id) },
                        onSelect = {
                            if (selectedItemIds.contains(id)) selectedItemIds.remove(id)
                            else selectedItemIds.add(id)
                        },
                        onClick = {
                            if (ENABLE_EXPERIMENTAL_FEATURES.getBoolean()) {
                                onPlayVideo(videoPath)
                            } else {
                                FileUtil.openFile(path = videoPath) {
                                    ToastUtil.makeToastSuspend(
                                        App.context.getString(R.string.file_unavailable)
                                    )
                                }
                            }
                        },
                        onLongClick = {
                            isSelectEnabled = true
                            if (!selectedItemIds.contains(id)) selectedItemIds.add(id)
                        },
                        onShowContextMenu = {
                            view.slightHapticFeedback()
                            currentVideoInfo = info
                            showBottomSheet = true
                        },
                    )
                }
            }
        }
    }

    if (showBottomSheet) {
        val isFileAvailable = (fileSizeMap[currentVideoInfo.id] ?: 0L) > 0L
        VideoDetailDrawer(
            sheetState = sheetState,
            info = currentVideoInfo,
            isFileAvailable = isFileAvailable,
            onDismissRequest = {
                scope.launch {
                    try {
                        if (sheetState.isVisible) {
                            sheetState.hide()
                        }
                    } catch (_: Throwable) {
                    } finally {
                        showBottomSheet = false
                    }
                }
            },
            onPlayFile = onPlayVideo,
            onDelete = { showRemoveDialog = true },
            onTrimMedia = { trimmingMediaFile = it },
            onAdjustSubtitle = { adjustingSubtitleFile = it },
        )
    }

    trimmingMediaFile?.let { file ->
        com.junkfood.seal.ui.component.MediaTrimmerDialog(
            file = file,
            onDismissRequest = { trimmingMediaFile = null },
        )
    }

    adjustingSubtitleFile?.let { file ->
        com.junkfood.seal.ui.component.SubtitleAdjustDialog(
            file = file,
            onDismissRequest = { adjustingSubtitleFile = null },
        )
    }

    var deleteFile by remember { mutableStateOf(false) }

    if (showRemoveDialog) {
        RemoveItemDialog(
            info = currentVideoInfo,
            deleteFile = deleteFile,
            onDeleteFileToggled = { deleteFile = it },
            onRemoveConfirm = {
                viewModel.deleteDownloadHistory(listOf(currentVideoInfo), deleteFile = deleteFile)
            },
            onDismissRequest = { showRemoveDialog = false },
        )
    }

    if (showRemoveMultipleItemsDialog) {
        SealDialog(
            onDismissRequest = { showRemoveMultipleItemsDialog = false },
            icon = { Icon(Icons.Outlined.DeleteSweep, null) },
            title = { Text(stringResource(R.string.delete_info)) },
            text = {
                Column {
                    Text(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                        text =
                            stringResource(R.string.delete_multiple_items_msg)
                                .format(selectedItemIds.size),
                    )
                    CheckBoxItem(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        text =
                            stringResource(R.string.delete_file) +
                                " (${selectedFileSizeSum.toFileSizeText()})",
                        checked = deleteFile,
                    ) {
                        deleteFile = !deleteFile
                    }
                }
            },
            confirmButton = {
                ConfirmButton {
                    viewModel.deleteDownloadHistory(
                        infoList = fullVideoList.filter { selectedItemIds.contains(it.id) },
                        deleteFile = deleteFile,
                    )
                    showRemoveMultipleItemsDialog = false
                    isSelectEnabled = false
                }
            },
            dismissButton = { DismissButton { showRemoveMultipleItemsDialog = false } },
        )
    }

    var backupString by remember { mutableStateOf("") }

    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/plain")
        ) { uri ->
            uri?.let {
                scope.launch(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(backupString.toByteArray())
                    }
                    withContext(Dispatchers.Main) { showExportDialog = false }
                }
            }
        }

    if (showExportDialog) {
        val list =
            if (selectedItemIds.isNotEmpty()) {
                videoList.filter { selectedItemIds.contains(it.id) }
            } else {
                videoList.filter { it.filterSort(viewState) }
            }

        ExportDialog(onDismissRequest = { showExportDialog = false }, itemCount = list.size) {
            type,
            destination ->
            list.backupToString(type).let {
                when (destination) {
                    Clipboard -> clipboardManager.setText(AnnotatedString(it))
                    File -> {
                        backupString = it
                        exportLauncher.launch(
                            BackupUtil.getDownloadHistoryExportFilename(context = context)
                        )
                    }
                }
                view.slightHapticFeedback()
                showExportDialog = false
            }
        }
    }

    val importLauncher =
        rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                viewModel.importBackupFromUri(context, uri) {
                    viewModel.showImportedSnackbar(hostState, context, it)
                }
            }
        }

    if (showImportDialog) {

        ImportDialog(onDismissRequest = { showImportDialog = false }) { destination ->
            scope.launch {
                when (destination) {
                    Clipboard -> {
                        clipboardManager.getText()?.text?.let { str ->
                            viewModel.importBackupFromText(str) {
                                viewModel.showImportedSnackbar(hostState, context, it)
                            }
                        }
                    }

                    File -> {
                        importLauncher.launch("text/plain")
                    }
                }
            }
            view.slightHapticFeedback()
            showImportDialog = false
        }
    }
}

private fun List<DownloadedVideoInfo>.backupToString(type: BackupUtil.BackupType): String {
    return when (type) {
        BackupUtil.BackupType.DownloadHistory -> reversed().toJsonString()
        BackupUtil.BackupType.URLList -> toURLListString()
        else -> throw IllegalArgumentException()
    }
}
