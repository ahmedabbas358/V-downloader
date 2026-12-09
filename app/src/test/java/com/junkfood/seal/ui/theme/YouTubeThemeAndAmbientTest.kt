package com.junkfood.seal.ui.theme

import androidx.compose.ui.graphics.Color
import io.material.hct.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeThemeAndAmbientTest {

    @Test
    fun buildYouTubeColorScheme_lightModeUsesPureWhiteSurfacesAndDarkInk() {
        val scheme = buildYouTubeColorScheme(isDarkTheme = false, isHighContrast = false)
        assertEquals(Color(0xFFFFFFFF), scheme.background)
        assertEquals(Color(0xFFFFFFFF), scheme.surface)
        assertEquals(Color(0xFF0F0F0F), scheme.onBackground)
        assertEquals(Color(0xFF0F0F0F), scheme.onSurface)
        assertEquals(Color(0xFFF2F2F2), scheme.surfaceContainer)
    }

    @Test
    fun buildYouTubeColorScheme_darkAndHighContrastUseCharcoalAndOledBlack() {
        val standardDark = buildYouTubeColorScheme(isDarkTheme = true, isHighContrast = false)
        assertEquals(Color(0xFF0F0F0F), standardDark.background)
        assertEquals(Color(0xFF0F0F0F), standardDark.surface)
        assertEquals(Color(0xFF212121), standardDark.surfaceContainer)
        assertEquals(Color(0xFFF1F1F1), standardDark.onBackground)

        val oledDark = buildYouTubeColorScheme(isDarkTheme = true, isHighContrast = true)
        assertEquals(Color(0xFF000000), oledDark.background)
        assertEquals(Color(0xFF000000), oledDark.surface)
        assertEquals(Color(0xFF1A1A1A), oledDark.surfaceContainer)
        assertEquals(Color(0xFFF1F1F1), oledDark.onBackground)
    }

    @Test
    fun extractDominantAmbientPairFromPixels_emptyAndNeutralFallbackSafely() {
        val fallback = 0xFF336699.toInt()
        assertEquals(
            fallback to fallback,
            AmbientColorExtractor.extractDominantAmbientPairFromPixels(
                pixels = intArrayOf(),
                isDarkTheme = true,
                fallbackColorArgb = fallback,
            ),
        )

        val greyPixels = IntArray(64) { 0xFF808080.toInt() }
        assertEquals(
            fallback to fallback,
            AmbientColorExtractor.extractDominantAmbientPairFromPixels(
                pixels = greyPixels,
                isDarkTheme = false,
                fallbackColorArgb = fallback,
            ),
        )
    }

    @Test
    fun extractDominantAmbientPairFromPixels_vibrantPixelsYieldThemeAppropriateHctGlow() {
        val redBluePixels = IntArray(100) { idx ->
            if (idx < 75) 0xFFFF2222.toInt() else 0xFF1E88E5.toInt()
        }
        val fallback = 0xFF444444.toInt()

        val (darkPrimary, darkSecondary) =
            AmbientColorExtractor.extractDominantAmbientPairFromPixels(
                pixels = redBluePixels,
                isDarkTheme = true,
                fallbackColorArgb = fallback,
            )
        assertNotEquals(fallback, darkPrimary)
        val darkHct = Hct.fromInt(darkPrimary)
        assertTrue("Dark ambient primary tone should stay rich & subdued", darkHct.tone in 35.0..65.0)
        assertTrue("Dark ambient chroma should be saturated", darkHct.chroma >= 30.0)
        assertNotEquals(darkPrimary, darkSecondary)

        val (lightPrimary, _) =
            AmbientColorExtractor.extractDominantAmbientPairFromPixels(
                pixels = redBluePixels,
                isDarkTheme = false,
                fallbackColorArgb = fallback,
            )
        val lightHct = Hct.fromInt(lightPrimary)
        assertTrue("Light ambient tone should be bright/airy", lightHct.tone >= 65.0)
    }

    @Test
    fun buildCinematicColorScheme_returnsCuratedSchemesAndRespectsOledContrast() {
        assertEquals(null, buildCinematicColorScheme(CinemaThemePresetId.ADAPTIVE, isDarkTheme = true))
        val midnight = buildCinematicColorScheme(CinemaThemePresetId.MIDNIGHT_CINEMA, isDarkTheme = true)
        assertTrue(midnight != null)
        val oledCrimson =
            buildCinematicColorScheme(
                CinemaThemePresetId.CRIMSON_STUDIO,
                isDarkTheme = true,
                isHighContrast = true,
            )
        assertEquals(Color.Black, oledCrimson?.background)
        val lightAurora =
            buildCinematicColorScheme(CinemaThemePresetId.AMETHYST_AURORA, isDarkTheme = false)
        assertNotEquals(Color.Black, lightAurora?.background)
        val sunsetAmber =
            buildCinematicColorScheme(CinemaThemePresetId.SUNSET_AMBER, isDarkTheme = true)
        assertTrue(sunsetAmber != null)
        val oceanicAbyss =
            buildCinematicColorScheme(
                CinemaThemePresetId.OCEANIC_ABYSS,
                isDarkTheme = true,
                isHighContrast = true,
            )
        assertEquals(Color.Black, oceanicAbyss?.background)
    }

    @Test
    fun normalizeBackdropGlowArgb_preventsDarkPastelHazeAndPreservesLightAiriness() {
        // Material 3 dark pastel primary (~#A8C7FA, high tone ~80) must remap down to cinema velvet (tone ~34)
        val darkMapped =
            normalizeBackdropGlowArgb(
                rawArgb = 0xFFA8C7FA.toInt(),
                isDarkTheme = true,
                fallbackDarkArgb = 0xFF1D438A.toInt(),
                fallbackLightArgb = 0xFF8AA8FF.toInt(),
            )
        val darkHct = Hct.fromInt(darkMapped)
        assertTrue("Dark backdrop aura tone must stay rich & non-hazy", darkHct.tone in 28.0..42.0)
        assertTrue("Dark backdrop chroma must stay vibrant", darkHct.chroma >= 36.0)

        // Achromatic YouTube Dark falls back to deep neutral velvet anchor instead of flat white/grey
        val neutralDark =
            normalizeBackdropGlowArgb(
                rawArgb = 0xFFEEEEEE.toInt(),
                isDarkTheme = true,
                fallbackDarkArgb = 0xFF1D438A.toInt(),
                fallbackLightArgb = 0xFF8AA8FF.toInt(),
            )
        assertEquals(0xFF1D438A.toInt(), neutralDark)

        // Light mode chromatic tone stays soft and airy
        val lightMapped =
            normalizeBackdropGlowArgb(
                rawArgb = 0xFF0284C7.toInt(),
                isDarkTheme = false,
                fallbackDarkArgb = 0xFF1D438A.toInt(),
                fallbackLightArgb = 0xFF8AA8FF.toInt(),
            )
        assertTrue("Light backdrop aura tone must stay soft & bright", Hct.fromInt(lightMapped).tone >= 68.0)
    }
}
