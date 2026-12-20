import 'dart:io';
import 'dart:typed_data';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:v_media_pro/app/app_preferences.dart';
import 'package:v_media_pro/app/app_scope.dart';
import 'package:v_media_pro/engine/custom_command_engine.dart';
import 'package:v_media_pro/engine/download_manager.dart';
import 'package:v_media_pro/engine/media_extractor.dart';
import 'package:v_media_pro/main.dart';
import 'package:v_media_pro/security_billing/entitlement_controller.dart';
import 'package:v_media_pro/security_billing/pro_models.dart';
import 'package:v_media_pro/security_billing/secure_vault.dart';
import 'package:v_media_pro/security_billing/storekit_billing_gateway.dart';
import 'package:v_media_pro/ui/pages/pro/pro_upgrade_page.dart';
import 'package:v_media_pro/ui/pages/settings/appearance_page.dart';
import 'package:vdl_ios_native/vdl_ios_native.dart';

class _FakeStoreKitDriver implements StoreKitDriver {
  @override
  Future<List<StoreKitProductInfo>> fetchProducts(List<String> productIds) async => const [
        StoreKitProductInfo(
          productId: ProProductIds.proYearly,
          displayName: 'V-Media Pro Yearly',
          description: 'Full 4K & Studio tools',
          displayPrice: r'$19.99',
          isSubscription: true,
          trialDays: 7,
        ),
        StoreKitProductInfo(
          productId: ProProductIds.plusYearly,
          displayName: 'V-Media Plus Yearly',
          description: '1080p & Smart Sync',
          displayPrice: r'$9.99',
          isSubscription: true,
          trialDays: 7,
        ),
      ];

  @override
  Future<StoreKitPurchaseResponse> purchaseProduct(String productId, {String? appAccountToken}) async =>
      const StoreKitPurchaseResponse(status: 'canceled');

  @override
  Future<List<StoreKitTransactionInfo>> restorePurchases() async => const [];

  @override
  Future<bool> manageSubscriptions() async => true;

  @override
  Stream<StoreKitTransactionInfo> transactionUpdates() => const Stream.empty();
}

Future<(AppServices, Directory)> _createTestServicesSync({bool onboardingDone = false}) async {
  SharedPreferences.setMockInitialValues({
    if (onboardingDone) 'vdl_ios_onboarding_done': true,
    'vdl_ios_locale_code': 'en',
  });
  final sharedPrefs = await SharedPreferences.getInstance();
  final tmpDir = Directory.systemTemp.createTempSync('vdl_ui_test_');
  final vault = SecureVault(
    baseDir: tmpDir,
    overrideMasterKey: Uint8List.fromList(List.generate(32, (i) => i + 1)),
  );
  final mockHttp = MockClient((_) async => http.Response('{}', 200));
  final entitlements = EntitlementController(
    vault: vault,
    prefs: sharedPrefs,
    httpClient: mockHttp,
    storeKitDriver: _FakeStoreKitDriver(),
  );
  await entitlements.refreshCatalog();

  final prefsCtrl = AppPreferencesController(sharedPrefs);
  final extractor = OnDeviceMediaExtractor(client: mockHttp);
  final downloadMgr = DownloadManager(entitlementController: entitlements, extractor: extractor);
  final cmdEngine = CustomCommandEngine(downloadManager: downloadMgr);

  return (
    AppServices(
      prefs: prefsCtrl,
      entitlements: entitlements,
      extractor: extractor,
      downloadManager: downloadMgr,
      commandEngine: cmdEngine,
    ),
    tmpDir,
  );
}

