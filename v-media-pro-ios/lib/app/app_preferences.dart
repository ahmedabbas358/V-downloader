import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../core/theme/cinema_themes.dart';
import '../engine/models/media_models.dart';

class AppPreferencesController extends ChangeNotifier {
  AppPreferencesController(this.prefs);

  final SharedPreferences prefs;

  static const _kOnboardingDone = 'vdl_ios_onboarding_done';
  static const _kLocaleCode = 'vdl_ios_locale_code'; // '', 'ar', 'en'
  static const _kDarkMode = 'vdl_ios_dark_mode'; // 0=system, 1=dark, 2=light
  static const _kHighContrast = 'vdl_ios_high_contrast';
  static const _kYouTubeTheme = 'vdl_ios_youtube_theme';
  static const _kCinemaPreset = 'vdl_ios_cinema_preset';
  static const _kSeedColorIdx = 'vdl_ios_seed_color_idx';
  static const _kAmbientLighting = 'vdl_ios_ambient_lighting';
  static const _kAmbientIntensity = 'vdl_ios_ambient_intensity'; // 0.65, 1.0, 1.4
  static const _kGlassEffects = 'vdl_ios_glass_effects';
  static const _kVideoResolution = 'vdl_ios_video_resolution';
  static const _kExtractAudio = 'vdl_ios_extract_audio';
  static const _kAudioFormat = 'vdl_ios_audio_format';
  static const _kDownloadSubtitle = 'vdl_ios_download_subtitle';
  static const _kAutoSubtitle = 'vdl_ios_auto_subtitle';
  static const _kAutoTranslateSub = 'vdl_ios_auto_translate_sub';
  static const _kSubtitleLang = 'vdl_ios_subtitle_lang';
  static const _kSubtitleFormat = 'vdl_ios_subtitle_format';
  static const _kEmbedSubtitle = 'vdl_ios_embed_subtitle';
  static const _kKeepSubFiles = 'vdl_ios_keep_sub_files';
  static const _kPlaylistNumbering = 'vdl_ios_playlist_numbering';
  static const _kConcurrency = 'vdl_ios_concurrency';
  static const _kCellularAllowed = 'vdl_ios_cellular_allowed';
  static const _kSmartClipboard = 'vdl_ios_smart_clipboard';
  static const _kSaveToPhotos = 'vdl_ios_save_to_photos';

  bool get onboardingCompleted => prefs.getBool(_kOnboardingDone) ?? false;
  String get localeCode => prefs.getString(_kLocaleCode) ?? '';
  int get darkModeSetting => prefs.getInt(_kDarkMode) ?? 0;
  bool get isHighContrast => prefs.getBool(_kHighContrast) ?? false;
  bool get isYouTubeTheme => prefs.getBool(_kYouTubeTheme) ?? false;
  int get cinemaPreset => prefs.getInt(_kCinemaPreset) ?? CinemaThemePresetId.midnightCinema;
  int get seedColorIndex => prefs.getInt(_kSeedColorIdx) ?? 0;
  bool get ambientLighting => prefs.getBool(_kAmbientLighting) ?? true;
  double get ambientIntensity => prefs.getDouble(_kAmbientIntensity) ?? 1.0;
  bool get glassEffects => prefs.getBool(_kGlassEffects) ?? true;

  int get videoResolution => prefs.getInt(_kVideoResolution) ?? 4; // 720p default
  bool get extractAudio => prefs.getBool(_kExtractAudio) ?? false;
  int get audioFormatIndex => prefs.getInt(_kAudioFormat) ?? 0;
  bool get downloadSubtitle => prefs.getBool(_kDownloadSubtitle) ?? false;
  bool get autoSubtitle => prefs.getBool(_kAutoSubtitle) ?? true;
  bool get autoTranslatedSubtitles => prefs.getBool(_kAutoTranslateSub) ?? false;
  String get subtitleLanguage => prefs.getString(_kSubtitleLang) ?? 'en,ar';
  int get subtitleFormatIndex => prefs.getInt(_kSubtitleFormat) ?? 1; // srt
  bool get embedSubtitle => prefs.getBool(_kEmbedSubtitle) ?? false;
  bool get keepSubtitleFiles => prefs.getBool(_kKeepSubFiles) ?? true;
  bool get playlistNumbering => prefs.getBool(_kPlaylistNumbering) ?? true;
  int get concurrency => prefs.getInt(_kConcurrency) ?? 2;
  bool get cellularAllowed => prefs.getBool(_kCellularAllowed) ?? false;
  bool get smartClipboard => prefs.getBool(_kSmartClipboard) ?? true;
  bool get saveToPhotos => prefs.getBool(_kSaveToPhotos) ?? false;

  ThemeMode get themeMode => switch (darkModeSetting) {
        1 => ThemeMode.dark,
        2 => ThemeMode.light,
        _ => ThemeMode.system,
      };

  Color get seedColor =>
      CinemaThemeBuilder.seedPalette[seedColorIndex.clamp(0, CinemaThemeBuilder.seedPalette.length - 1)];

