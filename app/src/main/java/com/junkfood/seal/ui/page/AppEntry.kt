package com.junkfood.seal.ui.page

import android.webkit.CookieManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import android.os.Build
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navigation
import com.junkfood.seal.App
import com.junkfood.seal.CustomCommandRunner
import com.junkfood.seal.R
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.common.LocalBottomNavBarPadding
import com.junkfood.seal.ui.common.LocalWindowWidthState
import com.junkfood.seal.ui.common.Route
import com.junkfood.seal.ui.component.GlassBottomNavigationBar
import com.junkfood.seal.ui.theme.CinematicAmbientBackdrop
import com.junkfood.seal.ui.common.animatedComposable
import com.junkfood.seal.ui.common.animatedComposableVariant
import com.junkfood.seal.ui.common.arg
import com.junkfood.seal.ui.common.id
import com.junkfood.seal.ui.common.slideInVerticallyComposable
import com.junkfood.seal.ui.page.command.TaskListPage
import com.junkfood.seal.ui.page.command.TaskLogPage
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.page.downloadv2.DownloadPageV2
import com.junkfood.seal.ui.page.download.editor.DownloadEditorScreen
import com.junkfood.seal.ui.page.settings.SettingsPage
import com.junkfood.seal.ui.page.settings.about.AboutPage
import com.junkfood.seal.ui.page.settings.about.CreditsPage
import com.junkfood.seal.ui.page.settings.about.UpdatePage
import com.junkfood.seal.ui.page.settings.appearance.AppearancePreferences
import com.junkfood.seal.ui.page.settings.appearance.DarkThemePreferences
import com.junkfood.seal.ui.page.settings.appearance.LanguagePage
import com.junkfood.seal.ui.page.settings.command.TemplateEditPage
import com.junkfood.seal.ui.page.settings.command.TemplateListPage
import com.junkfood.seal.ui.page.settings.directory.DownloadDirectoryPreferences
import com.junkfood.seal.ui.page.settings.format.DownloadFormatPreferences
import com.junkfood.seal.ui.page.settings.format.SubtitlePreference
import com.junkfood.seal.ui.page.settings.general.GeneralDownloadPreferences
import com.junkfood.seal.ui.page.settings.interaction.InteractionPreferencePage
import com.junkfood.seal.ui.page.settings.network.CookieProfilePage
import com.junkfood.seal.ui.page.settings.network.CookiesViewModel
import com.junkfood.seal.ui.page.settings.network.NetworkPreferences
import com.junkfood.seal.ui.page.settings.network.WebViewPage
import com.junkfood.seal.ui.page.settings.troubleshooting.TroubleShootingPage
import com.junkfood.seal.ui.page.videolist.VideoListPage
import com.junkfood.seal.ui.page.onboarding.OnboardingScreen
import com.junkfood.seal.ui.page.pro.ProUpgradePage
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.updateInt
import com.junkfood.seal.util.WELCOME_DIALOG
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.YT_DLP_VERSION
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import com.junkfood.seal.ui.page.download.rememberDownloadPermissionGate
import com.junkfood.seal.ui.page.downloadv2.configure.Config
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialog
import com.junkfood.seal.ui.page.downloadv2.configure.FormatPage
import com.junkfood.seal.ui.page.downloadv2.configure.PlaylistSelectionPage
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action

private const val TAG = "HomeEntry"

