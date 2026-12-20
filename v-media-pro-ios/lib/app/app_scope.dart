import 'package:flutter/material.dart';
import '../engine/custom_command_engine.dart';
import '../engine/download_manager.dart';
import '../engine/media_extractor.dart';
import '../security_billing/entitlement_controller.dart';
import 'app_preferences.dart';

class AppServices {
  AppServices({
    required this.prefs,
    required this.entitlements,
    required this.extractor,
    required this.downloadManager,
    required this.commandEngine,
  });

  final AppPreferencesController prefs;
  final EntitlementController entitlements;
  final OnDeviceMediaExtractor extractor;
  final DownloadManager downloadManager;
  final CustomCommandEngine commandEngine;
}

class AppServicesScope extends InheritedWidget {
  const AppServicesScope({
    super.key,
    required this.services,
    required super.child,
  });

  final AppServices services;

  static AppServices of(BuildContext context) {
    final scope = context.dependOnInheritedWidgetOfExactType<AppServicesScope>();
    assert(scope != null, 'AppServicesScope not found in widget tree');
    return scope!.services;
  }

  @override
  bool updateShouldNotify(covariant AppServicesScope oldWidget) => services != oldWidget.services;
}
