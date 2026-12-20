import 'package:flutter/material.dart';

class CinemaThemePresetId {
  CinemaThemePresetId._();

  static const int adaptive = 0;
  static const int midnightCinema = 1;
  static const int emeraldFrost = 2;
  static const int crimsonStudio = 3;
  static const int amethystAurora = 4;
  static const int sunsetAmber = 5;
  static const int oceanicAbyss = 6;
}

class CinemaThemeBuilder {
  CinemaThemeBuilder._();

  static const List<Color> seedPalette = [
    Color(0xFF3E6598), // Indigo/Slate Blue
    Color(0xFF5D5E9E), // Periwinkle
    Color(0xFF884E95), // Plum
    Color(0xFFA0486F), // Berry
    Color(0xFFA05136), // Terracotta
    Color(0xFF7D6529), // Amber
    Color(0xFF477234), // Moss
    Color(0xFF28765C), // Teal
    Color(0xFF2A7383), // Cyan
    Color(0xFF41689B), // Ocean
  ];

  static ColorScheme buildColorScheme({
    required Brightness brightness,
    required int cinemaPreset,
    required bool isYouTubeTheme,
    required bool isHighContrast,
    required Color seedColor,
  }) {
    final isDark = brightness == Brightness.dark;
    if (isYouTubeTheme) {
      return _youtubeScheme(isDark: isDark, isHighContrast: isHighContrast);
    }
    if (cinemaPreset > 0) {
      final presetScheme = _cinemaPresetScheme(
        presetIndex: cinemaPreset,
        isDark: isDark,
        isHighContrast: isHighContrast,
      );
      if (presetScheme != null) return presetScheme;
    }
    final base = ColorScheme.fromSeed(
      seedColor: seedColor,
      brightness: brightness,
    );
    if (isHighContrast && isDark) {
      return base.copyWith(
        surface: Colors.black,
        surfaceContainerLowest: Colors.black,
        surfaceContainerLow: const Color(0xFF0A0A0A),
        surfaceContainer: const Color(0xFF141414),
        surfaceContainerHigh: const Color(0xFF1E1E1E),
        surfaceContainerHighest: const Color(0xFF282828),
      );
    }
    if (isHighContrast && !isDark) {
      return base.copyWith(
        surface: Colors.white,
        surfaceContainerLowest: Colors.white,
        surfaceContainerLow: const Color(0xFFF8F8F8),
        surfaceContainer: const Color(0xFFF1F1F1),
        surfaceContainerHigh: const Color(0xFFE9E9E9),
      );
    }
    return base;
  }