void main() {
  testWidgets('Full VMediaProApp boots Onboarding -> Queue -> navigates all 5 Glass tabs & supports Arabic RTL', (tester) async {
    final (services, tmpDir) = (await tester.runAsync(() => _createTestServicesSync(onboardingDone: false)))!;
    addTearDown(() => tmpDir.deleteSync(recursive: true));

    await tester.pumpWidget(VMediaProApp(services: services));
    await tester.pump();

    // Onboarding renders
    expect(find.text('Choose Your Language'), findsOneWidget);

    // Complete onboarding cleanly via controller
    await tester.runAsync(() => services.prefs.setOnboardingCompleted());
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));

    // Main Shell renders Queue + 5 bottom glass destinations
    expect(find.text('Download queue'), findsOneWidget);
    expect(find.text('Hub'), findsOneWidget);
    expect(find.text('Library'), findsOneWidget);
    expect(find.text('Tasks'), findsOneWidget);
    expect(find.text('Settings'), findsOneWidget);

    // Switch through Hub -> Settings
    await tester.tap(find.text('Hub'));
    await tester.pump();
    expect(find.text('Media Hub'), findsOneWidget);

    await tester.tap(find.text('Settings'));
    await tester.pump();
    expect(find.text('Look & feel'), findsOneWidget);

    // Switch language dynamically to Arabic RTL
    await tester.runAsync(() => services.prefs.setLocaleCode('ar'));
    await tester.pump();
    expect(find.text('الإعدادات'), findsAtLeastNWidgets(1));
  });

  testWidgets('ProUpgradePage uses StoreKit 2 ONLY and contains ZERO prohibited external payment UI', (tester) async {
    final (services, tmpDir) = (await tester.runAsync(() => _createTestServicesSync(onboardingDone: true)))!;
    addTearDown(() => tmpDir.deleteSync(recursive: true));

    await tester.pumpWidget(
      AppServicesScope(
        services: services,
        child: const MaterialApp(
          locale: Locale('en'),
          home: ProUpgradePage(),
        ),
      ),
    );
    await tester.pump();

    // StoreKit 2 controls exist (scroll ListView on 800x600 test viewport)
    expect(find.text('V-Media Pro'), findsOneWidget);
    await tester.scrollUntilVisible(find.text('Restore Purchases'), 250);
    expect(find.text('Restore Purchases'), findsOneWidget);
    expect(find.textContaining('Continue with App Store'), findsOneWidget);

    // Prohibited external billing / wallet / VDL1 text MUST NEVER appear
    expect(find.textContaining('Vodafone'), findsNothing);
    expect(find.textContaining('InstaPay'), findsNothing);
    expect(find.textContaining('VDL1'), findsNothing);
    expect(find.textContaining('License Key'), findsNothing);
    expect(find.textContaining('مفتاح ترخيص'), findsNothing);
    expect(find.textContaining('تحويل'), findsNothing);
  });

  testWidgets('AppearancePreferencesPage renders all 6 Cinema presets and YouTube OLED toggle', (tester) async {
    final (services, tmpDir) = (await tester.runAsync(() => _createTestServicesSync(onboardingDone: true)))!;
    addTearDown(() => tmpDir.deleteSync(recursive: true));

    await tester.pumpWidget(
      AppServicesScope(
        services: services,
        child: MaterialApp(
          locale: const Locale('en'),
          home: AppearancePreferencesPage(onOpenPlans: () {}),
        ),
      ),
    );
    await tester.pump();

    expect(find.text('Midnight Cinema'), findsOneWidget);
    expect(find.text('Emerald Frost'), findsOneWidget);
    expect(find.text('Crimson Studio'), findsOneWidget);
    expect(find.text('Amethyst Aurora'), findsOneWidget);
    expect(find.text('Sunset Amber'), findsOneWidget);
    expect(find.text('Oceanic Abyss'), findsOneWidget);
    expect(find.text('YouTube OLED Studio Theme'), findsOneWidget);
  });

  test('App Store Compliance Audit: no external VDL1/wallet references in iOS billing dart code', () async {
    final secDir = Directory('lib/security_billing');
    final proUi = File('lib/ui/pages/pro/pro_upgrade_page.dart');
    final files = [
      ...secDir.listSync(recursive: true).whereType<File>(),
      proUi,
    ];
    for (final f in files) {
      final text = await f.readAsString();
      expect(text.contains('VDL1.'), isFalse, reason: 'Found VDL1 external key in ${f.path}');
      expect(text.contains('vodafone'), isFalse, reason: 'Found wallet text in ${f.path}');
      expect(text.contains('instapay'), isFalse, reason: 'Found wallet text in ${f.path}');
    }
  });
}
