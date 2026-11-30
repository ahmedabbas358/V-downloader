package com.junkfood.seal.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDirection
import com.google.android.material.color.MaterialColors
import com.junkfood.seal.ui.common.LocalDynamicColorSwitch
import com.junkfood.seal.ui.common.LocalFixedColorRoles
import com.junkfood.seal.ui.common.LocalPaletteStyleIndex
import com.junkfood.seal.ui.common.LocalYouTubeTheme
import com.junkfood.seal.util.STYLE_MONOCHROME
import com.kyant.monet.LocalTonalPalettes
import com.kyant.monet.dynamicColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

fun Color.applyOpacity(enabled: Boolean): Color {
    return if (enabled) this else this.copy(alpha = 0.62f)
}

@Composable
@ReadOnlyComposable
fun Color.harmonizeWith(other: Color) =
    Color(MaterialColors.harmonize(this.toArgb(), other.toArgb()))

@Composable
@ReadOnlyComposable
fun Color.harmonizeWithPrimary(): Color =
    this.harmonizeWith(other = MaterialTheme.colorScheme.primary)

internal fun buildYouTubeColorScheme(
    isDarkTheme: Boolean,
    isHighContrast: Boolean = false,
): ColorScheme {
    return if (isDarkTheme) {
        val bg = if (isHighContrast) Color.Black else Color(0xFF0F0F0F)
        val lowest = if (isHighContrast) Color(0xFF050505) else Color(0xFF0F0F0F)
        val low = if (isHighContrast) Color(0xFF111111) else Color(0xFF181818)
        val container = if (isHighContrast) Color(0xFF1A1A1A) else Color(0xFF212121)
        val high = if (isHighContrast) Color(0xFF222222) else Color(0xFF272727)
        val highest = if (isHighContrast) Color(0xFF2C2C2C) else Color(0xFF333333)
        darkColorScheme(
            primary = Color(0xFFF1F1F1),
            onPrimary = Color(0xFF0F0F0F),
            primaryContainer = Color(0xFFF1F1F1),
            onPrimaryContainer = Color(0xFF0F0F0F),
            secondary = Color(0xFFAAAAAA),
            onSecondary = Color(0xFF0F0F0F),
            secondaryContainer = Color(0xFF272727),
            onSecondaryContainer = Color(0xFFF1F1F1),
            tertiary = Color(0xFFFF4E45),
            onTertiary = Color(0xFF0F0F0F),
            tertiaryContainer = Color(0xFF3A1A19),
            onTertiaryContainer = Color(0xFFFFB4AB),
            background = bg,
            onBackground = Color(0xFFF1F1F1),
            surface = bg,
            onSurface = Color(0xFFF1F1F1),
            surfaceVariant = high,
            onSurfaceVariant = Color(0xFFAAAAAA),
            surfaceTint = Color.Transparent,
            inverseSurface = Color(0xFFF1F1F1),
            inverseOnSurface = Color(0xFF0F0F0F),
            inversePrimary = Color(0xFF0F0F0F),
            outline = Color(0xFF717171),
            outlineVariant = Color(0xFF2C2C2C),
            surfaceDim = Color(0xFF090909),
            surfaceBright = high,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = container,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest,
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF0F0F0F),
            onPrimary = Color.White,
            primaryContainer = Color(0xFF0F0F0F),
            onPrimaryContainer = Color.White,
            secondary = Color(0xFF525252),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE8E8E8),
            onSecondaryContainer = Color(0xFF0F0F0F),
            tertiary = Color(0xFFCC0000),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFCE8E6),
            onTertiaryContainer = Color(0xFF8C0000),
            background = Color.White,
            onBackground = Color(0xFF0F0F0F),
            surface = Color.White,
            onSurface = Color(0xFF0F0F0F),
            surfaceVariant = Color(0xFFF2F2F2),
            onSurfaceVariant = Color(0xFF606060),
            surfaceTint = Color.Transparent,
            inverseSurface = Color(0xFF212121),
            inverseOnSurface = Color(0xFFF1F1F1),
            inversePrimary = Color.White,
            outline = Color(0xFF8E8E8E),
            outlineVariant = Color(0xFFE5E5E5),
            surfaceDim = Color(0xFFF0F0F0),
            surfaceBright = Color.White,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF9F9F9),
            surfaceContainer = Color(0xFFF2F2F2),
            surfaceContainerHigh = Color(0xFFEAEAEA),
            surfaceContainerHighest = Color(0xFFE0E0E0),
        )
    }
}

@Composable
fun SealTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isHighContrastModeEnabled: Boolean = false,
    isYouTubeThemeEnabled: Boolean = LocalYouTubeTheme.current,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current

    SideEffect {
        if (!view.isInEditMode) {
            var ctx = view.context
            while (ctx is ContextWrapper && ctx !is Activity) {
                ctx = ctx.baseContext
            }
            (ctx as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    val isMonochromeSelected =
        LocalPaletteStyleIndex.current == STYLE_MONOCHROME && !LocalDynamicColorSwitch.current
    val effectiveYouTubeTheme = isYouTubeThemeEnabled || isMonochromeSelected

    val tonalPalettes = LocalTonalPalettes.current

    val colorScheme =
        if (effectiveYouTubeTheme) {
            buildYouTubeColorScheme(
                isDarkTheme = darkTheme,
                isHighContrast = isHighContrastModeEnabled,
            )
        } else {
            dynamicColorScheme(!darkTheme).run {
                if (isHighContrastModeEnabled && darkTheme) {
                    copy(
                        surface = Color.Black,
                        background = Color.Black,
                        surfaceContainerLowest = Color.Black,
                        surfaceContainerLow = Color(0xFF101010),
                        surfaceContainer = Color(0xFF161616),
                        surfaceContainerHigh = Color(0xFF202020),
                    )
                } else if (isHighContrastModeEnabled) {
                    copy(
                        surface = Color.White,
                        background = Color.White,
                        surfaceContainerLowest = Color.White,
                        surfaceContainerLow = Color(0xFFF8F8F8),
                        surfaceContainer = Color(0xFFF2F2F2),
                        surfaceContainerHigh = Color(0xFFE9E9E9),
                    )
                } else {
                    this
                }
            }
        }

    val textStyle =
        LocalTextStyle.current.copy(
            lineBreak = LineBreak.Paragraph,
            textDirection = TextDirection.Content,
        )

    CompositionLocalProvider(
        LocalFixedColorRoles provides
            FixedColorRoles.forTheme(
                colorScheme = colorScheme,
                palettes = tonalPalettes,
                isDarkTheme = darkTheme,
                isYouTubeTheme = effectiveYouTubeTheme,
            ),
        LocalTextStyle provides textStyle,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = Shapes,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides colorScheme.onBackground,
                content = content,
            )
        }
    }
}

@Composable
@Deprecated("Use SealTheme instead", replaceWith = ReplaceWith("SealTheme(content)"))
fun PreviewThemeLight(content: @Composable () -> Unit) {
    SealTheme(darkTheme = false, content = content)
}