  static ThemeData buildThemeData({
    required Brightness brightness,
    required int cinemaPreset,
    required bool isYouTubeTheme,
    required bool isHighContrast,
    required Color seedColor,
  }) {
    final scheme = buildColorScheme(
      brightness: brightness,
      cinemaPreset: cinemaPreset,
      isYouTubeTheme: isYouTubeTheme,
      isHighContrast: isHighContrast,
      seedColor: seedColor,
    );
    return ThemeData(
      useMaterial3: true,
      brightness: brightness,
      colorScheme: scheme,
      scaffoldBackgroundColor: scheme.surface,
      appBarTheme: const AppBarTheme(
        backgroundColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: false,
      ),
      cardTheme: CardThemeData(
        color: scheme.surfaceContainerLow.withValues(alpha: 0.72),
        elevation: 0,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: scheme.surfaceContainerHigh,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
      ),
      bottomSheetTheme: BottomSheetThemeData(
        backgroundColor: scheme.surfaceContainerLow,
        shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(28)),
        ),
      ),
    );
  }

  static ColorScheme _youtubeScheme({
    required bool isDark,
    required bool isHighContrast,
  }) {
    if (isDark) {
      final bg = isHighContrast ? Colors.black : const Color(0xFF0F0F0F);
      return ColorScheme.dark(
        primary: const Color(0xFFF1F1F1),
        onPrimary: const Color(0xFF0F0F0F),
        primaryContainer: const Color(0xFF2C2C2C),
        onPrimaryContainer: const Color(0xFFF1F1F1),
        secondary: const Color(0xFFAAAAAA),
        onSecondary: const Color(0xFF0F0F0F),
        secondaryContainer: const Color(0xFF272727),
        onSecondaryContainer: const Color(0xFFF1F1F1),
        tertiary: const Color(0xFFFF4E45),
        onTertiary: const Color(0xFF0F0F0F),
        tertiaryContainer: const Color(0xFF3A1A19),
        onTertiaryContainer: const Color(0xFFFFB4AB),
        surface: bg,
        onSurface: const Color(0xFFF1F1F1),
        onSurfaceVariant: const Color(0xFFAAAAAA),
        outline: const Color(0xFF717171),
        outlineVariant: const Color(0xFF2C2C2C),
        surfaceContainerLowest: isHighContrast ? const Color(0xFF050505) : const Color(0xFF0F0F0F),
        surfaceContainerLow: isHighContrast ? const Color(0xFF111111) : const Color(0xFF181818),
        surfaceContainer: isHighContrast ? const Color(0xFF1A1A1A) : const Color(0xFF212121),
        surfaceContainerHigh: isHighContrast ? const Color(0xFF222222) : const Color(0xFF272727),
        surfaceContainerHighest: isHighContrast ? const Color(0xFF2C2C2C) : const Color(0xFF333333),
      );
    }
    return const ColorScheme.light(
      primary: Color(0xFF0F0F0F),
      onPrimary: Colors.white,
      primaryContainer: Color(0xFFE6E6E6),
      onPrimaryContainer: Color(0xFF0F0F0F),
      secondary: Color(0xFF525252),
      onSecondary: Colors.white,
      secondaryContainer: Color(0xFFE8E8E8),
      onSecondaryContainer: Color(0xFF0F0F0F),
      tertiary: Color(0xFFCC0000),
      onTertiary: Colors.white,
      tertiaryContainer: Color(0xFFFCE8E6),
      onTertiaryContainer: Color(0xFF8C0000),
      surface: Colors.white,
      onSurface: Color(0xFF0F0F0F),
      onSurfaceVariant: Color(0xFF606060),
      outline: Color(0xFF8E8E8E),
      outlineVariant: Color(0xFFE5E5E5),
      surfaceContainerLowest: Colors.white,
      surfaceContainerLow: Color(0xFFF9F9F9),
      surfaceContainer: Color(0xFFF2F2F2),
      surfaceContainerHigh: Color(0xFFEAEAEA),
      surfaceContainerHighest: Color(0xFFE0E0E0),
    );
  }

  static ColorScheme? _cinemaPresetScheme({
    required int presetIndex,
    required bool isDark,
    required bool isHighContrast,
  }) {
    switch (presetIndex) {
      case CinemaThemePresetId.midnightCinema:
        return isDark
            ? ColorScheme.dark(
                primary: const Color(0xFF93C5FD),
                onPrimary: const Color(0xFF0A1D3B),
                primaryContainer: const Color(0xFF1D3B6E),
                onPrimaryContainer: const Color(0xFFDCEBFF),
                secondary: const Color(0xFFA5B4FC),
                onSecondary: const Color(0xFF141840),
                secondaryContainer: const Color(0xFF282E5E),
                onSecondaryContainer: const Color(0xFFE4E7FF),
                tertiary: const Color(0xFF67E8F9),
                onTertiary: const Color(0xFF06252B),
                tertiaryContainer: const Color(0xFF14424D),
                onTertiaryContainer: const Color(0xFFCFFAFE),
                surface: isHighContrast ? Colors.black : const Color(0xFF080B14),
                onSurface: const Color(0xFFECEFF8),
                onSurfaceVariant: const Color(0xFFA6B1CC),
                outline: const Color(0xFF4C5978),
                outlineVariant: const Color(0xFF242D45),
                surfaceContainerLowest: isHighContrast ? Colors.black : const Color(0xFF060810),
                surfaceContainerLow: const Color(0xFF0E1322),
                surfaceContainer: const Color(0xFF141B2E),
                surfaceContainerHigh: const Color(0xFF1C253D),
                surfaceContainerHighest: const Color(0xFF25304D),
              )
            : ColorScheme.light(
                primary: const Color(0xFF1E50B5),
                onPrimary: Colors.white,
                primaryContainer: const Color(0xFFDCE7FF),
                onPrimaryContainer: const Color(0xFF08204F),
                secondary: const Color(0xFF47558E),
                onSecondary: Colors.white,
                secondaryContainer: const Color(0xFFE3E7FF),
                onSecondaryContainer: const Color(0xFF111C4A),
                tertiary: const Color(0xFF00677A),
                onTertiary: Colors.white,
                tertiaryContainer: const Color(0xFFCCF2FA),
                onTertiaryContainer: const Color(0xFF00242C),
                surface: isHighContrast ? Colors.white : const Color(0xFFF6F8FD),
                onSurface: const Color(0xFF0F1629),
                onSurfaceVariant: const Color(0xFF49546E),
                outline: const Color(0xFF7B87A3),
                outlineVariant: const Color(0xFFD0D8EA),
                surfaceContainerLowest: Colors.white,
                surfaceContainerLow: const Color(0xFFF0F4FC),
                surfaceContainer: const Color(0xFFE9EEF9),
                surfaceContainerHigh: const Color(0xFFE0E7F5),
                surfaceContainerHighest: const Color(0xFFD6E0F2),
              );

      case CinemaThemePresetId.emeraldFrost:
        return isDark
            ? ColorScheme.dark(
                primary: const Color(0xFF6EE7B7),
                onPrimary: const Color(0xFF04291E),
                primaryContainer: const Color(0xFF114B39),
                onPrimaryContainer: const Color(0xFFD1FAE5),
                secondary: const Color(0xFF5EEAD4),
                onSecondary: const Color(0xFF052825),
                secondaryContainer: const Color(0xFF134843),
                onSecondaryContainer: const Color(0xFFCCFBF1),
                tertiary: const Color(0xFF7DD3FC),
                onTertiary: const Color(0xFF072333),
                tertiaryContainer: const Color(0xFF153E57),
                onTertiaryContainer: const Color(0xFFE0F2FE),
                surface: isHighContrast ? Colors.black : const Color(0xFF07110E),
                onSurface: const Color(0xFFE9F5F0),
                onSurfaceVariant: const Color(0xFF9EBDB3),
                outline: const Color(0xFF47695E),
                outlineVariant: const Color(0xFF213830),
                surfaceContainerLowest: isHighContrast ? Colors.black : const Color(0xFF050D0B),
                surfaceContainerLow: const Color(0xFF0C1A16),
                surfaceContainer: const Color(0xFF12231E),
                surfaceContainerHigh: const Color(0xFF1A2F29),
                surfaceContainerHighest: const Color(0xFF223C34),
              )
            : ColorScheme.light(
                primary: const Color(0xFF0E7454),
                onPrimary: Colors.white,
                primaryContainer: const Color(0xFFCFF9E8),
                onPrimaryContainer: const Color(0xFF032A1D),
                secondary: const Color(0xFF0F766E),
                onSecondary: Colors.white,
                secondaryContainer: const Color(0xFFCEF6F1),
                onSecondaryContainer: const Color(0xFF042A27),
                tertiary: const Color(0xFF0369A1),
                onTertiary: Colors.white,
                tertiaryContainer: const Color(0xFFD9F0FF),
                onTertiaryContainer: const Color(0xFF04263B),
                surface: isHighContrast ? Colors.white : const Color(0xFFF4FBF8),
                onSurface: const Color(0xFF0B1F18),
                onSurfaceVariant: const Color(0xFF435E54),
                outline: const Color(0xFF729186),
                outlineVariant: const Color(0xFFC8E0D6),
                surfaceContainerLowest: Colors.white,
                surfaceContainerLow: const Color(0xFFEDF8F3),
                surfaceContainer: const Color(0xFFE4F3EC),
                surfaceContainerHigh: const Color(0xFFDBEBE4),
                surfaceContainerHighest: const Color(0xFFD0E4DC),
              );

      case CinemaThemePresetId.crimsonStudio:
        return isDark
            ? ColorScheme.dark(
                primary: const Color(0xFFFF8A9B),
                onPrimary: const Color(0xFF3E0511),
                primaryContainer: const Color(0xFF631426),
                onPrimaryContainer: const Color(0xFFFFDCE0),
                secondary: const Color(0xFFFDBA74),
                onSecondary: const Color(0xFF381A04),
                secondaryContainer: const Color(0xFF572D0E),
                onSecondaryContainer: const Color(0xFFFFEDD5),
                tertiary: const Color(0xFFFCA5A5),
                onTertiary: const Color(0xFF3A0909),
                tertiaryContainer: const Color(0xFF5C1919),
                onTertiaryContainer: const Color(0xFFFEE2E2),
                surface: isHighContrast ? Colors.black : const Color(0xFF13090C),
                onSurface: const Color(0xFFF7ECEE),
                onSurfaceVariant: const Color(0xFFC9A6AF),
                outline: const Color(0xFF6B4751),
                outlineVariant: const Color(0xFF3D2129),
                surfaceContainerLowest: isHighContrast ? Colors.black : const Color(0xFF0E0608),
                surfaceContainerLow: const Color(0xFF1B0E12),
                surfaceContainer: const Color(0xFF231318),
                surfaceContainerHigh: const Color(0xFF2D1A20),
                surfaceContainerHighest: const Color(0xFF382229),
              )
            : ColorScheme.light(
                primary: const Color(0xFFBE183C),
                onPrimary: Colors.white,
                primaryContainer: const Color(0xFFFFDCE2),
                onPrimaryContainer: const Color(0xFF420414),
                secondary: const Color(0xFFB45309),
                onSecondary: Colors.white,
                secondaryContainer: const Color(0xFFFFE8CC),
                onSecondaryContainer: const Color(0xFF3B1902),
                tertiary: const Color(0xFF9F1239),
                onTertiary: Colors.white,
                tertiaryContainer: const Color(0xFFFFE1E8),
                onTertiaryContainer: const Color(0xFF3B0615),
                surface: isHighContrast ? Colors.white : const Color(0xFFFFF7F8),
                onSurface: const Color(0xFF260F15),
                onSurfaceVariant: const Color(0xFF6B4851),
                outline: const Color(0xFF9C7680),
                outlineVariant: const Color(0xFFE8CCD2),
                surfaceContainerLowest: Colors.white,
                surfaceContainerLow: const Color(0xFFFFEFF2),
                surfaceContainer: const Color(0xFFFCE6EB),
                surfaceContainerHigh: const Color(0xFFF7DCE2),
                surfaceContainerHighest: const Color(0xFFF1D1D8),
              );

      case CinemaThemePresetId.amethystAurora:
        return isDark
            ? ColorScheme.dark(
                primary: const Color(0xFFC4B5FD),
                onPrimary: const Color(0xFF24114E),
                primaryContainer: const Color(0xFF3F237D),
                onPrimaryContainer: const Color(0xFFEDE9FE),
                secondary: const Color(0xFFF0ABFC),
                onSecondary: const Color(0xFF3A0F42),
                secondaryContainer: const Color(0xFF5A1D66),
                onSecondaryContainer: const Color(0xFFFAE8FF),
                tertiary: const Color(0xFF67E8F9),
                onTertiary: const Color(0xFF06252B),
                tertiaryContainer: const Color(0xFF15454E),
                onTertiaryContainer: const Color(0xFFCFFAFE),
                surface: isHighContrast ? Colors.black : const Color(0xFF0D0816),
                onSurface: const Color(0xFFF2EEFC),
                onSurfaceVariant: const Color(0xFFB7ACD4),
                outline: const Color(0xFF5A4E7A),
                outlineVariant: const Color(0xFF2E2447),
                surfaceContainerLowest: isHighContrast ? Colors.black : const Color(0xFF090510),
                surfaceContainerLow: const Color(0xFF140D22),
                surfaceContainer: const Color(0xFF1B132C),
                surfaceContainerHigh: const Color(0xFF241A38),
                surfaceContainerHighest: const Color(0xFF2E2246),
              )
            : ColorScheme.light(
                primary: const Color(0xFF6D28D9),
                onPrimary: Colors.white,
                primaryContainer: const Color(0xFFEDE6FF),
                onPrimaryContainer: const Color(0xFF240954),
                secondary: const Color(0xFF9333EA),
                onSecondary: Colors.white,
                secondaryContainer: const Color(0xFFF5E6FF),
                onSecondaryContainer: const Color(0xFF360859),
                tertiary: const Color(0xFF0E7490),
                onTertiary: Colors.white,
                tertiaryContainer: const Color(0xFFD5F6FC),
                onTertiaryContainer: const Color(0xFF042730),
                surface: isHighContrast ? Colors.white : const Color(0xFFFAF8FF),
                onSurface: const Color(0xFF18102B),
                onSurfaceVariant: const Color(0xFF54496E),
                outline: const Color(0xFF8377A1),
                outlineVariant: const Color(0xFFD7CEEC),
                surfaceContainerLowest: Colors.white,
                surfaceContainerLow: const Color(0xFFF5F1FE),
                surfaceContainer: const Color(0xFFEEE8FC),
                surfaceContainerHigh: const Color(0xFFE6DFF9),
                surfaceContainerHighest: const Color(0xFFDDD5F5),
              );

      case CinemaThemePresetId.sunsetAmber:
        return isDark
            ? ColorScheme.dark(
                primary: const Color(0xFFFCD34D),
                onPrimary: const Color(0xFF332100),
                primaryContainer: const Color(0xFF5A3B06),
                onPrimaryContainer: const Color(0xFFFEF3C7),
                secondary: const Color(0xFFFB923C),
                onSecondary: const Color(0xFF3B1502),
                secondaryContainer: const Color(0xFF5C260B),
                onSecondaryContainer: const Color(0xFFFFEDD5),
                tertiary: const Color(0xFFFDA4AF),
                onTertiary: const Color(0xFF3F0B16),
                tertiaryContainer: const Color(0xFF611929),
                onTertiaryContainer: const Color(0xFFFFE4E6),
                surface: isHighContrast ? Colors.black : const Color(0xFF120D08),
                onSurface: const Color(0xFFF6EFE7),
                onSurfaceVariant: const Color(0xFFCBBBA8),
                outline: const Color(0xFF6E5B47),
                outlineVariant: const Color(0xFF3C2D1F),
                surfaceContainerLowest: isHighContrast ? Colors.black : const Color(0xFF0C0805),
                surfaceContainerLow: const Color(0xFF1A130C),
                surfaceContainer: const Color(0xFF221910),
                surfaceContainerHigh: const Color(0xFF2C2116),
                surfaceContainerHighest: const Color(0xFF382A1C),
              )
            : ColorScheme.light(
                primary: const Color(0xFFB45309),
                onPrimary: Colors.white,
                primaryContainer: const Color(0xFFFEF0C7),
                onPrimaryContainer: const Color(0xFF3B1902),
                secondary: const Color(0xFFC2410C),
                onSecondary: Colors.white,
                secondaryContainer: const Color(0xFFFFE6D5),
                onSecondaryContainer: const Color(0xFF3D1303),
                tertiary: const Color(0xFFBE123C),
                onTertiary: Colors.white,
                tertiaryContainer: const Color(0xFFFFE0E6),
                onTertiaryContainer: const Color(0xFF3F0614),
                surface: isHighContrast ? Colors.white : const Color(0xFFFFFBF5),
                onSurface: const Color(0xFF24190E),
                onSurfaceVariant: const Color(0xFF695642),
                outline: const Color(0xFF9C856D),
                outlineVariant: const Color(0xFFE7D6C1),
                surfaceContainerLowest: Colors.white,
                surfaceContainerLow: const Color(0xFFFFF5E8),
                surfaceContainer: const Color(0xFFFBEDE0),
                surfaceContainerHigh: const Color(0xFFF6E4D2),
                surfaceContainerHighest: const Color(0xFFEFDAC4),
              );

      case CinemaThemePresetId.oceanicAbyss:
        return isDark
            ? ColorScheme.dark(
                primary: const Color(0xFF38BDF8),
                onPrimary: const Color(0xFF032336),
                primaryContainer: const Color(0xFF0C4161),
                onPrimaryContainer: const Color(0xFFE0F2FE),
                secondary: const Color(0xFF2DD4BF),
                onSecondary: const Color(0xFF042925),
                secondaryContainer: const Color(0xFF104944),
                onSecondaryContainer: const Color(0xFFCCFBF1),
                tertiary: const Color(0xFF818CF8),
                onTertiary: const Color(0xFF131647),
                tertiaryContainer: const Color(0xFF282D70),
                onTertiaryContainer: const Color(0xFFE0E7FF),
                surface: isHighContrast ? Colors.black : const Color(0xFF060E14),
                onSurface: const Color(0xFFE8F4FA),
                onSurfaceVariant: const Color(0xFF9AB8C9),
                outline: const Color(0xFF426275),
                outlineVariant: const Color(0xFF1D3445),
                surfaceContainerLowest: isHighContrast ? Colors.black : const Color(0xFF04090D),
                surfaceContainerLow: const Color(0xFF0B1721),
                surfaceContainer: const Color(0xFF10202D),
                surfaceContainerHigh: const Color(0xFF162B3C),
                surfaceContainerHighest: const Color(0xFF1E374C),
              )
            : ColorScheme.light(
                primary: const Color(0xFF0284C7),
                onPrimary: Colors.white,
                primaryContainer: const Color(0xFFD6F1FE),
                onPrimaryContainer: const Color(0xFF042438),
                secondary: const Color(0xFF0D9488),
                onSecondary: Colors.white,
                secondaryContainer: const Color(0xFFCCF5F0),
                onSecondaryContainer: const Color(0xFF032925),
                tertiary: const Color(0xFF4F46E5),
                onTertiary: Colors.white,
                tertiaryContainer: const Color(0xFFE2E4FF),
                onTertiaryContainer: const Color(0xFF12104A),
                surface: isHighContrast ? Colors.white : const Color(0xFFF4FAFE),
                onSurface: const Color(0xFF0C1D29),
                onSurfaceVariant: const Color(0xFF425D6E),
                outline: const Color(0xFF7392A6),
                outlineVariant: const Color(0xFFC7DFEE),
                surfaceContainerLowest: Colors.white,
                surfaceContainerLow: const Color(0xFFECF6FC),
                surfaceContainer: const Color(0xFFE2F1FA),
                surfaceContainerHigh: const Color(0xFFD8EAF6),
                surfaceContainerHighest: const Color(0xFFCCE3F2),
              );

      default:
        return null;
    }
  }
}
