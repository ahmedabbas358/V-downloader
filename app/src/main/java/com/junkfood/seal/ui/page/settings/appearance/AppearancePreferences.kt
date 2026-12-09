package com.junkfood.seal.ui.page.settings.appearance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.material.color.DynamicColors
import com.junkfood.seal.R
import com.junkfood.seal.billing.EntitlementRepository
import com.junkfood.seal.billing.EntitlementState
import com.junkfood.seal.billing.ProFeature
import com.junkfood.seal.billing.ProFeatureGate
import com.junkfood.seal.billing.RemoteControlPolicy
import com.junkfood.seal.download.Task
import com.junkfood.seal.ui.component.ProFeatureGateDialog
import com.junkfood.seal.ui.common.LocalAmbientIntensityLevel
import com.junkfood.seal.ui.common.LocalAmbientLighting
import com.junkfood.seal.ui.common.LocalCinemaThemePreset
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.LocalDynamicColorSwitch
import com.junkfood.seal.ui.common.LocalGlassEffects
import com.junkfood.seal.ui.common.LocalPaletteStyleIndex
import com.junkfood.seal.ui.common.LocalSeedColor
import com.junkfood.seal.ui.common.LocalYouTubeTheme
import com.junkfood.seal.ui.common.Route
import com.junkfood.seal.ui.common.cinematicGlass
import com.junkfood.seal.ui.common.cinematicGlassChip
import com.junkfood.seal.ui.common.hapticClickable
import com.junkfood.seal.ui.theme.AmbientGlowBox
import com.junkfood.seal.ui.theme.CinemaThemePresetId
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.component.PreferenceItem
import com.junkfood.seal.ui.component.PreferenceSubtitle
import com.junkfood.seal.ui.component.PreferenceSwitch
import com.junkfood.seal.ui.component.PreferenceSwitchWithDivider
import com.junkfood.seal.ui.page.downloadv2.ActionButton
import com.junkfood.seal.ui.page.downloadv2.CardStateIndicator
import com.junkfood.seal.ui.page.downloadv2.VideoCardV2
import com.junkfood.seal.util.DarkThemePreference.Companion.OFF
import com.junkfood.seal.util.DarkThemePreference.Companion.ON
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.STYLE_MONOCHROME
import com.junkfood.seal.util.STYLE_TONAL_SPOT
import com.junkfood.seal.util.paletteStyles
import com.junkfood.seal.util.toDisplayName
import com.kyant.monet.LocalTonalPalettes
import com.kyant.monet.PaletteStyle
import com.kyant.monet.TonalPalettes
import com.kyant.monet.TonalPalettes.Companion.toTonalPalettes
import com.kyant.monet.a1
import com.kyant.monet.a2
import com.kyant.monet.a3
import io.material.hct.Hct
import java.util.Locale
import kotlinx.coroutines.Job

private val ColorList =
    ((4..10) + (1..3)).map { it * 35.0 }.map { Color(Hct.from(it, 40.0, 40.0).toInt()) }

