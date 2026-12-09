package com.junkfood.seal.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import android.os.Build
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
import com.junkfood.seal.ui.common.LocalCinemaThemePreset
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
            primaryContainer = Color(0xFF2C2C2C),
            onPrimaryContainer = Color(0xFFF1F1F1),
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
            primaryContainer = Color(0xFFE6E6E6),
            onPrimaryContainer = Color(0xFF0F0F0F),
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

internal object CinemaThemePresetId {
    const val ADAPTIVE = 0
    const val MIDNIGHT_CINEMA = 1
    const val EMERALD_FROST = 2
    const val CRIMSON_STUDIO = 3
    const val AMETHYST_AURORA = 4
    const val SUNSET_AMBER = 5
    const val OCEANIC_ABYSS = 6
}

internal fun buildCinematicColorScheme(
    presetIndex: Int,
    isDarkTheme: Boolean,
    isHighContrast: Boolean = false,
): ColorScheme? {
    return when (presetIndex) {
        CinemaThemePresetId.MIDNIGHT_CINEMA ->
            if (isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFF93C5FD),
                    onPrimary = Color(0xFF0A1D3B),
                    primaryContainer = Color(0xFF1D3B6E),
                    onPrimaryContainer = Color(0xFFDCEBFF),
                    secondary = Color(0xFFA5B4FC),
                    onSecondary = Color(0xFF141840),
                    secondaryContainer = Color(0xFF282E5E),
                    onSecondaryContainer = Color(0xFFE4E7FF),
                    tertiary = Color(0xFF67E8F9),
                    onTertiary = Color(0xFF06252B),
                    tertiaryContainer = Color(0xFF14424D),
                    onTertiaryContainer = Color(0xFFCFFAFE),
                    background = if (isHighContrast) Color.Black else Color(0xFF080B14),
                    onBackground = Color(0xFFECEFF8),
                    surface = if (isHighContrast) Color.Black else Color(0xFF080B14),
                    onSurface = Color(0xFFECEFF8),
                    surfaceVariant = Color(0xFF1C2336),
                    onSurfaceVariant = Color(0xFFA6B1CC),
                    surfaceTint = Color(0xFF93C5FD),
                    outline = Color(0xFF4C5978),
                    outlineVariant = Color(0xFF242D45),
                    surfaceContainerLowest = if (isHighContrast) Color.Black else Color(0xFF060810),
                    surfaceContainerLow = Color(0xFF0E1322),
                    surfaceContainer = Color(0xFF141B2E),
                    surfaceContainerHigh = Color(0xFF1C253D),
                    surfaceContainerHighest = Color(0xFF25304D),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF1E50B5),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFDCE7FF),
                    onPrimaryContainer = Color(0xFF08204F),
                    secondary = Color(0xFF47558E),
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFE3E7FF),
                    onSecondaryContainer = Color(0xFF111C4A),
                    tertiary = Color(0xFF00677A),
                    onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFCCF2FA),
                    onTertiaryContainer = Color(0xFF00242C),
                    background = if (isHighContrast) Color.White else Color(0xFFF6F8FD),
                    onBackground = Color(0xFF0F1629),
                    surface = if (isHighContrast) Color.White else Color(0xFFF6F8FD),
                    onSurface = Color(0xFF0F1629),
                    surfaceVariant = Color(0xFFE4E9F5),
                    onSurfaceVariant = Color(0xFF49546E),
                    outline = Color(0xFF7B87A3),
                    outlineVariant = Color(0xFFD0D8EA),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFF0F4FC),
                    surfaceContainer = Color(0xFFE9EEF9),
                    surfaceContainerHigh = Color(0xFFE0E7F5),
                    surfaceContainerHighest = Color(0xFFD6E0F2),
                )
            }

        CinemaThemePresetId.EMERALD_FROST ->
            if (isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFF6EE7B7),
                    onPrimary = Color(0xFF04291E),
                    primaryContainer = Color(0xFF114B39),
                    onPrimaryContainer = Color(0xFFD1FAE5),
                    secondary = Color(0xFF5EEAD4),
                    onSecondary = Color(0xFF052825),
                    secondaryContainer = Color(0xFF134843),
                    onSecondaryContainer = Color(0xFFCCFBF1),
                    tertiary = Color(0xFF7DD3FC),
                    onTertiary = Color(0xFF072333),
                    tertiaryContainer = Color(0xFF153E57),
                    onTertiaryContainer = Color(0xFFE0F2FE),
                    background = if (isHighContrast) Color.Black else Color(0xFF07110E),
                    onBackground = Color(0xFFE9F5F0),
                    surface = if (isHighContrast) Color.Black else Color(0xFF07110E),
                    onSurface = Color(0xFFE9F5F0),
                    surfaceVariant = Color(0xFF182A24),
                    onSurfaceVariant = Color(0xFF9EBDB3),
                    surfaceTint = Color(0xFF6EE7B7),
                    outline = Color(0xFF47695E),
                    outlineVariant = Color(0xFF213830),
                    surfaceContainerLowest = if (isHighContrast) Color.Black else Color(0xFF050D0B),
                    surfaceContainerLow = Color(0xFF0C1A16),
                    surfaceContainer = Color(0xFF12231E),
                    surfaceContainerHigh = Color(0xFF1A2F29),
                    surfaceContainerHighest = Color(0xFF223C34),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF0E7454),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFCFF9E8),
                    onPrimaryContainer = Color(0xFF032A1D),
                    secondary = Color(0xFF0F766E),
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFCEF6F1),
                    onSecondaryContainer = Color(0xFF042A27),
                    tertiary = Color(0xFF0369A1),
                    onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFD9F0FF),
                    onTertiaryContainer = Color(0xFF04263B),
                    background = if (isHighContrast) Color.White else Color(0xFFF4FBF8),
                    onBackground = Color(0xFF0B1F18),
                    surface = if (isHighContrast) Color.White else Color(0xFFF4FBF8),
                    onSurface = Color(0xFF0B1F18),
                    surfaceVariant = Color(0xFFE0F0EA),
                    onSurfaceVariant = Color(0xFF435E54),
                    outline = Color(0xFF729186),
                    outlineVariant = Color(0xFFC8E0D6),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFEDF8F3),
                    surfaceContainer = Color(0xFFE4F3EC),
                    surfaceContainerHigh = Color(0xFFDBEBE4),
                    surfaceContainerHighest = Color(0xFFD0E4DC),
                )
            }

        CinemaThemePresetId.CRIMSON_STUDIO ->
            if (isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFFFF8A9B),
                    onPrimary = Color(0xFF3E0511),
                    primaryContainer = Color(0xFF631426),
                    onPrimaryContainer = Color(0xFFFFDCE0),
                    secondary = Color(0xFFFDBA74),
                    onSecondary = Color(0xFF381A04),
                    secondaryContainer = Color(0xFF572D0E),
                    onSecondaryContainer = Color(0xFFFFEDD5),
                    tertiary = Color(0xFFFCA5A5),
                    onTertiary = Color(0xFF3A0909),
                    tertiaryContainer = Color(0xFF5C1919),
                    onTertiaryContainer = Color(0xFFFEE2E2),
                    background = if (isHighContrast) Color.Black else Color(0xFF13090C),
                    onBackground = Color(0xFFF7ECEE),
                    surface = if (isHighContrast) Color.Black else Color(0xFF13090C),
                    onSurface = Color(0xFFF7ECEE),
                    surfaceVariant = Color(0xFF2D191F),
                    onSurfaceVariant = Color(0xFFC9A6AF),
                    surfaceTint = Color(0xFFFF8A9B),
                    outline = Color(0xFF6B4751),
                    outlineVariant = Color(0xFF3D2129),
                    surfaceContainerLowest = if (isHighContrast) Color.Black else Color(0xFF0E0608),
                    surfaceContainerLow = Color(0xFF1B0E12),
                    surfaceContainer = Color(0xFF231318),
                    surfaceContainerHigh = Color(0xFF2D1A20),
                    surfaceContainerHighest = Color(0xFF382229),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFFBE183C),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFFFDCE2),
                    onPrimaryContainer = Color(0xFF420414),
                    secondary = Color(0xFFB45309),
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFFFE8CC),
                    onSecondaryContainer = Color(0xFF3B1902),
                    tertiary = Color(0xFF9F1239),
                    onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFFFE1E8),
                    onTertiaryContainer = Color(0xFF3B0615),
                    background = if (isHighContrast) Color.White else Color(0xFFFFF7F8),
                    onBackground = Color(0xFF260F15),
                    surface = if (isHighContrast) Color.White else Color(0xFFFFF7F8),
                    onSurface = Color(0xFF260F15),
                    surfaceVariant = Color(0xFFF7E4E8),
                    onSurfaceVariant = Color(0xFF6B4851),
                    outline = Color(0xFF9C7680),
                    outlineVariant = Color(0xFFE8CCD2),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFFFEFF2),
                    surfaceContainer = Color(0xFFFCE6EB),
                    surfaceContainerHigh = Color(0xFFF7DCE2),
                    surfaceContainerHighest = Color(0xFFF1D1D8),
                )
            }

        CinemaThemePresetId.AMETHYST_AURORA ->
            if (isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFFC4B5FD),
                    onPrimary = Color(0xFF24114E),
                    primaryContainer = Color(0xFF3F237D),
                    onPrimaryContainer = Color(0xFFEDE9FE),
                    secondary = Color(0xFFF0ABFC),
                    onSecondary = Color(0xFF3A0F42),
                    secondaryContainer = Color(0xFF5A1D66),
                    onSecondaryContainer = Color(0xFFFAE8FF),
                    tertiary = Color(0xFF67E8F9),
                    onTertiary = Color(0xFF06252B),
                    tertiaryContainer = Color(0xFF15454E),
                    onTertiaryContainer = Color(0xFFCFFAFE),
                    background = if (isHighContrast) Color.Black else Color(0xFF0D0816),
                    onBackground = Color(0xFFF2EEFC),
                    surface = if (isHighContrast) Color.Black else Color(0xFF0D0816),
                    onSurface = Color(0xFFF2EEFC),
                    surfaceVariant = Color(0xFF221A36),
                    onSurfaceVariant = Color(0xFFB7ACD4),
                    surfaceTint = Color(0xFFC4B5FD),
                    outline = Color(0xFF5A4E7A),
                    outlineVariant = Color(0xFF2E2447),
                    surfaceContainerLowest = if (isHighContrast) Color.Black else Color(0xFF090510),
                    surfaceContainerLow = Color(0xFF140D22),
                    surfaceContainer = Color(0xFF1B132C),
                    surfaceContainerHigh = Color(0xFF241A38),
                    surfaceContainerHighest = Color(0xFF2E2246),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF6D28D9),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFEDE6FF),
                    onPrimaryContainer = Color(0xFF240954),
                    secondary = Color(0xFF9333EA),
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFF5E6FF),
                    onSecondaryContainer = Color(0xFF360859),
                    tertiary = Color(0xFF0E7490),
                    onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFD5F6FC),
                    onTertiaryContainer = Color(0xFF042730),
                    background = if (isHighContrast) Color.White else Color(0xFFFAF8FF),
                    onBackground = Color(0xFF18102B),
                    surface = if (isHighContrast) Color.White else Color(0xFFFAF8FF),
                    onSurface = Color(0xFF18102B),
                    surfaceVariant = Color(0xFFECE6F8),
                    onSurfaceVariant = Color(0xFF54496E),
                    outline = Color(0xFF8377A1),
                    outlineVariant = Color(0xFFD7CEEC),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFF5F1FE),
                    surfaceContainer = Color(0xFFEEE8FC),
                    surfaceContainerHigh = Color(0xFFE6DFF9),
                    surfaceContainerHighest = Color(0xFFDDD5F5),
                )
            }

        CinemaThemePresetId.SUNSET_AMBER ->
            if (isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFFFCD34D),
                    onPrimary = Color(0xFF332100),
                    primaryContainer = Color(0xFF5A3B06),
                    onPrimaryContainer = Color(0xFFFEF3C7),
                    secondary = Color(0xFFFB923C),
                    onSecondary = Color(0xFF3B1502),
                    secondaryContainer = Color(0xFF5C260B),
                    onSecondaryContainer = Color(0xFFFFEDD5),
                    tertiary = Color(0xFFFDA4AF),
                    onTertiary = Color(0xFF3F0B16),
                    tertiaryContainer = Color(0xFF611929),
                    onTertiaryContainer = Color(0xFFFFE4E6),
                    background = if (isHighContrast) Color.Black else Color(0xFF120D08),
                    onBackground = Color(0xFFF6EFE7),
                    surface = if (isHighContrast) Color.Black else Color(0xFF120D08),
                    onSurface = Color(0xFFF6EFE7),
                    surfaceVariant = Color(0xFF2B2016),
                    onSurfaceVariant = Color(0xFFCBBBA8),
                    surfaceTint = Color(0xFFFCD34D),
                    outline = Color(0xFF6E5B47),
                    outlineVariant = Color(0xFF3C2D1F),
                    surfaceContainerLowest = if (isHighContrast) Color.Black else Color(0xFF0C0805),
                    surfaceContainerLow = Color(0xFF1A130C),
                    surfaceContainer = Color(0xFF221910),
                    surfaceContainerHigh = Color(0xFF2C2116),
                    surfaceContainerHighest = Color(0xFF382A1C),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFFB45309),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFFEF0C7),
                    onPrimaryContainer = Color(0xFF3B1902),
                    secondary = Color(0xFFC2410C),
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFFFE6D5),
                    onSecondaryContainer = Color(0xFF3D1303),
                    tertiary = Color(0xFFBE123C),
                    onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFFFE0E6),
                    onTertiaryContainer = Color(0xFF3F0614),
                    background = if (isHighContrast) Color.White else Color(0xFFFFFBF5),
                    onBackground = Color(0xFF24190E),
                    surface = if (isHighContrast) Color.White else Color(0xFFFFFBF5),
                    onSurface = Color(0xFF24190E),
                    surfaceVariant = Color(0xFFF5EBDC),
                    onSurfaceVariant = Color(0xFF695642),
                    outline = Color(0xFF9C856D),
                    outlineVariant = Color(0xFFE7D6C1),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFFFF5E8),
                    surfaceContainer = Color(0xFFFBEDE0),
                    surfaceContainerHigh = Color(0xFFF6E4D2),
                    surfaceContainerHighest = Color(0xFFEFDAC4),
                )
            }

        CinemaThemePresetId.OCEANIC_ABYSS ->
            if (isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFF38BDF8),
                    onPrimary = Color(0xFF032336),
                    primaryContainer = Color(0xFF0C4161),
                    onPrimaryContainer = Color(0xFFE0F2FE),
                    secondary = Color(0xFF2DD4BF),
                    onSecondary = Color(0xFF042925),
                    secondaryContainer = Color(0xFF104944),
                    onSecondaryContainer = Color(0xFFCCFBF1),
                    tertiary = Color(0xFF818CF8),
                    onTertiary = Color(0xFF131647),
                    tertiaryContainer = Color(0xFF282D70),
                    onTertiaryContainer = Color(0xFFE0E7FF),
                    background = if (isHighContrast) Color.Black else Color(0xFF060E14),
                    onBackground = Color(0xFFE8F4FA),
                    surface = if (isHighContrast) Color.Black else Color(0xFF060E14),
                    onSurface = Color(0xFFE8F4FA),
                    surfaceVariant = Color(0xFF142633),
                    onSurfaceVariant = Color(0xFF9AB8C9),
                    surfaceTint = Color(0xFF38BDF8),
                    outline = Color(0xFF426275),
                    outlineVariant = Color(0xFF1D3445),
                    surfaceContainerLowest = if (isHighContrast) Color.Black else Color(0xFF04090D),
                    surfaceContainerLow = Color(0xFF0B1721),
                    surfaceContainer = Color(0xFF10202D),
                    surfaceContainerHigh = Color(0xFF162B3C),
                    surfaceContainerHighest = Color(0xFF1E374C),
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF0284C7),
                    onPrimary = Color.White,
                    primaryContainer = Color(0xFFD6F1FE),
                    onPrimaryContainer = Color(0xFF042438),
                    secondary = Color(0xFF0D9488),
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xFFCCF5F0),
                    onSecondaryContainer = Color(0xFF032925),
                    tertiary = Color(0xFF4F46E5),
                    onTertiary = Color.White,
                    tertiaryContainer = Color(0xFFE2E4FF),
                    onTertiaryContainer = Color(0xFF12104A),
                    background = if (isHighContrast) Color.White else Color(0xFFF4FAFE),
                    onBackground = Color(0xFF0C1D29),
                    surface = if (isHighContrast) Color.White else Color(0xFFF4FAFE),
                    onSurface = Color(0xFF0C1D29),
                    surfaceVariant = Color(0xFFE0EFF8),
                    onSurfaceVariant = Color(0xFF425D6E),
                    outline = Color(0xFF7392A6),
                    outlineVariant = Color(0xFFC7DFEE),
                    surfaceContainerLowest = Color.White,
                    surfaceContainerLow = Color(0xFFECF6FC),
                    surfaceContainer = Color(0xFFE2F1FA),
                    surfaceContainerHigh = Color(0xFFD8EAF6),
                    surfaceContainerHighest = Color(0xFFCCE3F2),
                )
            }

        else -> null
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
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
    val cinemaPreset = LocalCinemaThemePreset.current
    val customCinemaScheme =
        if (!effectiveYouTubeTheme && !LocalDynamicColorSwitch.current && cinemaPreset > 0) {
            buildCinematicColorScheme(
                presetIndex = cinemaPreset,
                isDarkTheme = darkTheme,
                isHighContrast = isHighContrastModeEnabled,
            )
        } else {
            null
        }

    val tonalPalettes = LocalTonalPalettes.current

    val colorScheme =
        when {
            effectiveYouTubeTheme ->
                buildYouTubeColorScheme(
                    isDarkTheme = darkTheme,
                    isHighContrast = isHighContrastModeEnabled,
                )
            customCinemaScheme != null ->
                customCinemaScheme.run {
                    if (isHighContrastModeEnabled && darkTheme) {
                        copy(
                            background = Color.Black,
                            surface = Color.Black,
                            surfaceContainerLowest = Color.Black,
                            surfaceContainerLow = Color(0xFF0A0D14),
                            surfaceContainer = Color(0xFF121620),
                            surfaceContainerHigh = Color(0xFF1A202D),
                            surfaceContainerHighest = Color(0xFF242B3B),
                            inverseSurface = onSurface,
                            inverseOnSurface = Color(0xFF0A0D14),
                        )
                    } else if (darkTheme) {
                        copy(
                            inverseSurface = onSurface,
                            inverseOnSurface = surfaceContainerLow,
                            inversePrimary = primaryContainer,
                        )
                    } else {
                        copy(
                            inverseSurface = Color(0xFF1A202C),
                            inverseOnSurface = Color(0xFFF8FAFC),
                            inversePrimary = primaryContainer,
                        )
                    }
                }
            else ->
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
                isCinemaPreset = customCinemaScheme != null,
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