private val TopDestinations =
    listOf(Route.HOME, Route.SOCIAL_HUB, Route.TASK_LIST, Route.SETTINGS_PAGE, Route.SETTINGS, Route.DOWNLOADS)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AppEntry(dialogViewModel: DownloadDialogViewModel) {

    val navController = rememberNavController()
    val context = LocalContext.current
    val view = LocalView.current
    val windowWidth = LocalWindowWidthState.current
    val sheetState by dialogViewModel.sheetStateFlow.collectAsStateWithLifecycle()
    val sheetValue by dialogViewModel.sheetValueFlow.collectAsStateWithLifecycle()
    val cookiesViewModel: CookiesViewModel = koinViewModel()
    val downloader: DownloaderV2 = koinInject()
    val permissionGate = rememberDownloadPermissionGate(
        onBackgroundPermissionGranted = { downloader.onAppEnteredForeground() },
    )
    val gatedPostAction: (Action) -> Unit = { action ->
        when (action) {
            Action.HideSheet, Action.Cancel, Action.Reset -> dialogViewModel.postAction(action)
            else -> permissionGate.runWithPermissions(false) { dialogViewModel.postAction(action) }
        }
    }
    val pendingCookieUrl by dialogViewModel.pendingCookieProfileUrl.collectAsStateWithLifecycle()

    LaunchedEffect(pendingCookieUrl) {
        val cookieUrl = pendingCookieUrl
        if (!cookieUrl.isNullOrBlank()) {
            dialogViewModel.consumeCookieProfileUrl()
            cookiesViewModel.prepareProfileForUrl(cookieUrl)
            runCatching {
                navController.navigate(Route.COOKIE_GENERATOR_WEBVIEW) { launchSingleTop = true }
            }
        }
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val versionReport = App.packageInfo.versionName.toString()
    val appName = stringResource(R.string.app_name)
    val scope = rememberCoroutineScope()
    var firstRunGuideState by rememberSaveable { mutableIntStateOf(WELCOME_DIALOG.getInt()) }

    if (firstRunGuideState > 0) {
        OnboardingScreen { 
            firstRunGuideState = 0
            WELCOME_DIALOG.updateInt(0)
        }
        return
    }

    var showYtDlpWarning by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!App.isPlayStoreBuild()) {
            val missing = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                YT_DLP_VERSION.getString().isEmpty() &&
                    runCatching {
                        com.yausername.youtubedl_android.YoutubeDL.getInstance().version(context)
                    }.getOrNull().isNullOrEmpty()
            }
            if (missing) {
                showYtDlpWarning = true
            }
        }
    }
    if (showYtDlpWarning) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showYtDlpWarning = false },
            title = { Text(stringResource(R.string.yt_dlp_not_found)) },
            text = { Text(stringResource(R.string.ytdlp_startup_prompt)) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showYtDlpWarning = false
                        runCatching {
                            navController.navigate(Route.TROUBLESHOOTING) { launchSingleTop = true }
                        }
                    }
                ) {
                    Text(stringResource(R.string.ytdlp_update_action))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showYtDlpWarning = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    val onNavigateBack: () -> Unit = {
        with(navController) {
            if (currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED &&
                previousBackStackEntry != null
            ) {
                runCatching { popBackStack() }
            }
        }
    }



    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    var currentTopDestination by rememberSaveable { mutableStateOf(currentRoute) }

    LaunchedEffect(currentRoute) {
        if (currentRoute in TopDestinations) {
            currentTopDestination = currentRoute
        }
    }

    val openDrawer: () -> Unit = {
        view.slightHapticFeedback()
        scope.launch { drawerState.open() }
    }
    val navigateToTopDestination: (String) -> Unit = { route ->
        val activeRoute = navController.currentDestination?.route
        val isAlreadyAtTarget =
            activeRoute == route ||
                (route == Route.SETTINGS && activeRoute == Route.SETTINGS_PAGE)
        if (!isAlreadyAtTarget) {
            runCatching {
                if (
                    route == Route.SETTINGS &&
                        navController.currentBackStackEntry?.destination?.parent?.route == Route.SETTINGS
                ) {
                    navController.popBackStack(Route.SETTINGS_PAGE, inclusive = false)
                } else {
                    val isTopLevel = route in TopDestinations
                    navController.navigate(route) {
                        launchSingleTop = true
                        if (isTopLevel) {
                            restoreState = true
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                        }
                    }
                }
            }
        }
    }

    val isTopRoute = currentRoute in TopDestinations
    val hasBottomNavSpace = windowWidth != WindowWidthSizeClass.Expanded && isTopRoute
    val showBottomNav =
        hasBottomNavSpace &&
            !drawerState.isOpen &&
            drawerState.targetValue == DrawerValue.Closed &&
            sheetValue != DownloadDialogViewModel.SheetValue.Expanded

    val taskStateMap = downloader.getTaskStateMap()
    val entitlementRepo = remember {
        org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<com.junkfood.seal.billing.EntitlementRepository>()
    }
    val entitlementState =
        if (entitlementRepo != null) {
            entitlementRepo.entitlementStateFlow.collectAsStateWithLifecycle().value
        } else {
            com.junkfood.seal.billing.EntitlementState.Free
        }
    val remotePolicy =
        if (entitlementRepo != null) {
            entitlementRepo.remotePolicyFlow.collectAsStateWithLifecycle().value
        } else {
            com.junkfood.seal.billing.RemoteControlPolicy.DEFAULT_CLOSED
        }
    val billingNotice =
        if (entitlementRepo != null) {
            entitlementRepo.billingNoticeFlow.collectAsStateWithLifecycle().value
        } else {
            null
        }
    val isTasksLocked =
        if (entitlementRepo != null) {
            !com.junkfood.seal.billing.ProFeatureGate.hasAccess(
                feature = com.junkfood.seal.billing.ProFeature.CUSTOM_COMMANDS,
                entitlementState = entitlementState,
                enforcementEnabled = entitlementRepo.enforcementEnabled,
                policy = remotePolicy,
            )
        } else {
            false
        }
    val openProUpgrade: () -> Unit = {
        runCatching {
            navController.navigate(Route.PRO_UPGRADE) { launchSingleTop = true }
        }
    }
    val activeDownloadCount =
        taskStateMap.count { (_, taskState) ->
            taskState.downloadState is Task.DownloadState.Running ||
                taskState.downloadState is Task.DownloadState.FetchingInfo
        }
    val runningTaskCount =
        CustomCommandRunner.mutableTaskList.values.count {
            it.state is CustomCommandRunner.CustomCommandTask.State.Running
        }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        CinematicAmbientBackdrop(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalBottomNavBarPadding provides if (hasBottomNavSpace) 84.dp else 0.dp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    BackHandler(enabled = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
                        scope.launch { runCatching { drawerState.close() } }
                    }
                    NavigationDrawer(
                        windowWidth = windowWidth,
                        drawerState = drawerState,
                        currentRoute = currentRoute,
                        currentTopDestination = currentTopDestination,
                        activeDownloadCount = activeDownloadCount,
                        runningTaskCount = runningTaskCount,
                        isTasksLocked = isTasksLocked,
                        showQuickSettings = true,
                        gesturesEnabled = drawerState.isOpen || isTopRoute,
                        onDismissRequest = { runCatching { drawerState.close() } },
                        onNavigateToRoute = navigateToTopDestination,
                        footer = {
                            Surface(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Surface(
                                        shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                    ) {
                                        Text(
                                            text = if (versionReport.startsWith("v", ignoreCase = true)) versionReport else "v$versionReport",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        },
                    ) {
                        NavHost(
                            modifier = Modifier.align(Alignment.Center),
                            navController = navController,
                            startDestination = Route.HOME,
                        ) {
                animatedComposable(Route.HOME) {
                    DownloadPageV2(
                        dialogViewModel = dialogViewModel,
                        onPostAction = gatedPostAction,
                        onRequireDownloadPermission = { onAllowed ->
                            permissionGate.runWithPermissions(false, onAllowed)
                        },
                        onRequestBackgroundPermission = {
                            permissionGate.requestNotificationPermission()
                        },
                        onOpenProUpgrade = openProUpgrade,
                        onMenuOpen = openDrawer,
                    )
                }
                animatedComposable(Route.SOCIAL_HUB) {
                    com.junkfood.seal.ui.page.download.SocialHubPage(
                        dialogViewModel = dialogViewModel,
                        onPostAction = gatedPostAction,
                        onMenuOpen = openDrawer,
                    )
                }

                animatedComposable(Route.DOWNLOADS) { 
                    VideoListPage(
                        onNavigateBack = { onNavigateBack() },
                        onMenuOpen = openDrawer,
                        onPlayVideo = { path ->
                            val encoded = android.util.Base64.encodeToString(
                                path.toByteArray(Charsets.UTF_8),
                                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
                            )
                            runCatching { navController.navigate("${Route.MEDIA_PLAYER}/$encoded") }
                        }
                    ) 
                }
                
                animatedComposable(
                    Route.MEDIA_PLAYER arg Route.VIDEO_ID,
                    arguments = listOf(navArgument(Route.VIDEO_ID) { type = NavType.StringType })
                ) {
                    val encodedPath = it.arguments?.getString(Route.VIDEO_ID) ?: ""
                    val path = runCatching {
                        String(
                            android.util.Base64.decode(
                                encodedPath,
                                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
                            ),
                            Charsets.UTF_8,
                        )
                    }.getOrElse { android.net.Uri.decode(encodedPath) }
                    com.junkfood.seal.ui.page.player.MediaPlaybackScreen(
                        videoPath = path,
                        onNavigateBack = onNavigateBack
                    )
                }
                
                animatedComposableVariant(Route.TASK_LIST) {
                    TaskListPage(
                        onNavigateBack = onNavigateBack,
                        onMenuOpen = openDrawer,
                        onNavigateToDetail = {
                            runCatching { navController.navigate(Route.TASK_LOG id it) }
                        },
                        onOpenProUpgrade = openProUpgrade,
                    )
                }
                // New full‑screen download editor
                animatedComposable(
                    Route.DOWNLOAD_EDITOR arg Route.TASK_HASHCODE,
                    arguments = listOf(navArgument(Route.TASK_HASHCODE) { type = NavType.IntType })
                ) { backStackEntry ->
                    val taskId = backStackEntry.arguments?.getInt(Route.TASK_HASHCODE) ?: -1
                    DownloadEditorScreen(
                        taskId = taskId,
                        onNavigateBack = onNavigateBack,
                        dialogViewModel = dialogViewModel
                    )
                }

                // Task log page
                animatedComposable(
                    Route.TASK_LOG arg Route.TASK_HASHCODE,
                    arguments = listOf(navArgument(Route.TASK_HASHCODE) { type = NavType.IntType })
                ) { backStackEntry ->
                    TaskLogPage(
                        onNavigateBack = onNavigateBack,
                        taskHashCode = backStackEntry.arguments?.getInt(Route.TASK_HASHCODE) ?: -1,
                    )
                }

                animatedComposable(Route.PRO_UPGRADE) {
                    ProUpgradePage(onNavigateBack = onNavigateBack)
                }

                settingsGraph(
                    onNavigateBack = onNavigateBack,
                    onMenuOpen = openDrawer,
                    onNavigateTo = { route ->
                        runCatching {
                            navController.navigate(route = route) { launchSingleTop = true }
                        }
                    },
                    cookiesViewModel = cookiesViewModel,
                )
            }

                    AppUpdater()
                    YtdlpUpdater()
                }
                AnimatedVisibility(
                    visible = showBottomNav,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                ) {
                    val navScrimBase = MaterialTheme.colorScheme.background
                    Box(
                        modifier =
                            Modifier.fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops =
                                            arrayOf(
                                                0.0f to ComposeColor.Transparent,
                                                0.35f to navScrimBase.copy(alpha = 0.42f),
                                                0.75f to navScrimBase.copy(alpha = 0.72f),
                                                1.0f to navScrimBase.copy(alpha = 0.80f),
                                            )
                                    )
                                )
                                .padding(top = 18.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        GlassBottomNavigationBar(
                            currentRoute = currentRoute,
                            currentTopDestination = currentTopDestination,
                            activeDownloadCount = activeDownloadCount,
                            runningTaskCount = runningTaskCount,
                            isTasksLocked = isTasksLocked,
                            onNavigateToRoute = navigateToTopDestination,
                        )
                    }
                }
            }
        }

        var preferences by remember {
            mutableStateOf(DownloadUtil.DownloadPreferences.createFromPreferences())
        }
        val state by dialogViewModel.sheetStateFlow.collectAsStateWithLifecycle()
        val selectionState by dialogViewModel.selectionStateFlow.collectAsStateWithLifecycle()
        var showDialog by remember { mutableStateOf(false) }
        val dialogSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    
        val configureUrlKey = (state as? DownloadDialogViewModel.SheetState.Configure)?.urlList
        LaunchedEffect(sheetValue, configureUrlKey) {
            if (sheetValue == DownloadDialogViewModel.SheetValue.Expanded) {
                preferences = DownloadUtil.DownloadPreferences.createFromPreferences()
                showDialog = true
            } else if (showDialog) {
                try {
                    if (dialogSheetState.isVisible) {
                        dialogSheetState.hide()
                    }
                } catch (_: Throwable) {
                } finally {
                    showDialog = false
                }
            }
        }
    
        val navigateToCookiePage: (String, Action) -> Unit = { cookieUrl, closeAction ->
            dialogViewModel.postAction(closeAction)
            if (cookieUrl.isNotBlank()) {
                cookiesViewModel.prepareProfileForUrl(cookieUrl)
                runCatching {
                    navController.navigate(Route.COOKIE_GENERATOR_WEBVIEW) {
                        launchSingleTop = true
                    }
                }
            } else {
                runCatching {
                    navController.navigate(Route.COOKIE_PROFILE) { launchSingleTop = true }
                }
            }
        }

        if (showDialog) {
            val dialogConfig = remember(sheetValue, state) { Config() }
            DownloadDialog(
                state = state,
                sheetState = dialogSheetState,
                config = dialogConfig,
                preferences = preferences,
                onPreferencesUpdate = { preferences = it },
                onNavigateToCookieGeneratorPage = { cookieUrl ->
                    navigateToCookiePage(cookieUrl, Action.HideSheet)
                },
                onOpenProUpgrade = openProUpgrade,
                onActionPost = gatedPostAction,
            )
        }
        when (val currentSelection = selectionState) {
            is DownloadDialogViewModel.SelectionState.FormatSelection ->
                FormatPage(
                    state = currentSelection,
                    onDismissRequest = { dialogViewModel.postAction(Action.Reset) },
                )
            is DownloadDialogViewModel.SelectionState.PlaylistSelection -> {
                PlaylistSelectionPage(
                    state = currentSelection,
                    onActionPost = gatedPostAction,
                    onNavigateToCookieGeneratorPage = { cookieUrl ->
                        navigateToCookiePage(cookieUrl, Action.Reset)
                    },
                    onDismissRequest = { dialogViewModel.postAction(Action.Reset) },
                )
            }
            DownloadDialogViewModel.SelectionState.Idle -> {}
        }
        }

        if (billingNotice != null && entitlementRepo != null) {
            val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
            com.junkfood.seal.ui.component.BillingStatusNoticeDialog(
                notice = billingNotice,
                supportDeviceId = entitlementRepo.supportDeviceId,
                onDismiss = { entitlementRepo.consumeBillingNotice() },
                onCopySupportId = {
                    clipboardManager.setText(
                        androidx.compose.ui.text.AnnotatedString(entitlementRepo.supportDeviceId)
                    )
                    com.junkfood.seal.util.ToastUtil.makeToast(R.string.support_device_id_copied)
                },
                onRetry = openProUpgrade,
            )
        }

        val isArabicUi = java.util.Locale.getDefault().language.startsWith("ar", ignoreCase = true)
        if (remotePolicy.maintenanceMode) {
            val maintMsg =
                (if (isArabicUi) remotePolicy.maintenanceMessageAr.ifBlank { remotePolicy.maintenanceMessageEn }
                else remotePolicy.maintenanceMessageEn.ifBlank { remotePolicy.maintenanceMessageAr })
                    .ifBlank { stringResource(R.string.pro_maintenance_banner_default) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = {},
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                title = { Text(stringResource(R.string.pro_maintenance_title)) },
                text = { Text(maintMsg) },
                confirmButton = {
                    androidx.compose.material3.Button(
                        onClick = { scope.launch { entitlementRepo?.syncRemoteControl() } }
                    ) {
                        Text(stringResource(R.string.billing_notice_retry))
                    }
                },
            )
        } else if (
            remotePolicy.minRequiredVersionCode > 0 &&
                com.junkfood.seal.BuildConfig.VERSION_CODE < remotePolicy.minRequiredVersionCode
        ) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = {},
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                },
                title = { Text(stringResource(R.string.pro_update_required_title)) },
                text = { Text(stringResource(R.string.pro_update_required_body)) },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { scope.launch { entitlementRepo?.syncRemoteControl() } }
                    ) {
                        Text(stringResource(R.string.pro_sync_refresh))
                    }
                },
            )
        }
    }
}