private val DrawableList =
    listOf(R.drawable.sample, R.drawable.sample1, R.drawable.sample2, R.drawable.sample3)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearancePreferences(onNavigateBack: () -> Unit, onNavigateTo: (String) -> Unit) {
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
            rememberTopAppBarState(),
            canScroll = { true },
        )

    val index by remember { mutableIntStateOf(DrawableList.indices.random()) }

    val image by remember(index) { mutableIntStateOf(DrawableList[index]) }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(modifier = Modifier, text = stringResource(id = R.string.look_and_feel))
                },
                colors =
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor =
                            MaterialTheme.colorScheme.surfaceContainer,
                    ),
                navigationIcon = { BackButton(onNavigateBack) },
                scrollBehavior = scrollBehavior,
            )
        },
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(it)) {
                val downloadState = Task.DownloadState.Running(Job(), "", 0.8f)
                val isYouTubeTheme = LocalYouTubeTheme.current
                val currentCinemaPreset = LocalCinemaThemePreset.current
                val isAmbientLighting = LocalAmbientLighting.current
                val ambientIntensityLevel = LocalAmbientIntensityLevel.current
                val isGlassEffects = LocalGlassEffects.current
                val isDynamicColor = LocalDynamicColorSwitch.current

                AmbientGlowBox(
                    model = image,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    intensity = 1.20f,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .cinematicGlass(cornerRadius = 16.dp, accentGlowAlpha = 0.14f)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary,
                                    MaterialTheme.colorScheme.tertiary,
                                ).forEach { dotColor ->
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                }
                                Text(
                                    text = when {
                                        isYouTubeTheme -> stringResource(R.string.youtube_theme_title)
                                        isDynamicColor -> stringResource(R.string.dynamic_color)
                                        currentCinemaPreset != CinemaThemePresetId.ADAPTIVE ->
                                            stringResource(R.string.cinema_theme_preset)
                                        else -> stringResource(R.string.theme_preset_adaptive)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BlurOn,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = if (isGlassEffects) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                )
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = if (isAmbientLighting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
                                )
                            }
                        }

                        VideoCardV2(
                            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                            title = stringResource(R.string.video_title_sample_text),
                            uploader = stringResource(R.string.video_creator_sample_text),
                            thumbnailModel = image,
                            stateIndicator = {
                                CardStateIndicator(modifier = Modifier, downloadState = downloadState)
                            },
                            actionButton = {
                                ActionButton(modifier = Modifier, downloadState = downloadState) {}
                            },
                        ) {}
                    }
                }
                Spacer(Modifier.height(6.dp))
                val pageCount = ColorList.size + 1

                val pagerState =
                    rememberPagerState(
                        initialPage =
                            (if (LocalYouTubeTheme.current || LocalPaletteStyleIndex.current == STYLE_MONOCHROME) pageCount - 1
                            else
                                ColorList.indexOf(Color(LocalSeedColor.current)).run {
                                    if (this == -1) 0 else this
                                }).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                    ) {
                        pageCount
                    }

                HorizontalPager(
                    modifier = Modifier.fillMaxWidth(),
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) { page ->
                    if (page < pageCount - 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            ColorButtons(ColorList[page])
                        }
                    } else {
                        // ColorButton for Monochrome / YouTube theme
                        val isSelected =
                            LocalYouTubeTheme.current ||
                                (LocalPaletteStyleIndex.current == STYLE_MONOCHROME &&
                                    !LocalDynamicColorSwitch.current)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            ColorButtonImpl(
                                modifier = Modifier,
                                isSelected = { isSelected },
                                tonalPalettes =
                                    Color.Black.toTonalPalettes(PaletteStyle.Monochrome),
                                onClick = {
                                    PreferenceUtil.switchDynamicColor(enabled = false)
                                    PreferenceUtil.modifyThemeSeedColor(
                                        Color.Black.toArgb(),
                                        STYLE_MONOCHROME,
                                    )
                                    PreferenceUtil.switchYouTubeTheme(enabled = true)
                                },
                            )
                        }
                    }
                }

                NativeHorizontalPagerIndicator(
                    pagerState = pagerState,
                    pageCount = pageCount,
                    modifier =
                        Modifier.clearAndSetSemantics {}
                            .align(Alignment.CenterHorizontally)
                            .padding(vertical = 12.dp),
                    activeColor = MaterialTheme.colorScheme.primary,
                    inactiveColor = MaterialTheme.colorScheme.outlineVariant,
                    indicatorSize = 6.dp,
                )
                val isYouTubeTheme = LocalYouTubeTheme.current
                val currentCinemaPreset = LocalCinemaThemePreset.current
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
                val canUseCinemaThemes =
                    if (entitlementRepo != null) {
                        ProFeatureGate.hasAccess(
                            feature = ProFeature.CINEMA_THEMES,
                            entitlementState = entitlementState,
                            enforcementEnabled = entitlementRepo.enforcementEnabled,
                            policy = remotePolicy,
                        )
                    } else {
                        true
                    }
                var showCinemaGateDialog by remember { mutableStateOf(false) }

                PreferenceSubtitle(text = stringResource(R.string.cinema_theme_preset))
                CinemaThemePresetStrip(
                    selectedPreset = currentCinemaPreset,
                    isDynamicColorEnabled = isDynamicColor,
                    isYouTubeTheme = isYouTubeTheme,
                    canUseCinemaThemes = canUseCinemaThemes,
                    onSelectPreset = { presetId ->
                        if (presetId != CinemaThemePresetId.ADAPTIVE && !canUseCinemaThemes) {
                            showCinemaGateDialog = true
                        } else {
                            PreferenceUtil.selectCinemaThemePreset(presetId)
                        }
                    },
                )
                if (showCinemaGateDialog) {
                    ProFeatureGateDialog(
                        featureTitle = stringResource(R.string.pro_feat_cinema_title),
                        featureDescription = stringResource(R.string.pro_gate_cinema_desc),
                        showUpgradeAction = true,
                        onDismissRequest = { showCinemaGateDialog = false },
                        onOpenUpgrade = { onNavigateTo(Route.PRO_UPGRADE) },
                    )
                }
                PreferenceSwitch(
                    title = stringResource(id = R.string.youtube_theme_title),
                    description = stringResource(id = R.string.youtube_theme_desc),
                    icon = Icons.Outlined.Contrast,
                    isChecked = isYouTubeTheme,
                    onClick = { PreferenceUtil.switchYouTubeTheme() },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.ambient_lighting),
                    description = stringResource(id = R.string.ambient_lighting_desc),
                    icon = Icons.Outlined.AutoAwesome,
                    isChecked = isAmbientLighting,
                    onClick = { PreferenceUtil.switchAmbientLighting() },
                )
                AnimatedVisibility(visible = isAmbientLighting) {
                    AmbientIntensitySelector(
                        selectedLevel = ambientIntensityLevel,
                        onSelectLevel = { PreferenceUtil.setAmbientIntensityLevel(it) },
                    )
                }
                PreferenceSwitch(
                    title = stringResource(id = R.string.glass_effects),
                    description = stringResource(id = R.string.glass_effects_desc),
                    icon = Icons.Outlined.BlurOn,
                    isChecked = isGlassEffects,
                    onClick = { PreferenceUtil.switchGlassEffects() },
                )
                if (DynamicColors.isDynamicColorAvailable()) {
                    PreferenceSwitch(
                        title = stringResource(id = R.string.dynamic_color),
                        description = stringResource(id = R.string.dynamic_color_desc),
                        icon = Icons.Outlined.Colorize,
                        isChecked = LocalDynamicColorSwitch.current,
                        onClick = { PreferenceUtil.switchDynamicColor() },
                    )
                }
                val isDarkTheme = LocalDarkTheme.current.isDarkTheme()
                PreferenceSwitchWithDivider(
                    title = stringResource(id = R.string.dark_theme),
                    icon = if (isDarkTheme) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                    isChecked = isDarkTheme,
                    description = LocalDarkTheme.current.getDarkThemeDesc(),
                    onChecked = {
                        PreferenceUtil.modifyDarkThemePreference(if (isDarkTheme) OFF else ON)
                    },
                    onClick = { onNavigateTo(Route.DARK_THEME) },
                )
                PreferenceItem(
                    title = stringResource(R.string.language),
                    icon = Icons.Outlined.Language,
                    description =
                        PreferenceUtil.getLocaleFromPreference()?.toDisplayName()
                            ?: stringResource(R.string.follow_system),
                ) {
                    onNavigateTo(Route.LANGUAGES)
                }
                Spacer(Modifier.navigationBarsPadding().height(20.dp))
            }
        },
    )
}

