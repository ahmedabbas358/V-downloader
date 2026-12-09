package com.junkfood.seal.ui.page.command

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NewLabel
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.CustomCommandRunner
import com.junkfood.seal.R
import com.junkfood.seal.billing.EntitlementRepository
import com.junkfood.seal.billing.EntitlementState
import com.junkfood.seal.billing.ProFeature
import com.junkfood.seal.billing.ProFeatureGate
import com.junkfood.seal.billing.RemoteControlPolicy
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.common.LocalBottomNavBarPadding
import com.junkfood.seal.ui.common.cinematicGlass
import com.junkfood.seal.ui.common.intState
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.component.ClearButton
import com.junkfood.seal.ui.component.CustomCommandTaskItem
import com.junkfood.seal.ui.component.DismissButton
import com.junkfood.seal.ui.component.FilledButtonWithIcon
import com.junkfood.seal.ui.component.OutlinedButtonChip
import com.junkfood.seal.ui.component.OutlinedButtonWithIcon
import com.junkfood.seal.ui.component.PasteFromClipBoardButton
import com.junkfood.seal.ui.component.ProFeatureGateDialog
import com.junkfood.seal.ui.component.SealDialog
import com.junkfood.seal.ui.component.SealModalBottomSheet
import com.junkfood.seal.ui.component.TaskStatus
import com.junkfood.seal.ui.page.settings.command.CommandTemplateDialog
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.updateInt
import com.junkfood.seal.util.TEMPLATE_ID
import com.junkfood.seal.util.matchUrlFromString
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TaskListPage(
    onNavigateBack: () -> Unit,
    onMenuOpen: (() -> Unit)? = null,
    onNavigateToDetail: (Int) -> Unit,
    onOpenProUpgrade: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    val entitlementRepo = remember {
        org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<EntitlementRepository>()
    }
    val entitlementState =
        if (entitlementRepo != null) {
            entitlementRepo.entitlementStateFlow.collectAsStateWithLifecycle().value
        } else {
            EntitlementState.Free
        }
    val remotePolicy =
        if (entitlementRepo != null) {
            entitlementRepo.remotePolicyFlow.collectAsStateWithLifecycle().value
        } else {
            RemoteControlPolicy.DEFAULT_CLOSED
        }
    val isTasksLocked =
        if (entitlementRepo != null) {
            !ProFeatureGate.hasAccess(
                feature = ProFeature.CUSTOM_COMMANDS,
                entitlementState = entitlementState,
                enforcementEnabled = entitlementRepo.enforcementEnabled,
                policy = remotePolicy,
            )
        } else {
            false
        }
    var showTasksGateDialog by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var showBottomSheet by remember { mutableStateOf(false) }
    val sheetState =
        androidx.compose.material3.rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
        )
    val openCreatorSheet: () -> Unit = {
        if (isTasksLocked) {
            showTasksGateDialog = true
        } else {
            showBottomSheet = true
        }
    }

    val bottomNavPadding = LocalBottomNavBarPadding.current

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.running_tasks),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style =
                            MaterialTheme.typography.titleLarge.copy(
                                fontSize = 19.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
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
                actions = {},
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = openCreatorSheet,
                modifier = Modifier.padding(bottom = bottomNavPadding).padding(vertical = 18.dp, horizontal = 6.dp),
            ) {
                Icon(Icons.Outlined.Add, stringResource(id = R.string.new_task))
            }
        },
    ) { paddings ->
        val clipboardManager = LocalClipboardManager.current
        val tasks = CustomCommandRunner.mutableTaskList.values.toList().sortedBy { it.state.toStatus() }
        if (tasks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(paddings).padding(bottom = bottomNavPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 28.dp)
                        .widthIn(max = 360.dp)
                        .cinematicGlass(cornerRadius = 24.dp, accentGlowAlpha = 0.12f)
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isTasksLocked) Icons.Outlined.Lock else Icons.Outlined.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Text(
                        text =
                            if (isTasksLocked) stringResource(R.string.pro_feat_tools_title)
                            else stringResource(R.string.no_running_tasks_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text =
                            if (isTasksLocked) stringResource(R.string.pro_gate_tasks_desc)
                            else stringResource(R.string.no_running_tasks_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (isTasksLocked) {
                        FilledButtonWithIcon(
                            onClick = onOpenProUpgrade,
                            icon = Icons.Rounded.WorkspacePremium,
                            text = stringResource(R.string.pro_gate_cta_upgrade),
                        )
                    } else {
                        FilledButtonWithIcon(
                            onClick = openCreatorSheet,
                            icon = Icons.Outlined.Add,
                            text = stringResource(R.string.new_task),
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier,
                contentPadding =
                    PaddingValues(
                        start = paddings.calculateStartPadding(LocalLayoutDirection.current) + 24.dp,
                        top = paddings.calculateTopPadding() + 24.dp,
                        end = paddings.calculateEndPadding(LocalLayoutDirection.current) + 24.dp,
                        bottom = paddings.calculateBottomPadding() + bottomNavPadding + 88.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    tasks,
                    key = { it.toKey() },
                ) {
                    it.run {
                        CustomCommandTaskItem(
                            status = state.toStatus(),
                            progress =
                                if (state is CustomCommandRunner.CustomCommandTask.State.Running)
                                    state.progress / 100f
                                else 0f,
                            progressText = currentLine,
                            url = url,
                            templateName = template.name,
                            onCancel = { onCancel() },
                            onCopyError = { onCopyError(clipboardManager) },
                            onRestart = {
                                if (isTasksLocked) {
                                    showTasksGateDialog = true
                                } else {
                                    onRestart()
                                }
                            },
                            onCopyLog = { onCopyLog(clipboardManager) },
                            onShowLog = { onNavigateToDetail(hashCode()) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
    val onDismissRequest: () -> Unit = {
        scope.launch {
            try {
                if (sheetState.isVisible) sheetState.hide()
            } catch (_: Throwable) {
            } finally {
                showBottomSheet = false
            }
        }
    }

    BackHandler(showBottomSheet) { onDismissRequest() }

    if (showBottomSheet)
        SealModalBottomSheet(
            sheetState = sheetState,
            onDismissRequest = onDismissRequest,
            contentPadding = PaddingValues(horizontal = 24.dp),
            content = {
                val clipboardManager = LocalClipboardManager.current

                var showTemplateSelectionDialog by remember { mutableStateOf(false) }
                var showTemplateCreatorDialog by remember { mutableStateOf(false) }
                var showTemplateEditorDialog by remember { mutableStateOf(false) }

                val templates by PreferenceUtil.templateListStateFlow.collectAsStateWithLifecycle()
                val selectedTemplateId by TEMPLATE_ID.intState
                val template =
                    templates.find { it.id == selectedTemplateId }
                        ?: templates.firstOrNull()
                        ?: PreferenceUtil.getTemplateNonBlocking()

                var url by remember { mutableStateOf("") }

                LaunchedEffect(Unit) {
                    url = matchUrlFromString(clipboardManager.getText()?.text.toString(), true)
                }

                Column(
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp)
                ) {
                    TaskCreatorDialogContent(
                        url = url,
                        onValueChange = { url = it },
                        template = template,
                        onTemplateSelectionClicked = { showTemplateSelectionDialog = true },
                        onNewTemplateClicked = { showTemplateCreatorDialog = true },
                        onEditClicked = {
                            if (template.id == 0) showTemplateCreatorDialog = true
                            else showTemplateEditorDialog = true
                        },
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        item {
                            OutlinedButtonWithIcon(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                onClick = onDismissRequest,
                                icon = Icons.Outlined.Cancel,
                                text = stringResource(R.string.cancel),
                            )
                        }
                        item {
                            FilledButtonWithIcon(
                                enabled = url.isNotBlank(),
                                onClick = {
                                    if (isTasksLocked) {
                                        showTasksGateDialog = true
                                        return@FilledButtonWithIcon
                                    }
                                    val cleanUrl = url.trim()
                                    if (cleanUrl.isNotEmpty()) {
                                        view.slightHapticFeedback()
                                        CustomCommandRunner.executeCommandWithUrl(cleanUrl)
                                        onDismissRequest()
                                    }
                                },
                                icon = Icons.Outlined.DownloadDone,
                                text = stringResource(R.string.start),
                            )
                        }
                    }
                }
                if (showTemplateSelectionDialog) {
                    TemplatePickerDialog() { showTemplateSelectionDialog = false }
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
            },
        )

    if (showTasksGateDialog) {
        ProFeatureGateDialog(
            featureTitle = stringResource(R.string.pro_feat_tools_title),
            featureDescription = stringResource(R.string.pro_gate_tasks_desc),
            showUpgradeAction = true,
            onDismissRequest = { showTasksGateDialog = false },
            onOpenUpgrade = onOpenProUpgrade,
        )
    }
}

private fun CustomCommandRunner.CustomCommandTask.State.toStatus(): TaskStatus =
    when (this) {
        CustomCommandRunner.CustomCommandTask.State.Canceled -> TaskStatus.CANCELED
        CustomCommandRunner.CustomCommandTask.State.Completed -> TaskStatus.FINISHED
        is CustomCommandRunner.CustomCommandTask.State.Error -> TaskStatus.ERROR
        is CustomCommandRunner.CustomCommandTask.State.Running -> TaskStatus.RUNNING
    }

@Composable
fun ColumnScope.TaskCreatorDialogContent(
    url: String,
    onValueChange: (String) -> Unit = {},
    template: CommandTemplate,
    onTemplateSelectionClicked: () -> Unit = {},
    onNewTemplateClicked: () -> Unit = {},
    onEditClicked: () -> Unit = {},
) {
    Icon(
        modifier = Modifier.align(Alignment.CenterHorizontally),
        imageVector = Icons.Outlined.Add,
        contentDescription = null,
    )
    Text(
        text = stringResource(id = R.string.new_task),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
    Text(
        text = stringResource(R.string.custom_command_desc),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 24.dp),
    )

    OutlinedTextField(
        value = url,
        onValueChange = onValueChange,
        label = { Text(text = stringResource(id = R.string.video_url)) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 3,
        maxLines = 3,
        trailingIcon = {
            if (url.isNotEmpty()) {
                ClearButton { onValueChange("") }
            } else {
                PasteFromClipBoardButton(onPaste = onValueChange)
            }
        },
        textStyle = LocalTextStyle.current.merge(fontFamily = FontFamily.Monospace),
    )

    LazyRow(
        modifier = Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            OutlinedButtonChip(
                icon = Icons.Outlined.Code,
                label = template.name,
                onClick = onTemplateSelectionClicked,
            )
        }
        item {
            OutlinedButtonChip(
                icon = Icons.Outlined.Edit,
                label = stringResource(id = R.string.edit_template, template.name),
                onClick = onEditClicked,
            )
        }
        item {
            OutlinedButtonChip(
                icon = Icons.Outlined.NewLabel,
                label = stringResource(id = R.string.new_template),
                onClick = onNewTemplateClicked,
            )
        }
    }
}

@Composable
fun TemplatePickerDialog(onDismissRequest: () -> Unit = {}) {
    val templateList by PreferenceUtil.templateListStateFlow.collectAsStateWithLifecycle()
    var selectedId by TEMPLATE_ID.intState
    val scrollState =
        rememberLazyListState(
            initialFirstVisibleItemIndex =
                templateList
                    .indexOfFirst { it.id == selectedId }
                    .run { if (this == -1) 0 else this }
        )

    SealDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = { DismissButton(onClick = onDismissRequest) },
        title = { Text(text = stringResource(id = R.string.template_selection)) },
        icon = { Icon(imageVector = Icons.Outlined.Code, contentDescription = null) },
        text = {
            Box(modifier = Modifier.heightIn(max = 450.dp)) {
                androidx.compose.material3.HorizontalDivider(
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                LazyColumn(state = scrollState) {
                    item { Spacer(modifier = Modifier.height(4.dp)) }
                    items(templateList) {
                        TemplateSingleChoiceItem(
                            text = it.name,
                            supportingText = it.template,
                            selected = it.id == selectedId,
                        ) {
                            selectedId = it.id
                            TEMPLATE_ID.updateInt(it.id)
                            onDismissRequest()
                        }
                    }
                    item { Spacer(modifier = Modifier.height(4.dp)) }
                }
                androidx.compose.material3.HorizontalDivider(
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        },
    )
}

@Composable
fun TemplateSingleChoiceItem(
    modifier: Modifier = Modifier,
    text: String,
    supportingText: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            modifier
                .selectable(selected = selected, enabled = true, onClick = onClick)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        RadioButton(
            modifier = Modifier.padding(end = 8.dp).clearAndSetSemantics {},
            selected = selected,
            onClick = onClick,
        )
        Column {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = supportingText.replace("\n", " "),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
