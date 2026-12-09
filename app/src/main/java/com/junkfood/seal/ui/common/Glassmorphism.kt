package com.junkfood.seal.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Applies a frosted translucent glass surface with a directional specular top rim
 * without blurring child text or icons. Falls back gracefully to an elevated solid
 * surface when [LocalGlassEffects] is disabled.
 */
fun Modifier.glassmorphism(
    cornerRadius: Dp = 24.dp,
    blurRadius: Float = 0f,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
): Modifier = cinematicGlass(
    cornerRadius = cornerRadius,
    backgroundColor = backgroundColor,
    borderColor = borderColor,
    accentGlowAlpha = if (blurRadius > 0f) 0.10f else 0.05f,
)

fun Modifier.cinematicGlass(
    cornerRadius: Dp = 22.dp,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 0.85.dp,
    accentGlowAlpha: Float = 0.08f,
    forceSolid: Boolean = false,
): Modifier = composed {
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val glassEnabled = !forceSolid && LocalGlassEffects.current
    val shape = RoundedCornerShape(cornerRadius)
    val colorScheme = MaterialTheme.colorScheme

    val resolvedBase =
        backgroundColor
            ?: when {
                glassEnabled && isDark -> colorScheme.surfaceContainerHigh.copy(alpha = 0.68f)
                glassEnabled && !isDark -> colorScheme.surfaceContainerLowest.copy(alpha = 0.82f)
                isDark -> colorScheme.surfaceContainer
                else -> colorScheme.surfaceContainerLowest
            }

    val topRimHighlight =
        borderColor
            ?: if (glassEnabled) {
                if (isDark) Color.White.copy(alpha = 0.20f)
                else Color.White.copy(alpha = 0.88f)
            } else {
                colorScheme.outlineVariant.copy(alpha = if (isDark) 0.30f else 0.45f)
            }

    val bottomRimShadow =
        borderColor?.copy(alpha = borderColor.alpha * 0.4f)
            ?: if (glassEnabled) {
                colorScheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.32f)
            } else {
                colorScheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.38f)
            }

    val borderBrush =
        Brush.verticalGradient(
            colors = listOf(topRimHighlight, bottomRimShadow),
        )

    val sheenTopColor =
        if (glassEnabled) {
            if (isDark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.42f)
        } else {
            Color.Transparent
        }
    val tintAccentColor =
        if (glassEnabled && accentGlowAlpha > 0f) {
            colorScheme.primary.copy(alpha = accentGlowAlpha * (if (isDark) 1f else 0.55f))
        } else {
            Color.Transparent
        }

    this.then(
        Modifier
            .clip(shape)
            .background(resolvedBase)
            .drawBehind {
                if (!glassEnabled) return@drawBehind
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(sheenTopColor, Color.Transparent),
                        endY = size.height * 0.55f,
                    )
                )
                if (tintAccentColor.alpha > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(tintAccentColor, Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.12f),
                            radius = size.maxDimension * 0.85f,
                        )
                    )
                }
            }
            .border(borderWidth, borderBrush, shape)
    )
}

fun Modifier.cinematicGlassChip(
    cornerRadius: Dp = 14.dp,
    selected: Boolean = false,
): Modifier = composed {
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val colorScheme = MaterialTheme.colorScheme
    val baseBg =
        when {
            selected -> colorScheme.primaryContainer.copy(alpha = if (isDark) 0.88f else 0.94f)
            isDark -> colorScheme.surfaceContainerHigh.copy(alpha = 0.62f)
            else -> colorScheme.surfaceContainerLowest.copy(alpha = 0.84f)
        }
    val borderTint =
        if (selected) colorScheme.primary.copy(alpha = 0.65f) else null
    cinematicGlass(
        cornerRadius = cornerRadius,
        backgroundColor = baseBg,
        borderColor = borderTint,
        borderWidth = if (selected) 1.25.dp else 0.75.dp,
        accentGlowAlpha = if (selected) 0.14f else 0.06f,
    )
}
