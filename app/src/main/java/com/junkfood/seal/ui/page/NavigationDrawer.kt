package com.junkfood.seal.ui.page

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.billing.EntitlementRepository
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Badge
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import org.koin.core.context.GlobalContext
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.junkfood.seal.CustomCommandRunner
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.LocalAmbientLighting
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.LocalGlassEffects
import com.junkfood.seal.ui.common.LocalWindowWidthState
import com.junkfood.seal.ui.common.Route
import com.junkfood.seal.ui.common.cinematicGlass
import com.junkfood.seal.ui.common.cinematicGlassChip
import com.junkfood.seal.ui.common.hapticClickable
import com.junkfood.seal.ui.page.downloadv2.DownloadPageImplV2
import com.junkfood.seal.util.DarkThemePreference
import com.junkfood.seal.util.PreferenceUtil
import kotlinx.coroutines.launch

@Composable
fun NavigationDrawer(
    modifier: Modifier = Modifier,
    drawerState: DrawerState,
    windowWidth: WindowWidthSizeClass = LocalWindowWidthState.current,
    currentRoute: String? = null,
    currentTopDestination: String? = null,
    activeDownloadCount: Int? = null,
    runningTaskCount: Int? = null,
    isTasksLocked: Boolean = false,
    showQuickSettings: Boolean = true,
    onNavigateToRoute: (String) -> Unit,
    onDismissRequest: suspend () -> Unit,
    gesturesEnabled: Boolean = true,
    footer: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()

    when (windowWidth) {
        WindowWidthSizeClass.Compact,
        WindowWidthSizeClass.Medium -> {
            ModalNavigationDrawer(
                gesturesEnabled = gesturesEnabled,
                drawerState = drawerState,
                scrimColor = DrawerDefaults.scrimColor,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerState = drawerState,
                        modifier = modifier.fillMaxWidth(0.76f).widthIn(min = 248.dp, max = 296.dp),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets(0),
                    ) {
                        BackHandler(enabled = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
                            scope.launch { runCatching { onDismissRequest() } }
                        }
                        NavigationDrawerSheetContent(
                            modifier = Modifier,
                            currentRoute = currentRoute,
                            currentTopDestination = currentTopDestination,
                            activeDownloadCount = activeDownloadCount,
                            runningTaskCount = runningTaskCount,
                            isTasksLocked = isTasksLocked,
                            showQuickSettings = showQuickSettings,
                            onNavigateToRoute = onNavigateToRoute,
                            onDismissRequest = onDismissRequest,
                            footer = footer,
                        )
                    }
                },
                content = content,
            )
        }
        WindowWidthSizeClass.Expanded -> {
            ModalNavigationDrawer(
                gesturesEnabled = drawerState.isOpen,
                drawerState = drawerState,
                scrimColor = DrawerDefaults.scrimColor,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerState = drawerState,
                        modifier = modifier.fillMaxWidth(0.76f).widthIn(min = 260.dp, max = 304.dp),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets(0),
                    ) {
                        BackHandler(enabled = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
                            scope.launch { runCatching { onDismissRequest() } }
                        }
                        NavigationDrawerSheetContent(
                            modifier = Modifier,
                            currentRoute = currentRoute,
                            currentTopDestination = currentTopDestination,
                            activeDownloadCount = activeDownloadCount,
                            runningTaskCount = runningTaskCount,
                            isTasksLocked = isTasksLocked,
                            showQuickSettings = showQuickSettings,
                            onNavigateToRoute = onNavigateToRoute,
                            onDismissRequest = onDismissRequest,
                            footer = footer,
                        )
                    }
                },
            ) {
                Row {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.zIndex(1f),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxHeight().systemBarsPadding().width(92.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(8.dp))
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            ) {
                                Icon(Icons.Outlined.Menu, null)
                            }
                            Spacer(Modifier.weight(1f))
                            NavigationRailContent(
                                modifier = Modifier,
                                currentTopDestination = currentTopDestination,
                                onNavigateToRoute = onNavigateToRoute,
                            )
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
fun NavigationDrawerSheetContent(
    modifier: Modifier = Modifier,
    currentRoute: String? = null,
    currentTopDestination: String? = null,
    activeDownloadCount: Int? = null,
    runningTaskCount: Int? = null,
    isTasksLocked: Boolean = false,
    showQuickSettings: Boolean = true,
    onNavigateToRoute: (String) -> Unit,
    onDismissRequest: suspend () -> Unit,
    footer: @Composable (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    fun navigateFromDrawer(route: String) {
        scope.launch {
            try {
                onDismissRequest()
            } finally {
                onNavigateToRoute(route)
            }
        }
    }
    Column(
        modifier =
            modifier
                .padding(horizontal = 12.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .systemBarsPadding()
    ) {
        Spacer(Modifier.height(16.dp))

        // Sleek Cinema Glass Drawer Header + Quick Visual Controls
        val isDarkTheme = LocalDarkTheme.current.isDarkTheme()
        val isAmbientEnabled = LocalAmbientLighting.current
        val isGlassEnabled = LocalGlassEffects.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .cinematicGlass(cornerRadius = 20.dp, accentGlowAlpha = 0.14f)
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    color = Color(0xFF0A0C19),
                    modifier = Modifier.size(38.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_brand_emblem),
                        contentDescription = null,
                        modifier = Modifier.padding(5.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        letterSpacing = (-0.4).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { scope.launch { runCatching { onDismissRequest() } } },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                ) {
                    Text(
                        text = if (com.junkfood.seal.BuildConfig.VERSION_NAME.startsWith("v", ignoreCase = true)) {
                            com.junkfood.seal.BuildConfig.VERSION_NAME
                        } else {
                            "v${com.junkfood.seal.BuildConfig.VERSION_NAME}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.smart_media_engine),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .cinematicGlassChip(cornerRadius = 14.dp, selected = isDarkTheme)
                        .hapticClickable {
                            PreferenceUtil.modifyDarkThemePreference(
                                if (isDarkTheme) DarkThemePreference.OFF else DarkThemePreference.ON
                            )
                        }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                        contentDescription = null,
                        tint = if (isDarkTheme) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.dark_mode_short),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = if (isDarkTheme) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .cinematicGlassChip(cornerRadius = 14.dp, selected = isAmbientEnabled)
                        .hapticClickable { PreferenceUtil.switchAmbientLighting() }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = if (isAmbientEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.ambient_lighting_short),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = if (isAmbientEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .cinematicGlassChip(cornerRadius = 14.dp, selected = isGlassEnabled)
                        .hapticClickable { PreferenceUtil.switchGlassEffects() }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BlurOn,
                        contentDescription = null,
                        tint = if (isGlassEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.glass_short),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = if (isGlassEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        val resolvedActiveDownloads =
            activeDownloadCount
                ?: remember {
                    GlobalContext.getOrNull()?.getOrNull<DownloaderV2>()
                }?.getTaskStateMap()?.values?.count {
                    it.downloadState is Task.DownloadState.Running ||
                        it.downloadState is Task.DownloadState.FetchingInfo
                }
                ?: 0

        val isTopLevelRoute =
            currentRoute == null ||
                currentRoute == Route.HOME ||
                currentRoute == Route.SOCIAL_HUB ||
                currentRoute == Route.DOWNLOADS ||
                currentRoute == Route.TASK_LIST ||
                currentRoute == Route.SETTINGS_PAGE ||
                currentRoute == Route.SETTINGS

        ProvideTextStyle(MaterialTheme.typography.labelLarge) {
            NavigationDrawerItem(
                label = { Text(stringResource(R.string.download_queue), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium) },
                icon = { Icon(Icons.Filled.Download, null) },
                badge = if (resolvedActiveDownloads > 0) {
                    {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ) {
                            Text(if (resolvedActiveDownloads > 99) "99+" else resolvedActiveDownloads.toString())
                        }
                    }
                } else null,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                onClick = { navigateFromDrawer(Route.HOME) },
                selected =
                    currentRoute == Route.HOME ||
                        (isTopLevelRoute && currentTopDestination == Route.HOME),
                colors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
            Spacer(Modifier.height(4.dp))

            NavigationDrawerItem(
                label = { Text(stringResource(R.string.social_hub_nav), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium) },
                icon = { Icon(Icons.Outlined.Explore, null) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                onClick = { navigateFromDrawer(Route.SOCIAL_HUB) },
                selected =
                    currentRoute == Route.SOCIAL_HUB ||
                        (isTopLevelRoute && currentTopDestination == Route.SOCIAL_HUB),
                colors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
            Spacer(Modifier.height(4.dp))

            NavigationDrawerItem(
                label = { Text(stringResource(R.string.downloads_history), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium) },
                icon = { Icon(Icons.Outlined.VideoLibrary, null) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                onClick = { navigateFromDrawer(Route.DOWNLOADS) },
                selected =
                    currentRoute == Route.DOWNLOADS ||
                        (isTopLevelRoute && currentTopDestination == Route.DOWNLOADS),
                colors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
            Spacer(Modifier.height(4.dp))

            val runningCustomTaskCount =
                runningTaskCount
                    ?: CustomCommandRunner.mutableTaskList.values.count {
                        it.state is CustomCommandRunner.CustomCommandTask.State.Running
                    }
            NavigationDrawerItem(
                label = { Text(stringResource(R.string.custom_command), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium) },
                icon = { Icon(Icons.Outlined.Terminal, null) },
                badge =
                    when {
                        runningCustomTaskCount > 0 -> {
                            {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ) {
                                    Text(if (runningCustomTaskCount > 99) "99+" else runningCustomTaskCount.toString())
                                }
                            }
                        }
                        isTasksLocked -> {
                            {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    Text(stringResource(R.string.pro_badge_short))
                                }
                            }
                        }
                        else -> null
                    },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                onClick = { navigateFromDrawer(Route.TASK_LIST) },
                selected =
                    currentRoute == Route.TASK_LIST ||
                        (isTopLevelRoute && currentTopDestination == Route.TASK_LIST),
                colors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
            Spacer(Modifier.height(4.dp))

            NavigationDrawerItem(
                label = { Text(stringResource(R.string.settings), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium) },
                icon = { Icon(Icons.Outlined.Settings, null) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                onClick = { navigateFromDrawer(Route.SETTINGS) },
                selected =
                    currentRoute == Route.SETTINGS_PAGE ||
                        currentRoute == Route.SETTINGS ||
                        (isTopLevelRoute &&
                            (currentTopDestination == Route.SETTINGS_PAGE ||
                                currentTopDestination == Route.SETTINGS)),
                colors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )

            val drawerEntitlementRepo = remember {
                org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<EntitlementRepository>()
            }
            val showProInDrawer =
                if (drawerEntitlementRepo != null) {
                    drawerEntitlementRepo.showProUpgradeUiFlow.collectAsStateWithLifecycle().value
                } else {
                    false
                }

            if (showProInDrawer) {
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.pro_title), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
                    icon = { Icon(Icons.Rounded.WorkspacePremium, null) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    onClick = { navigateFromDrawer(Route.PRO_UPGRADE) },
                    selected = currentRoute == Route.PRO_UPGRADE,
                    colors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
                        unselectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
                Spacer(Modifier.height(4.dp))
            }

            if (showQuickSettings) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.quick_settings),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            letterSpacing = 0.5.sp
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.general_settings)) },
                    icon = { Icon(Icons.Rounded.SettingsApplications, null) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    onClick = { navigateFromDrawer(Route.GENERAL_DOWNLOAD_PREFERENCES) },
                    selected = currentRoute == Route.GENERAL_DOWNLOAD_PREFERENCES,
                )
                Spacer(Modifier.height(2.dp))

                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.download_directory)) },
                    icon = { Icon(Icons.Rounded.Folder, null) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    onClick = { navigateFromDrawer(Route.DOWNLOAD_DIRECTORY) },
                    selected = currentRoute == Route.DOWNLOAD_DIRECTORY,
                )
                Spacer(Modifier.height(2.dp))

                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.cookies)) },
                    icon = { Icon(Icons.Rounded.Cookie, null) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    onClick = { navigateFromDrawer(Route.COOKIE_PROFILE) },
                    selected = currentRoute == Route.COOKIE_PROFILE,
                )
                Spacer(Modifier.height(2.dp))

                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.trouble_shooting)) },
                    icon = { Icon(Icons.Rounded.BugReport, null) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    onClick = { navigateFromDrawer(Route.TROUBLESHOOTING) },
                    selected = currentRoute == Route.TROUBLESHOOTING,
                )
                Spacer(Modifier.height(2.dp))

                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.about)) },
                    icon = { Icon(Icons.Rounded.Info, null) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    onClick = { navigateFromDrawer(Route.ABOUT) },
                    selected = currentRoute == Route.ABOUT,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(16.dp))
        footer?.invoke()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun NavigationRailItemVariant(
    modifier: Modifier = Modifier,
    icon: @Composable (() -> Unit),
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            modifier
                .size(56.dp)
                .clip(MaterialTheme.shapes.large)
                .background(
                    if (selected) MaterialTheme.colorScheme.secondaryContainer
                    else Color.Transparent
                )
                .selectable(selected = selected, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides
                if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            icon()
        }
    }
}

