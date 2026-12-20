import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'app/app_preferences.dart';
import 'app/app_scope.dart';
import 'app/app_shell.dart';
import 'core/theme/cinema_themes.dart';
import 'engine/custom_command_engine.dart';
import 'engine/download_manager.dart';
import 'engine/media_extractor.dart';
import 'security_billing/entitlement_controller.dart';
import 'security_billing/secure_vault.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  final sharedPrefs = await SharedPreferences.getInstance();
  final supportDir = await getApplicationSupportDirectory();
  final vault = SecureVault(baseDir: supportDir);
  final prefsController = AppPreferencesController(sharedPrefs);
  final entitlements = EntitlementController(
    vault: vault,
    prefs: sharedPrefs,
  );
  await entitlements.initialize();

  final extractor = OnDeviceMediaExtractor();
  final downloadManager = DownloadManager(
    entitlementController: entitlements,
    extractor: extractor,
  );
  final commandEngine = CustomCommandEngine(downloadManager: downloadManager);

  runApp(
    VMediaProApp(
      services: AppServices(
        prefs: prefsController,
        entitlements: entitlements,
        extractor: extractor,
        downloadManager: downloadManager,
        commandEngine: commandEngine,
      ),
    ),
  );
}

class VMediaProApp extends StatelessWidget {
  const VMediaProApp({super.key, required this.services});

  final AppServices services;

  @override
  Widget build(BuildContext context) {
    return AppServicesScope(
      services: services,
      child: AnimatedBuilder(
        animation: services.prefs,
        builder: (context, _) {
          final prefs = services.prefs;
          final locale = prefs.localeCode.isEmpty ? null : Locale(prefs.localeCode);
          return MaterialApp(
            title: 'V-Media Pro',
            debugShowCheckedModeBanner: false,
            locale: locale,
            supportedLocales: const [
              Locale('en'),
              Locale('ar'),
            ],
            localizationsDelegates: const [
              GlobalMaterialLocalizations.delegate,
              GlobalWidgetsLocalizations.delegate,
              GlobalCupertinoLocalizations.delegate,
            ],
            themeMode: prefs.themeMode,
            theme: CinemaThemeBuilder.buildThemeData(
              brightness: Brightness.light,
              cinemaPreset: prefs.cinemaPreset,
              isYouTubeTheme: prefs.isYouTubeTheme,
              isHighContrast: prefs.isHighContrast,
              seedColor: prefs.seedColor,
            ),
            darkTheme: CinemaThemeBuilder.buildThemeData(
              brightness: Brightness.dark,
              cinemaPreset: prefs.cinemaPreset,
              isYouTubeTheme: prefs.isYouTubeTheme,
              isHighContrast: prefs.isHighContrast,
              seedColor: prefs.seedColor,
            ),
            home: const AppShell(),
          );
        },
      ),
    );
  }
}
