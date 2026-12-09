package com.junkfood.seal.ui.common

import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Stable
fun Modifier.appleGlassmorphism(cornerRadius: Dp = 24.dp): Modifier =
    cinematicGlass(
        cornerRadius = cornerRadius,
        accentGlowAlpha = 0.09f,
    )