@Composable
private fun CinemaThemePresetStrip(
    selectedPreset: Int,
    isDynamicColorEnabled: Boolean,
    isYouTubeTheme: Boolean,
    canUseCinemaThemes: Boolean,
    onSelectPreset: (Int) -> Unit,
) {
    val presets = remember {
        listOf(
            Triple(CinemaThemePresetId.ADAPTIVE, R.string.theme_preset_adaptive, Pair(Color(0xFF94A3B8), Color(0xFF475569))),
            Triple(CinemaThemePresetId.MIDNIGHT_CINEMA, R.string.theme_preset_midnight_cinema, Pair(Color(0xFF93C5FD), Color(0xFF1D3B6E))),
            Triple(CinemaThemePresetId.EMERALD_FROST, R.string.theme_preset_emerald_frost, Pair(Color(0xFF6EE7B7), Color(0xFF114B39))),
            Triple(CinemaThemePresetId.CRIMSON_STUDIO, R.string.theme_preset_crimson_studio, Pair(Color(0xFFFF8A9B), Color(0xFF631426))),
            Triple(CinemaThemePresetId.AMETHYST_AURORA, R.string.theme_preset_amethyst_aurora, Pair(Color(0xFFC4B5FD), Color(0xFF3F237D))),
            Triple(CinemaThemePresetId.SUNSET_AMBER, R.string.theme_preset_sunset_amber, Pair(Color(0xFFFCD34D), Color(0xFF5A3B06))),
            Triple(CinemaThemePresetId.OCEANIC_ABYSS, R.string.theme_preset_oceanic_abyss, Pair(Color(0xFF38BDF8), Color(0xFF0C4161))),
        )
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(presets, key = { it.first }) { (id, labelRes, swatchPair) ->
            val isSelected =
                !isDynamicColorEnabled &&
                    !isYouTubeTheme &&
                    selectedPreset == id
            val isLocked = id != CinemaThemePresetId.ADAPTIVE && !canUseCinemaThemes
            Box(
                modifier =
                    Modifier.cinematicGlassChip(cornerRadius = 20.dp, selected = isSelected)
                        .hapticClickable { onSelectPreset(id) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier =
                            Modifier.size(26.dp)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            width = 1.6.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape,
                                        ).padding(2.5.dp)
                                    } else {
                                        Modifier.border(
                                            width = 0.8.dp,
                                            color = Color.White.copy(alpha = 0.28f),
                                            shape = CircleShape,
                                        )
                                    }
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(swatchPair.first, swatchPair.second)
                                    )
                                )
                    ) {
                        Box(
                            modifier =
                                Modifier.size(10.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(swatchPair.first.copy(alpha = 0.94f))
                        )
                    }
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        color =
                            if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    } else if (isLocked) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbientIntensitySelector(
    selectedLevel: Int,
    onSelectLevel: (Int) -> Unit,
) {
    val levels = remember {
        listOf(
            0 to R.string.ambient_intensity_subtle,
            1 to R.string.ambient_intensity_balanced,
            2 to R.string.ambient_intensity_vivid,
        )
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.ambient_intensity),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            levels.forEach { (level, labelRes) ->
                val isSelected = selectedLevel == level
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectLevel(level) },
                    label = { Text(stringResource(labelRes)) },
                    leadingIcon =
                        if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else {
                            null
                        },
                )
            }
        }
    }
}