@Composable
fun NavigationRailContent(
    modifier: Modifier = Modifier,
    currentTopDestination: String? = null,
    onNavigateToRoute: (String) -> Unit,
) {
    Column(
        modifier = modifier.selectableGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        NavigationRailItemVariant(
            icon = {
                Icon(
                    if (currentTopDestination == Route.HOME) Icons.Filled.Download
                    else Icons.Outlined.Download,
                    stringResource(R.string.download_queue),
                )
            },
            modifier = Modifier,
            selected = currentTopDestination == Route.HOME,
            onClick = { onNavigateToRoute(Route.HOME) },
        )

        NavigationRailItemVariant(
            icon = {
                Icon(
                    if (currentTopDestination == Route.SOCIAL_HUB) Icons.Filled.Explore
                    else Icons.Outlined.Explore,
                    stringResource(R.string.social_hub_nav),
                )
            },
            modifier = Modifier,
            selected = currentTopDestination == Route.SOCIAL_HUB,
            onClick = { onNavigateToRoute(Route.SOCIAL_HUB) },
        )

        NavigationRailItemVariant(
            icon = {
                Icon(
                    if (currentTopDestination == Route.DOWNLOADS) Icons.Filled.VideoLibrary
                    else Icons.Outlined.VideoLibrary,
                    stringResource(R.string.downloads_history),
                )
            },
            modifier = Modifier,
            selected = currentTopDestination == Route.DOWNLOADS,
            onClick = { onNavigateToRoute(Route.DOWNLOADS) },
        )

        NavigationRailItemVariant(
            icon = {
                Icon(
                    if (currentTopDestination == Route.TASK_LIST) Icons.Filled.Terminal
                    else Icons.Outlined.Terminal,
                    stringResource(R.string.custom_command),
                )
            },
            modifier = Modifier,
            selected = currentTopDestination == Route.TASK_LIST,
            onClick = { onNavigateToRoute(Route.TASK_LIST) },
        )

        NavigationRailItemVariant(
            icon = {
                Icon(
                    if (currentTopDestination == Route.SETTINGS_PAGE || currentTopDestination == Route.SETTINGS) Icons.Filled.Settings
                    else Icons.Outlined.Settings,
                    stringResource(R.string.settings),
                )
            },
            modifier = Modifier,
            selected = currentTopDestination == Route.SETTINGS_PAGE || currentTopDestination == Route.SETTINGS,
            onClick = { onNavigateToRoute(Route.SETTINGS) },
        )
    }
}

@Preview(device = "spec:width=673dp,height=841dp")
@Preview(device = "spec:width=1280dp,height=800dp,dpi=240")
@Composable
private fun ExpandedPreview() {
    val widthDp = LocalConfiguration.current.screenWidthDp
    var currentRoute = remember { mutableStateOf(Route.HOME) }

    CompositionLocalProvider(
        LocalWindowWidthState provides
            if (widthDp > 480) WindowWidthSizeClass.Expanded
            else if (widthDp > 360) WindowWidthSizeClass.Medium else WindowWidthSizeClass.Compact
    ) {
        Row {
            val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
            NavigationDrawer(
                currentRoute = currentRoute.value,
                currentTopDestination = currentRoute.value,
                drawerState = drawerState,
                onNavigateToRoute = { currentRoute.value = it },
                onDismissRequest = {},
            ) {
                DownloadPageImplV2(taskDownloadStateMap = remember { mutableStateMapOf() }) { _, _
                    ->
                }
            }
        }
    }
}
