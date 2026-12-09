package com.junkfood.seal.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.GlassTier
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.LocalGlassEffects
import com.junkfood.seal.ui.common.Route
import com.junkfood.seal.ui.common.cinematicGlass

private data class BottomNavDestination(
    val route: String,
    val labelRes: Int,
    val a11yLabelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0,
    val isProLocked: Boolean = false,
)

@Composable
fun GlassBottomNavigationBar(
    currentRoute: String?,
    currentTopDestination: String?,
    activeDownloadCount: Int = 0,
    runningTaskCount: Int = 0,
    isTasksLocked: Boolean = false,
    onNavigateToRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val glassEnabled = LocalGlassEffects.current
    val pillShape = RoundedCornerShape(28.dp)

    val destinations =
        remember(activeDownloadCount, runningTaskCount, isTasksLocked) {
            listOf(
                BottomNavDestination(
                    route = Route.HOME,
                    labelRes = R.string.nav_queue,
                    a11yLabelRes = R.string.download_queue,
                    selectedIcon = Icons.Filled.Download,
                    unselectedIcon = Icons.Outlined.Download,
                    badgeCount = activeDownloadCount,
                ),
                BottomNavDestination(
                    route = Route.SOCIAL_HUB,
                    labelRes = R.string.nav_hub,
                    a11yLabelRes = R.string.social_hub_nav,
                    selectedIcon = Icons.Filled.Explore,
                    unselectedIcon = Icons.Outlined.Explore,
                ),
                BottomNavDestination(
                    route = Route.DOWNLOADS,
                    labelRes = R.string.nav_library,
                    a11yLabelRes = R.string.downloads_history,
                    selectedIcon = Icons.Filled.VideoLibrary,
                    unselectedIcon = Icons.Outlined.VideoLibrary,
                ),
                BottomNavDestination(
                    route = Route.TASK_LIST,
                    labelRes = R.string.nav_tasks,
                    a11yLabelRes = R.string.running_tasks,
                    selectedIcon = Icons.Filled.Terminal,
                    unselectedIcon = Icons.Outlined.Terminal,
                    badgeCount = runningTaskCount,
                    isProLocked = isTasksLocked,
                ),
                BottomNavDestination(
                    route = Route.SETTINGS_PAGE,
                    labelRes = R.string.nav_settings,
                    a11yLabelRes = R.string.settings,
                    selectedIcon = Icons.Filled.Settings,
                    unselectedIcon = Icons.Outlined.Settings,
                ),
            )
        }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .height(64.dp)
                    .shadow(
                        elevation = if (glassEnabled) 16.dp else 8.dp,
                        shape = pillShape,
                        ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.14f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.50f else 0.18f),
                    )
                    .cinematicGlass(
                        cornerRadius = 28.dp,
                        tier = GlassTier.Overlay,
                        accentGlowAlpha = 0.14f,
                    )
                    .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { dest ->
                val activeTarget = currentRoute ?: currentTopDestination
                val isSelected =
                    if (dest.route == Route.SETTINGS_PAGE) {
                        activeTarget == Route.SETTINGS_PAGE || activeTarget == Route.SETTINGS
                    } else {
                        activeTarget == dest.route
                    }
                GlassBottomNavItem(
                    destination = dest,
                    isSelected = isSelected,
                    onClick = {
                        view.slightHapticFeedback()
                        val targetRoute =
                            if (dest.route == Route.SETTINGS_PAGE) Route.SETTINGS else dest.route
                        onNavigateToRoute(targetRoute)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GlassBottomNavItem(
    destination: BottomNavDestination,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val glassEnabled = LocalGlassEffects.current
    val glowColor = MaterialTheme.colorScheme.primary
    val indicatorWidth by
        animateDpAsState(
            targetValue = if (isSelected) 50.dp else 0.dp,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "navIndicatorWidth",
        )
    val iconScale by
        animateFloatAsState(
            targetValue = if (isSelected) 1.08f else 1.0f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "navIconScale",
        )
    val contentColor by
        animateColorAsState(
            targetValue =
                if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = tween(durationMillis = 180),
            label = "navItemContent",
        )
    val labelColor by
        animateColorAsState(
            targetValue =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
            animationSpec = tween(durationMillis = 180),
            label = "navItemLabel",
        )

    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    role = Role.Tab,
                    onClick = onClick,
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier =
                Modifier.height(32.dp)
                    .width(60.dp)
                    .drawBehind {
                        if (isSelected && glassEnabled) {
                            drawCircle(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                glowColor.copy(alpha = 0.28f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(size.width / 2f, size.height / 2f),
                                        radius = size.maxDimension * 0.68f,
                                    )
                            )
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            if (indicatorWidth > 2.dp) {
                Box(
                    modifier =
                        Modifier
                            .width(indicatorWidth)
                            .height(30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors =
                                        listOf(
                                            MaterialTheme.colorScheme.primaryContainer,
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.84f),
                                        )
                                )
                            )
                            .then(
                                if (glassEnabled) {
                                    Modifier.border(
                                        width = 0.85.dp,
                                        brush =
                                            Brush.verticalGradient(
                                                colors =
                                                    listOf(
                                                        if (isDark) Color.White.copy(alpha = 0.28f)
                                                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                                    )
                                            ),
                                        shape = RoundedCornerShape(15.dp),
                                    )
                                } else {
                                    Modifier
                                }
                            )
                )
            }
            val iconVector =
                if (isSelected) destination.selectedIcon else destination.unselectedIcon
            val iconModifier =
                Modifier.size(20.dp).graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
            Icon(
                imageVector = iconVector,
                contentDescription = stringResource(destination.a11yLabelRes),
                tint = contentColor,
                modifier = iconModifier,
            )
            if (destination.badgeCount > 0) {
                Badge(
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .offset(x = (-10).dp, y = 0.dp)
                            .border(
                                width = 1.5.dp,
                                color =
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CircleShape,
                            ),
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ) {
                    Text(
                        text =
                            if (destination.badgeCount > 99) "99+"
                            else destination.badgeCount.toString(),
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                    )
                }
            } else if (destination.isProLocked) {
                Badge(
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .offset(x = (-9).dp, y = 0.dp)
                            .border(
                                width = 1.5.dp,
                                color =
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CircleShape,
                            ),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(
                        text = stringResource(R.string.pro_badge_short),
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontSize = 7.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(destination.labelRes),
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    letterSpacing = 0.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
            color = labelColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