@Composable
private fun NativeHorizontalPagerIndicator(
    pagerState: PagerState,
    pageCount: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.outlineVariant,
    indicatorSize: Dp = 6.dp,
    spacing: Dp = 6.dp,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { page ->
            val selected = pagerState.currentPage == page
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) activeColor else inactiveColor)
                    .size(if (selected) indicatorSize + 2.dp else indicatorSize)
            )
        }
    }
}

@Composable
fun RowScope.ColorButtons(color: Color) {
    paletteStyles.subList(STYLE_TONAL_SPOT, STYLE_MONOCHROME).forEachIndexed { index, style ->
        ColorButton(color = color, index = index, tonalStyle = style)
    }
}

@Composable
fun RowScope.ColorButton(
    modifier: Modifier = Modifier,
    color: Color = Color.Green,
    index: Int = 0,
    tonalStyle: PaletteStyle = PaletteStyle.TonalSpot,
) {
    val tonalPalettes = remember(color, tonalStyle) { color.toTonalPalettes(tonalStyle) }
    val isSelect =
        !LocalDynamicColorSwitch.current &&
            !LocalYouTubeTheme.current &&
            LocalCinemaThemePreset.current == CinemaThemePresetId.ADAPTIVE &&
            LocalSeedColor.current == color.toArgb() &&
            LocalPaletteStyleIndex.current == index
    ColorButtonImpl(modifier = modifier, tonalPalettes = tonalPalettes, isSelected = { isSelect }) {
        PreferenceUtil.switchYouTubeTheme(enabled = false)
        PreferenceUtil.switchDynamicColor(enabled = false)
        PreferenceUtil.modifyThemeSeedColor(color.toArgb(), index)
    }
}

@Composable
fun RowScope.ColorButtonImpl(
    modifier: Modifier = Modifier,
    isSelected: () -> Boolean = { false },
    tonalPalettes: TonalPalettes,
    cardColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    onClick: () -> Unit = {},
) {

    val containerSize by animateDpAsState(targetValue = if (isSelected.invoke()) 28.dp else 0.dp)
    val iconSize by animateDpAsState(targetValue = if (isSelected.invoke()) 16.dp else 0.dp)

    Surface(
        modifier =
            modifier
                .padding(4.dp)
                .sizeIn(maxHeight = 80.dp, maxWidth = 80.dp, minHeight = 64.dp, minWidth = 64.dp)
                .weight(1f, false)
                .aspectRatio(1f),
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        onClick = onClick,
    ) {
        CompositionLocalProvider(LocalTonalPalettes provides tonalPalettes) {
            val color1 = 80.a1
            val color2 = 90.a2
            val color3 = 60.a3
            Box(Modifier.fillMaxSize()) {
                Box(
                    modifier =
                        modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .drawBehind { drawCircle(color1) }
                            .align(Alignment.Center)
                ) {
                    Surface(
                        color = color2,
                        modifier = Modifier.align(Alignment.BottomStart).size(24.dp),
                    ) {}
                    Surface(
                        color = color3,
                        modifier = Modifier.align(Alignment.BottomEnd).size(24.dp),
                    ) {}
                    Box(
                        modifier =
                            Modifier.align(Alignment.Center)
                                .clip(CircleShape)
                                .size(containerSize)
                                .drawBehind { drawCircle(containerColor) }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            modifier = Modifier.size(iconSize).align(Alignment.Center),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
    }
}
