package com.junkfood.seal.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Optical elevation tiers engineered to prevent muddy transparency bleed-through while delivering
 * sculptural, studio-grade frosted glass aesthetics across Light, Dark, Cinema, and OLED modes.
 *
 * - [Card]: Content-layer surfaces resting over [CinematicAmbientBackdrop] (never over other text).
 * - [ElevatedCard]: Hero cards, banners, and highlighted controls with crisp specular definition.
 * - [Chip]: Compact filter/status pills with crisp edge contrast and solid fallback when glass is off.
 * - [Overlay]: 100% opaque optical base for floating bars, selection bars, drawers, and sheets that
 *   sit ABOVE scrolled cards/text — eliminates unblurred content bleed completely while retaining
 *   internal specular highlight and dual-corner refractive depth.
 */
enum class GlassTier {
    Card,
    ElevatedCard,
    Chip,
    Overlay,
}

/**
 * Legacy helper delegating cleanly to [cinematicGlass].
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
    tier = GlassTier.Card,
)

fun Modifier.cinematicGlass(
    cornerRadius: Dp = 22.dp,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 0.9.dp,
    accentGlowAlpha: Float = 0.085f,
    forceSolid: Boolean = false,
    tier: GlassTier = GlassTier.Card,
): Modifier = composed {
    val darkTheme = LocalDarkTheme.current
    val isDark = darkTheme.isDarkTheme()
    val isHighContrast = darkTheme.isHighContrastModeEnabled
    val glassEnabled = !forceSolid && LocalGlassEffects.current
    val intensity = LocalAmbientIntensity.current
    val shape = RoundedCornerShape(cornerRadius)
    val colorScheme = MaterialTheme.colorScheme

    val resolvedBase =
        backgroundColor
            ?: when (tier) {
                GlassTier.Overlay -> {
                    when {
                        isDark && isHighContrast -> colorScheme.surfaceContainerLow
                        isDark -> colorScheme.surfaceContainerHigh
                        else -> colorScheme.surfaceContainerLowest
                    }
                }
                GlassTier.ElevatedCard -> {
                    when {
                        glassEnabled && isDark && isHighContrast ->
                            colorScheme.surfaceContainerLow.copy(alpha = 0.96f)
                        glassEnabled && isDark ->
                            colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                        glassEnabled && !isDark ->
                            colorScheme.surfaceContainerLowest.copy(alpha = 0.96f)
                        isDark -> colorScheme.surfaceContainerHigh
                        else -> colorScheme.surfaceContainerLowest
                    }
                }
                GlassTier.Chip -> {
                    when {
                        glassEnabled && isDark -> colorScheme.surfaceContainerHigh.copy(alpha = 0.86f)
                        glassEnabled && !isDark -> colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
                        isDark -> colorScheme.surfaceContainerHigh
                        else -> colorScheme.surfaceContainerLow
                    }
                }
                GlassTier.Card -> {
                    when {
                        glassEnabled && isDark && isHighContrast ->
                            colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
                        glassEnabled && isDark ->
                            colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                        glassEnabled && !isDark ->
                            colorScheme.surfaceContainerLowest.copy(alpha = 0.95f)
                        isDark -> colorScheme.surfaceContainer
                        else -> colorScheme.surfaceContainerLowest
                    }
                }
            }

    val topRimHighlight =
        borderColor
            ?: when {
                glassEnabled && isDark -> Color.White.copy(alpha = if (isHighContrast) 0.28f else 0.22f)
                glassEnabled && !isDark -> colorScheme.primary.copy(alpha = 0.24f)
                isDark -> colorScheme.outlineVariant.copy(alpha = 0.36f)
                else -> colorScheme.outlineVariant.copy(alpha = 0.62f)
            }

    val midRimTint =
        when {
            glassEnabled && isDark -> colorScheme.primary.copy(alpha = 0.20f)
            glassEnabled && !isDark -> colorScheme.outlineVariant.copy(alpha = 0.56f)
            isDark -> colorScheme.outlineVariant.copy(alpha = 0.26f)
            else -> colorScheme.outlineVariant.copy(alpha = 0.48f)
        }

    val bottomRimShadow =
        borderColor?.copy(alpha = borderColor.alpha * 0.45f)
            ?: when {
                glassEnabled && isDark -> colorScheme.tertiary.copy(alpha = 0.14f)
                glassEnabled && !isDark -> colorScheme.outlineVariant.copy(alpha = 0.72f)
                isDark -> colorScheme.outlineVariant.copy(alpha = 0.24f)
                else -> colorScheme.outlineVariant.copy(alpha = 0.54f)
            }

    val sheenTopColor =
        if (glassEnabled) {
            if (isDark) Color.White.copy(alpha = if (tier == GlassTier.Overlay) 0.08f else 0.075f)
            else Color.White.copy(alpha = 0.65f)
        } else {
            Color.Transparent
        }

    val bottomDepthShade =
        if (glassEnabled) {
            if (isDark) Color.Black.copy(alpha = 0.14f)
            else colorScheme.primary.copy(alpha = 0.03f)
        } else {
            Color.Transparent
        }

    val tintAccentColor =
        if (glassEnabled && accentGlowAlpha > 0f) {
            colorScheme.primary.copy(
                alpha = (accentGlowAlpha * intensity * (if (isDark) 0.95f else 0.45f)).coerceIn(0f, 0.20f)
            )
        } else {
            Color.Transparent
        }

    val counterBloomColor =
        if (glassEnabled && accentGlowAlpha > 0f) {
            colorScheme.tertiary.copy(
                alpha = (accentGlowAlpha * 0.50f * intensity * (if (isDark) 0.90f else 0.35f)).coerceIn(0f, 0.12f)
            )
        } else {
            Color.Transparent
        }

    this.then(
        Modifier
            .clip(shape)
            .background(resolvedBase)
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val strokePx = borderWidth.toPx()
                val halfStroke = strokePx / 2f
                val corner = CornerRadius(radiusPx, radiusPx)

                val borderBrush =
                    Brush.linearGradient(
                        colors = listOf(topRimHighlight, midRimTint, bottomRimShadow),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                val verticalSheen =
                    if (glassEnabled) {
                        Brush.verticalGradient(
                            colors = listOf(sheenTopColor, Color.Transparent, bottomDepthShade),
                        )
                    } else null
                val zenithBloom =
                    if (glassEnabled && tintAccentColor.alpha > 0f && size.maxDimension > 0f) {
                        Brush.radialGradient(
                            colors = listOf(tintAccentColor, Color.Transparent),
                            center = Offset(size.width * 0.14f, size.height * 0.08f),
                            radius = size.maxDimension * 0.85f,
                        )
                    } else null
                val counterBloom =
                    if (glassEnabled && counterBloomColor.alpha > 0f && size.maxDimension > 0f) {
                        Brush.radialGradient(
                            colors = listOf(counterBloomColor, Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.94f),
                            radius = size.maxDimension * 0.68f,
                        )
                    } else null

                onDrawWithContent {
                    if (verticalSheen != null) drawRect(brush = verticalSheen)
                    if (zenithBloom != null) drawRect(brush = zenithBloom)
                    if (counterBloom != null) drawRect(brush = counterBloom)
                    drawContent()
                    if (strokePx > 0f) {
                        drawRoundRect(
                            brush = borderBrush,
                            topLeft = Offset(halfStroke, halfStroke),
                            size = size.copy(
                                width = (size.width - strokePx).coerceAtLeast(0f),
                                height = (size.height - strokePx).coerceAtLeast(0f),
                            ),
                            cornerRadius = corner,
                            style = Stroke(width = strokePx),
                        )
                    }
                }
            }
    )
}

fun Modifier.cinematicGlassChip(
    cornerRadius: Dp = 14.dp,
    selected: Boolean = false,
): Modifier = composed {
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val glassEnabled = LocalGlassEffects.current
    val colorScheme = MaterialTheme.colorScheme
    val baseBg =
        when {
            selected && glassEnabled -> colorScheme.primaryContainer.copy(alpha = if (isDark) 0.94f else 0.98f)
            selected -> colorScheme.primaryContainer
            glassEnabled && isDark -> colorScheme.surfaceContainerHigh.copy(alpha = 0.86f)
            glassEnabled && !isDark -> colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
            isDark -> colorScheme.surfaceContainerHigh
            else -> colorScheme.surfaceContainerLow
        }
    val borderTint =
        if (selected) colorScheme.primary.copy(alpha = if (isDark) 0.72f else 0.55f) else null
    cinematicGlass(
        cornerRadius = cornerRadius,
        backgroundColor = baseBg,
        borderColor = borderTint,
        borderWidth = if (selected) 1.2.dp else 0.8.dp,
        accentGlowAlpha = if (selected) 0.14f else 0.05f,
        tier = GlassTier.Chip,
    )
}