  DownloadPreferences buildDownloadPreferences() => DownloadPreferences(
        extractAudio: extractAudio,
        audioFormat: AudioTargetFormat.values[audioFormatIndex.clamp(0, AudioTargetFormat.values.length - 1)],
        videoResolution: videoResolution,
        downloadSubtitle: downloadSubtitle,
        autoSubtitle: autoSubtitle,
        autoTranslatedSubtitles: autoTranslatedSubtitles,
        subtitleLanguage: subtitleLanguage,
        subtitleTargetFormat:
            SubtitleTargetFormat.values[subtitleFormatIndex.clamp(0, SubtitleTargetFormat.values.length - 1)],
        embedSubtitle: embedSubtitle,
        keepSubtitleFiles: keepSubtitleFiles,
        playlistNumbering: playlistNumbering,
        maxConcurrentDownloads: concurrency,
        cellularAllowed: cellularAllowed,
        saveToPhotos: saveToPhotos,
      );

  Future<void> setOnboardingCompleted() async {
    await prefs.setBool(_kOnboardingDone, true);
    notifyListeners();
  }

  Future<void> setLocaleCode(String code) async {
    await prefs.setString(_kLocaleCode, code);
    notifyListeners();
  }

  Future<void> setDarkMode(int mode) async {
    await prefs.setInt(_kDarkMode, mode);
    notifyListeners();
  }

  Future<void> setHighContrast(bool value) async {
    await prefs.setBool(_kHighContrast, value);
    notifyListeners();
  }

  Future<void> setYouTubeTheme(bool value) async {
    await prefs.setBool(_kYouTubeTheme, value);
    if (value) await prefs.setInt(_kCinemaPreset, CinemaThemePresetId.adaptive);
    notifyListeners();
  }

  Future<void> setCinemaPreset(int preset) async {
    await prefs.setInt(_kCinemaPreset, preset);
    if (preset > 0) await prefs.setBool(_kYouTubeTheme, false);
    notifyListeners();
  }

  Future<void> setSeedColorIndex(int idx) async {
    await prefs.setInt(_kSeedColorIdx, idx);
    await prefs.setBool(_kYouTubeTheme, false);
    await prefs.setInt(_kCinemaPreset, CinemaThemePresetId.adaptive);
    notifyListeners();
  }

  Future<void> setAmbientLighting(bool value) async {
    await prefs.setBool(_kAmbientLighting, value);
    notifyListeners();
  }

  Future<void> setAmbientIntensity(double value) async {
    await prefs.setDouble(_kAmbientIntensity, value);
    notifyListeners();
  }

  Future<void> setGlassEffects(bool value) async {
    await prefs.setBool(_kGlassEffects, value);
    notifyListeners();
  }

  Future<void> setVideoResolution(int value) async {
    await prefs.setInt(_kVideoResolution, value);
    notifyListeners();
  }

  Future<void> setExtractAudio(bool value) async {
    await prefs.setBool(_kExtractAudio, value);
    notifyListeners();
  }

  Future<void> setAudioFormatIndex(int idx) async {
    await prefs.setInt(_kAudioFormat, idx);
    notifyListeners();
  }

  Future<void> setDownloadSubtitle(bool value) async {
    await prefs.setBool(_kDownloadSubtitle, value);
    notifyListeners();
  }

  Future<void> setAutoSubtitle(bool value) async {
    await prefs.setBool(_kAutoSubtitle, value);
    notifyListeners();
  }

  Future<void> setAutoTranslatedSubtitles(bool value) async {
    await prefs.setBool(_kAutoTranslateSub, value);
    notifyListeners();
  }

  Future<void> setSubtitleLanguage(String value) async {
    await prefs.setString(_kSubtitleLang, value);
    notifyListeners();
  }

  Future<void> setSubtitleFormatIndex(int idx) async {
    await prefs.setInt(_kSubtitleFormat, idx);
    notifyListeners();
  }

  Future<void> setEmbedSubtitle(bool value) async {
    await prefs.setBool(_kEmbedSubtitle, value);
    notifyListeners();
  }

  Future<void> setKeepSubtitleFiles(bool value) async {
    await prefs.setBool(_kKeepSubFiles, value);
    notifyListeners();
  }

  Future<void> setPlaylistNumbering(bool value) async {
    await prefs.setBool(_kPlaylistNumbering, value);
    notifyListeners();
  }

  Future<void> setConcurrency(int value) async {
    await prefs.setInt(_kConcurrency, value);
    notifyListeners();
  }

  Future<void> setCellularAllowed(bool value) async {
    await prefs.setBool(_kCellularAllowed, value);
    notifyListeners();
  }

  Future<void> setSmartClipboard(bool value) async {
    await prefs.setBool(_kSmartClipboard, value);
    notifyListeners();
  }

  Future<void> setSaveToPhotos(bool value) async {
    await prefs.setBool(_kSaveToPhotos, value);
    notifyListeners();
  }
}