fun NavGraphBuilder.settingsGraph(
    onNavigateBack: () -> Unit,
    onMenuOpen: (() -> Unit)? = null,
    onNavigateTo: (route: String) -> Unit,
    cookiesViewModel: CookiesViewModel,
) {
    navigation(startDestination = Route.SETTINGS_PAGE, route = Route.SETTINGS) {
        animatedComposable(Route.DOWNLOAD_DIRECTORY) {
            DownloadDirectoryPreferences(onNavigateBack)
        }
        animatedComposable(Route.SETTINGS_PAGE) {
            SettingsPage(
                onNavigateBack = onNavigateBack,
                onMenuOpen = onMenuOpen,
                onNavigateTo = onNavigateTo,
            )
        }
        animatedComposable(Route.GENERAL_DOWNLOAD_PREFERENCES) {
            GeneralDownloadPreferences(onNavigateBack = { onNavigateBack() }) {
                onNavigateTo(Route.TEMPLATE)
            }
        }
        animatedComposable(Route.DOWNLOAD_FORMAT) {
            DownloadFormatPreferences(onNavigateBack = onNavigateBack) {
                onNavigateTo(Route.SUBTITLE_PREFERENCES)
            }
        }
        animatedComposable(Route.SUBTITLE_PREFERENCES) { SubtitlePreference { onNavigateBack() } }
        animatedComposable(Route.ABOUT) {
            AboutPage(
                onNavigateBack = onNavigateBack,
                onNavigateToCreditsPage = { onNavigateTo(Route.CREDITS) },
                onNavigateToUpdatePage = { onNavigateTo(Route.AUTO_UPDATE) },
            )
        }
        animatedComposable(Route.CREDITS) { CreditsPage(onNavigateBack) }
        animatedComposable(Route.AUTO_UPDATE) { UpdatePage(onNavigateBack) }
        animatedComposable(Route.APPEARANCE) {
            AppearancePreferences(onNavigateBack = onNavigateBack, onNavigateTo = onNavigateTo)
        }
        animatedComposable(Route.INTERACTION) { InteractionPreferencePage(onBack = onNavigateBack) }
        animatedComposable(Route.LANGUAGES) { LanguagePage { onNavigateBack() } }
        animatedComposable(Route.TEMPLATE) {
            TemplateListPage(onNavigateBack = onNavigateBack) {
                onNavigateTo(Route.TEMPLATE_EDIT id it)
            }
        }
        animatedComposable(
            Route.TEMPLATE_EDIT arg Route.TEMPLATE_ID,
            arguments = listOf(navArgument(Route.TEMPLATE_ID) { type = NavType.IntType }),
        ) {
            TemplateEditPage(onNavigateBack, it.arguments?.getInt(Route.TEMPLATE_ID) ?: -1)
        }
        animatedComposable(Route.DARK_THEME) { DarkThemePreferences { onNavigateBack() } }
        animatedComposable(Route.NETWORK_PREFERENCES) {
            NetworkPreferences(
                navigateToCookieProfilePage = { onNavigateTo(Route.COOKIE_PROFILE) }
            ) {
                onNavigateBack()
            }
        }
        animatedComposable(Route.COOKIE_PROFILE) {
            CookieProfilePage(
                cookiesViewModel = cookiesViewModel,
                navigateToCookieGeneratorPage = { onNavigateTo(Route.COOKIE_GENERATOR_WEBVIEW) },
            ) {
                onNavigateBack()
            }
        }
        animatedComposable(Route.COOKIE_GENERATOR_WEBVIEW) {
            WebViewPage(cookiesViewModel = cookiesViewModel) {
                onNavigateBack()
                CookieManager.getInstance().flush()
            }
        }
        animatedComposable(Route.TROUBLESHOOTING) {
            TroubleShootingPage(onNavigateTo = onNavigateTo, onBack = onNavigateBack)
        }
    }
}
