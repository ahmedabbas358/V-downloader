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
 * Applies an optical frosted translucent glass surface with a diagonal multi-stop specular rim,
 * dual-corner refractive glow (primary zenith + tertiary counter-bloom), and crisp top-edge sheen
 * without blurring child text or icons. Falls back cleanly when [LocalGlassEffects] is off.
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
    accentGlowAlpha = if (blurRadius > 0f) 0.11f else 0.06f,
)

fun Modifier.cinematicGlass(
    cornerRadius: Dp = 22.dp,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 0.9.dp,
    accentGlowAlpha: Float = 0.09f,
    forceSolid: Boolean = false,
): Modifier = composed {
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val glassEnabled = !forceSolid && LocalGlassEffects.current
    val intensity = LocalAmbientIntensity.current
    val shape = RoundedCornerShape(cornerRadius)
    val colorScheme = MaterialTheme.colorScheme

    val resolvedBase =
        backgroundColor
            ?: when {
                glassEnabled && isDark -> colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)
                glassEnabled && !isDark -> colorScheme.surfaceContainerLowest.copy(alpha = 0.92f)
                isDark -> colorScheme.surfaceContainer
                else -> colorScheme.surfaceContainerLowest
            }

    val topRimHighlight =
        borderColor
            ?: if (glassEnabled) {
                if (isDark) Color.White.copy(alpha = 0.24f)
                else Color.White.copy(alpha = 0.92f)
            } else {
                colorScheme.outlineVariant.copy(alpha = if (isDark) 0.30f else 0.45f)
            }

    val midRimTint =
        if (glassEnabled) {
            colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.14f)
        } else {
            colorScheme.outlineVariant.copy(alpha = if (isDark) 0.24f else 0.36f)
        }

    val bottomRimShadow =
        borderColor?.copy(alpha = borderColor.alpha * 0.38f)
            ?: if (glassEnabled) {
                colorScheme.tertiary.copy(alpha = if (isDark) 0.14f else 0.12f)
            } else {
                colorScheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.38f)
            }

    val borderBrush =
        Brush.linearGradient(
            colors = listOf(topRimHighlight, midRimTint, bottomRimShadow),
            start = Offset(0f, 0f),
            end = Offset(900f, 900f),
        )

    val sheenTopColor =
        if (glassEnabled) {
            if (isDark) Color.White.copy(alpha = 0.085f) else Color.White.copy(alpha = 0.48f)
        } else {
            Color.Transparent
        }
    val tintAccentColor =
        if (glassEnabled && accentGlowAlpha > 0f) {
            colorScheme.primary.copy(alpha = (accentGlowAlpha * intensity * (if (isDark) 1.05f else 0.58f)).coerceIn(0f, 0.24f))
        } else {
            Color.Transparent
        }
    val counterBloomColor =
        if (glassEnabled && accentGlowAlpha > 0f) {
            colorScheme.tertiary.copy(alpha = (accentGlowAlpha * 0.55f * intensity * (if (isDark) 1f else 0.5f)).coerceIn(0f, 0.14f))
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
                        endY = size.height * 0.52f,
                    )
                )
                if (tintAccentColor.alpha > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(tintAccentColor, Color.Transparent),
                            center = Offset(size.width * 0.16f, size.height * 0.10f),
                            radius = size.maxDimension * 0.88f,
                        )
                    )
                }
                if (counterBloomColor.alpha > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(counterBloomColor, Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.92f),
                            radius = size.maxDimension * 0.72f,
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
            selected -> colorScheme.primaryContainer.copy(alpha = if (isDark) 0.90f else 0.95f)
            isDark -> colorScheme.surfaceContainerHigh.copy(alpha = 0.62f)
            else -> colorScheme.surfaceContainerLowest.copy(alpha = 0.86f)
        }
    val borderTint =
        if (selected) colorScheme.primary.copy(alpha = 0.72f) else null
    cinematicGlass(
        cornerRadius = cornerRadius,
        backgroundColor = baseBg,
        borderColor = borderTint,
        borderWidth = if (selected) 1.25.dp else 0.75.dp,
        accentGlowAlpha = if (selected) 0.16f else 0.06f,
    )
}
