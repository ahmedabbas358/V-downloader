package com.junkfood.seal.ui.page.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.EnergySavingsLeaf
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.SignalWifi4Bar
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.ViewComfy
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.LocalBottomNavBarPadding
import com.junkfood.seal.ui.common.LocalCinemaThemePreset
import com.junkfood.seal.ui.common.LocalDynamicColorSwitch
import com.junkfood.seal.ui.common.LocalPaletteStyleIndex
import com.junkfood.seal.ui.common.LocalYouTubeTheme
import com.junkfood.seal.util.STYLE_MONOCHROME
import com.junkfood.seal.ui.common.Route
import com.junkfood.seal.ui.common.cinematicGlass
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.component.PreferenceSubtitle
import com.junkfood.seal.ui.component.PreferencesHintCard
import com.junkfood.seal.ui.component.SettingItem
import com.junkfood.seal.ui.theme.CinemaThemePresetId
import com.junkfood.seal.util.EXTRACT_AUDIO
import com.junkfood.seal.util.PreferenceStrings
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.billing.EntitlementRepository
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.VIDEO_QUALITY

@SuppressLint("BatteryLife")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(
    onNavigateBack: () -> Unit,
    onMenuOpen: (() -> Unit)? = null,
    onNavigateTo: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val isPlayStoreBuild = remember { App.isPlayStoreBuild() }
    var showBatteryHint by remember {
        mutableStateOf(
            !isPlayStoreBuild &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                !pm.isIgnoringBatteryOptimizations(context.packageName)
        )
    }
    var extractAudioEnabled by remember { mutableStateOf(EXTRACT_AUDIO.getBoolean()) }
    var isMeteredNetwork by remember {
        mutableStateOf(runCatching { App.connectivityManager.isActiveNetworkMetered }.getOrDefault(false))
    }
    DisposableEffect(lifecycleOwner, isPlayStoreBuild) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                extractAudioEnabled = EXTRACT_AUDIO.getBoolean()
                isMeteredNetwork = runCatching { App.connectivityManager.isActiveNetworkMetered }.getOrDefault(false)
                if (!isPlayStoreBuild && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    showBatteryHint = !pm.isIgnoringBatteryOptimizations(context.packageName)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val intent =
        if (!isPlayStoreBuild && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent()
        }
    val isActivityAvailable: Boolean =
        if (isPlayStoreBuild || Build.VERSION.SDK_INT < 23) false
        else if (Build.VERSION.SDK_INT < 33)
            context.packageManager
                .queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .isNotEmpty()
        else
            context.packageManager
                .queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_SYSTEM_ONLY.toLong()),
                )
                .isNotEmpty()

    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (!isPlayStoreBuild && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                showBatteryHint = !pm.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
    val entitlementRepository = remember {
        org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<EntitlementRepository>()
    }
    val showProUpgradeUi =
        if (entitlementRepository != null) {
            entitlementRepository.showProUpgradeUiFlow.collectAsStateWithLifecycle().value
        } else {
            false
        }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val activeVideoQuality = PreferenceStrings.getVideoResolutionDesc(VIDEO_QUALITY.getInt())
    val activeThemeSummary =
        when {
            LocalYouTubeTheme.current -> stringResource(R.string.youtube_theme_title)
            LocalDynamicColorSwitch.current -> stringResource(R.string.dynamic_color)
            LocalCinemaThemePreset.current == CinemaThemePresetId.MIDNIGHT_CINEMA ->
                stringResource(R.string.theme_preset_midnight_cinema)
            LocalCinemaThemePreset.current == CinemaThemePresetId.EMERALD_FROST ->
                stringResource(R.string.theme_preset_emerald_frost)
            LocalCinemaThemePreset.current == CinemaThemePresetId.CRIMSON_STUDIO ->
                stringResource(R.string.theme_preset_crimson_studio)
            LocalCinemaThemePreset.current == CinemaThemePresetId.AMETHYST_AURORA ->
                stringResource(R.string.theme_preset_amethyst_aurora)
            LocalCinemaThemePreset.current == CinemaThemePresetId.SUNSET_AMBER ->
                stringResource(R.string.theme_preset_sunset_amber)
            LocalCinemaThemePreset.current == CinemaThemePresetId.OCEANIC_ABYSS ->
                stringResource(R.string.theme_preset_oceanic_abyss)
            LocalPaletteStyleIndex.current == STYLE_MONOCHROME -> stringResource(R.string.youtube_theme_title)
            else -> stringResource(R.string.display_settings)
        }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.settings),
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
                        BackButton(onNavigateBack)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier,
            contentPadding =
                PaddingValues(
                    start = it.calculateStartPadding(LocalLayoutDirection.current),
                    top = it.calculateTopPadding(),
                    end = it.calculateEndPadding(LocalLayoutDirection.current),
                    bottom = it.calculateBottomPadding() + LocalBottomNavBarPadding.current + 16.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isPlayStoreBuild && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                item {
                    AnimatedVisibility(
                        visible = showBatteryHint && isActivityAvailable,
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        PreferencesHintCard(
                            title = stringResource(R.string.battery_configuration),
                            icon = Icons.Rounded.EnergySavingsLeaf,
                            description = stringResource(R.string.battery_configuration_desc),
                        ) {
                            runCatching { launcher.launch(intent) }
                            showBatteryHint =
                                !pm.isIgnoringBatteryOptimizations(context.packageName)
                        }
                    }
                }
            }

            if (showProUpgradeUi) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .cinematicGlass(cornerRadius = 22.dp, accentGlowAlpha = 0.16f)
                            .padding(vertical = 4.dp),
                    ) {
                        SettingItem(
                            title = stringResource(id = R.string.pro_title),
                            description = stringResource(id = R.string.pro_settings_banner_desc),
                            icon = Icons.Rounded.WorkspacePremium,
                        ) {
                            onNavigateTo(Route.PRO_UPGRADE)
                        }
                    }
                }
            }

            item {
                PreferenceSubtitle(text = stringResource(R.string.settings_section_downloads))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .cinematicGlass(cornerRadius = 22.dp, accentGlowAlpha = 0.08f)
                        .padding(vertical = 4.dp),
                ) {
                    SettingItem(
                        title = stringResource(id = R.string.general_settings),
                        description = stringResource(id = R.string.general_settings_desc),
                        icon = Icons.Rounded.SettingsApplications,
                    ) {
                        onNavigateTo(Route.GENERAL_DOWNLOAD_PREFERENCES)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    SettingItem(
                        title = stringResource(id = R.string.download_directory),
                        description = stringResource(id = R.string.download_directory_desc),
                        icon = Icons.Rounded.Folder,
                    ) {
                        onNavigateTo(Route.DOWNLOAD_DIRECTORY)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    SettingItem(
                        title = stringResource(id = R.string.format),
                        description = "${stringResource(id = R.string.format_settings_desc)} · $activeVideoQuality",
                        icon =
                            if (extractAudioEnabled) Icons.Rounded.AudioFile
                            else Icons.Rounded.VideoFile,
                    ) {
                        onNavigateTo(Route.DOWNLOAD_FORMAT)
                    }
                }
            }

            item {
                PreferenceSubtitle(text = stringResource(R.string.settings_section_appearance))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .cinematicGlass(cornerRadius = 22.dp, accentGlowAlpha = 0.10f)
                        .padding(vertical = 4.dp),
                ) {
                    SettingItem(
                        title = stringResource(id = R.string.look_and_feel),
                        description = activeThemeSummary,
                        icon = Icons.Rounded.Palette,
                    ) {
                        onNavigateTo(Route.APPEARANCE)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    SettingItem(
                        title = stringResource(id = R.string.interface_and_interaction),
                        description = "${stringResource(id = R.string.settings_before_download)} · ${stringResource(id = R.string.player_section)}",
                        icon = Icons.Rounded.ViewComfy,
                    ) {
                        onNavigateTo(Route.INTERACTION)
                    }
                }
            }

            item {
                PreferenceSubtitle(text = stringResource(R.string.settings_section_network))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .cinematicGlass(cornerRadius = 22.dp, accentGlowAlpha = 0.08f)
                        .padding(vertical = 4.dp),
                ) {
                    SettingItem(
                        title = stringResource(id = R.string.network),
                        description = stringResource(id = R.string.network_settings_desc),
                        icon =
                            if (isMeteredNetwork)
                                Icons.Rounded.SignalCellular4Bar
                            else Icons.Rounded.SignalWifi4Bar,
                    ) {
                        onNavigateTo(Route.NETWORK_PREFERENCES)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    SettingItem(
                        title = stringResource(id = R.string.cookies),
                        description = stringResource(id = R.string.cookies_desc),
                        icon = Icons.Rounded.Cookie,
                    ) {
                        onNavigateTo(Route.COOKIE_PROFILE)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    SettingItem(
                        title = stringResource(id = R.string.custom_command),
                        description = stringResource(id = R.string.custom_command_desc),
                        icon = Icons.Rounded.Terminal,
                    ) {
                        onNavigateTo(Route.TEMPLATE)
                    }
                }
            }

            item {
                PreferenceSubtitle(text = stringResource(R.string.settings_section_info))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .cinematicGlass(cornerRadius = 22.dp, accentGlowAlpha = 0.06f)
                        .padding(vertical = 4.dp),
                ) {
                    SettingItem(
                        title = stringResource(R.string.trouble_shooting),
                        description = stringResource(R.string.trouble_shooting_desc),
                        icon = Icons.Rounded.BugReport,
                    ) {
                        onNavigateTo(Route.TROUBLESHOOTING)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = Dp.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    SettingItem(
                        title = stringResource(id = R.string.about),
                        description = stringResource(id = R.string.about_page),
                        icon = Icons.Rounded.Info,
                    ) {
                        onNavigateTo(Route.ABOUT)
                    }
                }
            }
        }
    }
}
