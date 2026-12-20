import 'dart:async';
import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';
import 'package:vdl_ios_native/vdl_ios_native.dart';
import 'clock_guard.dart';
import 'daily_quota_engine.dart';
import 'pro_models.dart';
import 'remote_policy_verifier.dart';
import 'secure_vault.dart';
import 'storekit_billing_gateway.dart';
import 'transport_crypto_box.dart';

class ProFeatureGate {
  ProFeatureGate._();

  static PlanTier resolveTier(EntitlementState state) =>
      state is EntitlementPro ? state.tier : PlanTier.free;

  static bool isEnforcementActive({
    required bool buildEnforcementEnabled,
    required RemoteControlPolicy policy,
  }) {
    if (policy.updatedAtMs > 0 && policy.globalFreeMode) return false;
    return buildEnforcementEnabled || (policy.monetizationEnabled && !policy.globalFreeMode);
  }

  static TierLimits resolveLimits({
    required EntitlementState state,
    required bool buildEnforcementEnabled,
    required RemoteControlPolicy policy,
  }) {
    if (!isEnforcementActive(
      buildEnforcementEnabled: buildEnforcementEnabled,
      policy: policy,
    )) {
      return TierLimits.unrestricted;
    }
    return policy.tierLimits.limitsForTier(resolveTier(state));
  }

  static bool hasAccess({
    required ProFeature feature,
    required EntitlementState state,
    required bool buildEnforcementEnabled,
    required RemoteControlPolicy policy,
  }) {
    if (!isEnforcementActive(
      buildEnforcementEnabled: buildEnforcementEnabled,
      policy: policy,
    )) {
      return true;
    }
    if (state is EntitlementPro) {
      if (state.allowedFeatures.isNotEmpty && state.allowedFeatures.contains(feature.wireKey)) {
        return true;
      }
      if (state.allowedFeatures.isEmpty && state.tier.index >= feature.minimumTier.index) {
        return true;
      }
    }
    final gated = policy.featureGates[feature.wireKey];
    if (gated == false) return true;
    return false;
  }
}

/// Authoritative singleton controller for V-Media Pro iOS entitlement,
/// App Store (StoreKit 2) purchases, E2E encrypted remote policy sync (`VDLE1`/`VDLR1` + `VDLP1`),
/// hardware-Keychain vaults, and daily quota enforcement.
class EntitlementController extends ChangeNotifier {
  EntitlementController({
    required this.vault,
    required this.prefs,
    http.Client? httpClient,
    StoreKitDriver? storeKitDriver,
    this.bundleId = 'com.vdownloader.app',
    this.primaryVerifyEndpoint = 'https://v-downloader-admin.vercel.app/api/v1/client/verify',
    this.pinnedPublicKeySpkiB64 = defaultPinnedPublicKey,
    this.appVersionCode = 3068104,
    this.buildEnforcementEnabled = false,
  })  : _httpClient = httpClient ?? http.Client(),
        _storeKit = storeKitDriver ?? const NativeStoreKitDriver();

  static const String defaultPinnedPublicKey =
      'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEKtCiflagFiEdfI6XjO/88Yr+nXUs7l59NKcZ5fI2hRRrFWr5x70T9W6anlHSo+qD72I+Dlc48dtQ68aXrHF1rQ==';

  static const String _keyInstallSalt = 'vdl_ios_install_salt_v1';
  static const String _keyStickyBase = 'vdl_ios_sticky_base_v1';
  static const String _keyLastRevokedAt = 'vdl_ios_last_revoked_at';
  static const String _vaultEntitlementFile = 'vdl_ios_entitlement_v1.bin';
  static const String _vaultPolicyFile = 'vdl_ios_policy_v1.bin';
  static const String _vaultQuotaFile = 'vdl_ios_quota_v1.bin';

  final SecureVault vault;
  final SharedPreferences prefs;
  final http.Client _httpClient;
  final StoreKitDriver _storeKit;
  final String bundleId;
  final String primaryVerifyEndpoint;
  final String pinnedPublicKeySpkiB64;
  final int appVersionCode;
  final bool buildEnforcementEnabled;
  final BillingChannel channel = BillingChannel.appleStore;

  final Stopwatch _uptimeClock = Stopwatch()..start();

  String _installIdHash = '';
  String _vendorId = '';
  String _stickyHealthyBaseUrl = '';
  Uint8List _vaultAad = Uint8List(0);

  EntitlementState _entitlementState = const EntitlementFree();
  RemoteControlPolicy _remotePolicy = RemoteControlPolicy.defaultClosed;
  DailyQuotaSnapshot _quotaSnapshot = const DailyQuotaSnapshot();
  List<BillingProduct> _catalogProducts = const [];
  BillingNoticeEvent? _billingNotice;
  StreamSubscription<StoreKitTransactionInfo>? _txSub;

  EntitlementState get entitlementState => _entitlementState;
  RemoteControlPolicy get remotePolicy => _remotePolicy;
  DailyQuotaSnapshot get quotaSnapshot => _quotaSnapshot;
  List<BillingProduct> get products => _catalogProducts;
  BillingNoticeEvent? get billingNotice => _billingNotice;
  String get installIdHash => _installIdHash;
  String get supportDeviceId => RemotePolicyEnvelopeVerifier.formatSupportDeviceId(_installIdHash);
  PlanTier get currentTier => ProFeatureGate.resolveTier(_entitlementState);
  bool get isProActive => _entitlementState is EntitlementPro;
  bool get showProUpgradeUi => _remotePolicy.showProUpgradeUi || _entitlementState is EntitlementPro;
  bool get isStoreBillingOpen => _remotePolicy.appleStoreBillingEnabled;

  void consumeBillingNotice() {
    _billingNotice = null;
    notifyListeners();
  }

  Future<void> initialize() async {
    _vendorId = await VdlIosNative.getVendorIdentifier();
    var salt = prefs.getString(_keyInstallSalt) ?? '';
    if (salt.isEmpty) {
      salt = TransportCryptoBox.encodeBase64Url(TransportCryptoBox.randomBytes(24));
      await prefs.setString(_keyInstallSalt, salt);
    }
    _installIdHash = TransportCryptoBox.sha256Hex(Uint8List.fromList(utf8.encode(salt)));
    _vaultAad = Uint8List.fromList(utf8.encode('$bundleId|$_vendorId|$salt'));
    _stickyHealthyBaseUrl = prefs.getString(_keyStickyBase) ?? '';

    await _restoreCachedPolicy();
    await _restoreEntitlementVault();
    await refreshQuotaSnapshot();

    _txSub?.cancel();
    _txSub = _storeKit.transactionUpdates().listen((tx) {
      unawaited(_handleVerifiedAppleTransaction(tx));
    });

    await refreshCatalog();
    await syncRemoteControl();
  }

  @override
  void dispose() {
    _txSub?.cancel();
    super.dispose();
  }

  List<String> _orderedVerifyEndpoints() => EndpointFailoverResolver.resolveOrderedVerifyEndpoints(
        primaryVerifyEndpoint: primaryVerifyEndpoint,
        remoteApiEndpoints: _remotePolicy.apiEndpoints,
        stickyHealthyBaseUrl: _stickyHealthyBaseUrl.isEmpty ? null : _stickyHealthyBaseUrl,
      );

  Future<void> _rememberHealthyBase(String url) async {
    final origin = EndpointFailoverResolver.toBaseOrigin(url);
    if (origin.isEmpty || origin == _stickyHealthyBaseUrl) return;
    _stickyHealthyBaseUrl = origin;
    await prefs.setString(_keyStickyBase, origin);
  }

  bool isEnforcementActive() => ProFeatureGate.isEnforcementActive(
        buildEnforcementEnabled: buildEnforcementEnabled,
        policy: _remotePolicy,
      );

  TierLimits activeTierLimits() => ProFeatureGate.resolveLimits(
        state: _entitlementState,
        buildEnforcementEnabled: buildEnforcementEnabled,
        policy: _remotePolicy,
      );

  int activeMaxVideoHeight() => activeTierLimits().maxVideoHeight;

  int activeMaxConcurrentDownloads(int requested) =>
      requested.clamp(1, activeTierLimits().maxConcurrentDownloads);

  bool hasAccess(ProFeature feature) => ProFeatureGate.hasAccess(
        feature: feature,
        state: _entitlementState,
        buildEnforcementEnabled: buildEnforcementEnabled,
        policy: _remotePolicy,
      );

  Future<DailyQuotaSnapshot> refreshQuotaSnapshot() async {
    final raw = await vault.readJson(_vaultQuotaFile, _vaultAad);
    final loaded = raw != null ? DailyQuotaSnapshot.fromJson(raw) : null;
    _quotaSnapshot = DailyQuotaEngine.rollDayIfValid(
      snapshot: loaded,
      nowWallMs: DateTime.now().millisecondsSinceEpoch,
      nowUptimeMs: _uptimeClock.elapsedMilliseconds,
    );
    notifyListeners();
    return _quotaSnapshot;
  }

  Future<QuotaDecision> tryConsumeDailyQuota(
    QuotaResource resource, {
    int amount = 1,
    bool consume = true,
  }) async {
    final raw = await vault.readJson(_vaultQuotaFile, _vaultAad);
    final current = raw != null ? DailyQuotaSnapshot.fromJson(raw) : null;
    final outcome = DailyQuotaEngine.evaluateAndConsume(
      snapshot: current,
      resource: resource,
      amount: amount,
      limits: activeTierLimits(),
      tier: currentTier,
      nowWallMs: DateTime.now().millisecondsSinceEpoch,
      nowUptimeMs: _uptimeClock.elapsedMilliseconds,
      consume: consume,
    );
    _quotaSnapshot = outcome.updated;
    if (consume && outcome.decision is QuotaAllowed) {
      await vault.writeJson(_vaultQuotaFile, outcome.updated.toJson(), _vaultAad);
    }
    notifyListeners();
    return outcome.decision;
  }

  Future<void> syncRemoteControl() async {
    final reqPayload = jsonEncode({
      'installIdHash': _installIdHash,
      'channel': channel.wireName,
      'packageName': bundleId,
      'signingCertSha256': _vendorId,
      'appVersionCode': appVersionCode,
    });

    ClientSyncPayload? synced;
    for (final verifyUrl in _orderedVerifyEndpoints()) {
      final syncUrl = EndpointFailoverResolver.toSyncEndpoint(verifyUrl);
      if (syncUrl.isEmpty) continue;
      try {
        final sealed = pinnedPublicKeySpkiB64.isNotEmpty
            ? TransportCryptoBox.sealRequest(
                payloadJson: reqPayload,
                serverPublicKeySpkiBase64: pinnedPublicKeySpkiB64,
                routePath: '/api/v1/client/sync',
              )
            : null;
        final res = await _httpClient
            .post(
              Uri.parse(syncUrl),
              headers: {
                'Content-Type': 'application/json',
                'Accept': 'application/json',
                TransportCryptoBox.headerClientId: TransportCryptoBox.clientHeaderValue,
                if (sealed != null) TransportCryptoBox.headerEncVersion: 'VDLE1',
              },
              body: sealed?.bodyJson ?? reqPayload,
            )
            .timeout(const Duration(seconds: 8));
        if (res.statusCode < 200 || res.statusCode >= 300 || res.body.isEmpty) continue;

        final decodedJson = TransportCryptoBox.openResponseStrict(
          responseBodyRaw: res.body,
          responseKey: sealed?.responseKey,
          routePath: '/api/v1/client/sync',
        );
        final wire = jsonDecode(decodedJson) as Map<String, dynamic>;
        if (pinnedPublicKeySpkiB64.isNotEmpty) {
          final verified = RemotePolicyEnvelopeVerifier.verifyEnvelope(
            envelope: (wire['signedEnvelope'] ?? '').toString(),
            publicKeySpkiBase64: pinnedPublicKeySpkiB64,
          );
          if (verified == null || verified.serverTimeMs <= 0) continue;
          synced = ClientSyncPayload(
            policy: verified.policy.sanitizeForChannel(channel),
            serverTimeMs: verified.serverTimeMs,
            vipGrant: verified.vipGrant,
            subscriptionGrant: verified.subscriptionGrant,
            revoked: verified.revoked,
            apiEndpoints: verified.apiEndpoints,
          );
        } else {
          final direct = ClientSyncPayload.fromJson(wire);
          synced = ClientSyncPayload(
            policy: direct.policy.sanitizeForChannel(channel),
            serverTimeMs: direct.serverTimeMs,
            vipGrant: direct.vipGrant,
            subscriptionGrant: direct.subscriptionGrant,
            revoked: direct.revoked,
            apiEndpoints: direct.apiEndpoints,
          );
        }
        await _rememberHealthyBase(syncUrl);
        break;
      } catch (_) {}
    }

    if (synced == null) return;

    final mergedPolicy = (synced.apiEndpoints != null
            ? synced.policy.copyWith(apiEndpoints: synced.apiEndpoints)
            : synced.policy)
        .sanitizeForChannel(channel);

    // Anti-rollback protection on signed policies
    if (_remotePolicy.updatedAtMs > 0 &&
        mergedPolicy.policyVersion < _remotePolicy.policyVersion &&
        mergedPolicy.updatedAtMs <= _remotePolicy.updatedAtMs) {
      return;
    }

    _remotePolicy = mergedPolicy;
    await vault.writeJson(_vaultPolicyFile, mergedPolicy.toJson(), _vaultAad);
    await refreshCatalog();

    if (synced.revoked?.isRevoked == true) {
      final lastNotified = prefs.getInt(_keyLastRevokedAt) ?? 0;
      final revAt = synced.revoked!.revokedAtMs > 0 ? synced.revoked!.revokedAtMs : synced.serverTimeMs;
      final shouldNotify = _entitlementState is EntitlementPro || revAt > lastNotified;
      if (shouldNotify) await prefs.setInt(_keyLastRevokedAt, revAt);
      await _handleRevoked(
        BillingErrorSanitizer.sanitizeUserMessage(synced.revoked!.reason, 'Subscription ended'),
        emitNotice: shouldNotify,
      );
      return;
    }

    final nowWall = DateTime.now().millisecondsSinceEpoch;
    final effectiveNow = nowWall > synced.serverTimeMs ? nowWall : synced.serverTimeMs;

    final sub = synced.subscriptionGrant;
    if (sub != null &&
        sub.subscriptionId.isNotEmpty &&
        (sub.status.toUpperCase() == 'ACTIVE' || sub.status.toUpperCase() == 'TRIALING') &&
        (sub.expiresAtMs == null || sub.expiresAtMs! > effectiveNow)) {
      final prev = _entitlementState;
      final productId = sub.productId.isEmpty ? ProProductIds.proYearly : sub.productId;
      final isNew = prev is! EntitlementPro ||
          prev.productId != productId ||
          prev.source != EntitlementSource.serverSubscriptionSync;
      await _persistAndActivate(
        EntitlementRecord(
          productId: productId,
          source: EntitlementSource.serverSubscriptionSync,
          isLifetime: sub.expiresAtMs == null,
          purchaseTokenHash: TransportCryptoBox.sha256Hex(
            Uint8List.fromList(utf8.encode('sub:${sub.subscriptionId}')),
          ),
          orderIdMasked: sub.subscriptionId.length > 8
              ? sub.subscriptionId.substring(sub.subscriptionId.length - 8)
              : sub.subscriptionId,
          verifiedAtWallMs: nowWall,
          verifiedAtUptimeMs: _uptimeClock.elapsedMilliseconds,
          expiresAtWallMs: sub.expiresAtMs,
          bundleId: bundleId,
        ),
        emitNotice: isNew,
      );
      return;
    }

    final vip = synced.vipGrant;
    if (vip != null && vip.active && (vip.expiresAtMs == null || vip.expiresAtMs! > effectiveNow)) {
      final targetProduct =
          vip.tier.toUpperCase() == 'PLUS' ? ProProductIds.plusYearly : ProProductIds.proYearly;
      final prev = _entitlementState;
      final isNew = prev is! EntitlementPro ||
          prev.source != EntitlementSource.adminVipGrant ||
          prev.productId != targetProduct;
      await _persistAndActivate(
        EntitlementRecord(
          productId: targetProduct,
          source: EntitlementSource.adminVipGrant,
          isLifetime: vip.isLifetime,
          purchaseTokenHash: TransportCryptoBox.sha256Hex(
            Uint8List.fromList(utf8.encode('vip:${vip.grantId}')),
          ),
          orderIdMasked: vip.grantId.length > 8
              ? vip.grantId.substring(vip.grantId.length - 8)
              : vip.grantId,
          verifiedAtWallMs: nowWall,
          verifiedAtUptimeMs: _uptimeClock.elapsedMilliseconds,
          expiresAtWallMs: vip.expiresAtMs,
          bundleId: bundleId,
          allowedFeatures: vip.allowedFeatures,
        ),
        emitNotice: isNew,
      );
      return;
    }

    final cur = _entitlementState;
    if (cur is EntitlementPro &&
        (cur.source == EntitlementSource.adminVipGrant ||
            cur.source == EntitlementSource.serverSubscriptionSync)) {
      await vault.delete(_vaultEntitlementFile);
      _entitlementState = const EntitlementFree();
    }
    notifyListeners();
  }

  Future<void> refreshCatalog() async {
    final storeItems = await _storeKit.fetchProducts(ProProductIds.allIds);
    final pricing = _remotePolicy.pricingDisplay;
    final byId = {for (final p in storeItems) p.productId: p};

    BillingProduct resolve(String id, String fallbackPrice, String period, bool best, PlanTier tier) {
      final store = byId[id];
      if (store != null) {
        return BillingProduct(
          productId: id,
          formattedPrice: store.displayPrice,
          billingPeriodLabel: period,
          hasFreeTrial: store.trialDays > 0,
          trialLabel: store.trialDays > 0 ? '${store.trialDays}d' : '',
          isBestValue: best,
          isStoreBacked: true,
          tier: tier,
        );
      }
      return BillingProduct(
        productId: id,
        formattedPrice: fallbackPrice,
        billingPeriodLabel: period,
        hasFreeTrial: id == ProProductIds.proYearly && pricing.trialDays > 0,
        trialLabel: (id == ProProductIds.proYearly && pricing.trialDays > 0) ? '${pricing.trialDays}d' : '',
        isBestValue: best,
        isStoreBacked: false,
        tier: tier,
      );
    }

    _catalogProducts = [
      resolve(ProProductIds.proYearly, pricing.proYearlyUsd, '/yr', true, PlanTier.pro),
      resolve(ProProductIds.plusYearly, pricing.plusYearlyUsd, '/yr', false, PlanTier.plus),
      resolve(ProProductIds.proMonthly, pricing.proMonthlyUsd, '/mo', false, PlanTier.pro),
      resolve(ProProductIds.plusMonthly, pricing.plusMonthlyUsd, '/mo', false, PlanTier.plus),
    ];
    notifyListeners();
  }

  Future<void> purchaseProduct(String productId) async {
    if (!isStoreBillingOpen) {
      _billingNotice = const BillingNoticeUnavailable('In-app billing is temporarily unavailable');
      notifyListeners();
      return;
    }

    final res = await _storeKit.purchaseProduct(productId);
    switch (res.status) {
      case 'purchased':
        if (res.transaction != null) {
          await _handleVerifiedAppleTransaction(res.transaction!);
        }
      case 'pending':
        _entitlementState = const EntitlementVerificationPending();
        _billingNotice = const BillingNoticePending();
        notifyListeners();
      case 'canceled':
        _billingNotice = const BillingNoticeCanceled();
        notifyListeners();
      case 'unavailable':
        _billingNotice = BillingNoticeUnavailable(
          BillingErrorSanitizer.sanitizeUserMessage(
            res.message,
            'Selected plan is temporarily unavailable',
          ),
        );
        notifyListeners();
      default:
        _billingNotice = BillingNoticeFailed(
          BillingErrorSanitizer.sanitizeUserMessage(
            res.message,
            'Could not complete purchase right now',
          ),
        );
        notifyListeners();
    }
  }

  Future<bool> restorePurchases() async {
    await syncRemoteControl();
    if (_entitlementState is EntitlementPro) return true;
    final list = await _storeKit.restorePurchases();
    for (final tx in list) {
      await _handleVerifiedAppleTransaction(tx);
    }
    if (_entitlementState is! EntitlementPro) {
      await _restoreEntitlementVault();
    }
    return _entitlementState is EntitlementPro;
  }

  Future<void> manageSubscriptions() async {
    await _storeKit.manageSubscriptions();
  }

  Future<void> _handleVerifiedAppleTransaction(StoreKitTransactionInfo tx) async {
    if (tx.isRevoked) {
      await _handleRevoked('Subscription is no longer active');
      return;
    }
    final jws = tx.jwsRepresentation.isNotEmpty ? tx.jwsRepresentation : tx.transactionId;
    final payloadJson = jsonEncode({
      'channel': 'APPLE_STORE',
      'purchaseToken': jws,
      'productId': tx.productId,
      'isSubscription': true,
      'packageName': bundleId,
      'signingCertSha256': _vendorId,
      'appVersionCode': appVersionCode,
      'installIdHash': _installIdHash,
    });

    var serverVerified = false;
    var serverRejected = false;
    var resolvedExp = tx.expiresAtMs;
    var source = EntitlementSource.storeKit2Local;

    for (final verifyUrl in _orderedVerifyEndpoints()) {
      try {
        final sealed = pinnedPublicKeySpkiB64.isNotEmpty
            ? TransportCryptoBox.sealRequest(
                payloadJson: payloadJson,
                serverPublicKeySpkiBase64: pinnedPublicKeySpkiB64,
                routePath: '/api/v1/client/verify',
              )
            : null;
        final res = await _httpClient
            .post(
              Uri.parse(verifyUrl),
              headers: {
                'Content-Type': 'application/json',
                'Accept': 'application/json',
                TransportCryptoBox.headerClientId: TransportCryptoBox.clientHeaderValue,
                if (sealed != null) TransportCryptoBox.headerEncVersion: 'VDLE1',
              },
              body: sealed?.bodyJson ?? payloadJson,
            )
            .timeout(const Duration(seconds: 10));
        if (res.statusCode == 401 || res.statusCode == 403 || res.statusCode == 410) {
          serverRejected = true;
          break;
        }
        if (res.statusCode < 200 || res.statusCode >= 300 || res.body.isEmpty) continue;
        final decoded = TransportCryptoBox.openResponseStrict(
          responseBodyRaw: res.body,
          responseKey: sealed?.responseKey,
          routePath: '/api/v1/client/verify',
        );
        final data = jsonDecode(decoded) as Map<String, dynamic>;
        await _rememberHealthyBase(verifyUrl);
        if (data['verified'] == true) {
          serverVerified = true;
          source = EntitlementSource.storeKit2ServerVerified;
          if (data['expiresAtMs'] is num) {
            resolvedExp = (data['expiresAtMs'] as num).toInt();
          }
          break;
        } else {
          serverRejected = true;
          break;
        }
      } catch (_) {}
    }

    if (serverRejected && !serverVerified) {
      await _handleRevoked('Purchase could not be confirmed');
      return;
    }

    final nowWall = DateTime.now().millisecondsSinceEpoch;
    final exp = resolvedExp ?? (nowWall + 32 * 24 * 60 * 60 * 1000);
    await _persistAndActivate(
      EntitlementRecord(
        productId: tx.productId,
        source: source,
        isLifetime: false,
        purchaseTokenHash: TransportCryptoBox.sha256Hex(Uint8List.fromList(utf8.encode(jws))),
        orderIdMasked: tx.originalTransactionId.length > 8
            ? tx.originalTransactionId.substring(tx.originalTransactionId.length - 8)
            : tx.originalTransactionId,
        verifiedAtWallMs: nowWall,
        verifiedAtUptimeMs: _uptimeClock.elapsedMilliseconds,
        expiresAtWallMs: exp,
        bundleId: bundleId,
      ),
    );
  }

  Future<void> _restoreCachedPolicy() async {
    final map = await vault.readJson(_vaultPolicyFile, _vaultAad);
    if (map == null) return;
    _remotePolicy = RemoteControlPolicy.fromJson(map).sanitizeForChannel(channel);
    notifyListeners();
  }

  Future<void> _restoreEntitlementVault() async {
    final map = await vault.readJson(_vaultEntitlementFile, _vaultAad);
    if (map == null) {
      _entitlementState = const EntitlementFree();
      notifyListeners();
      return;
    }
    final record = EntitlementRecord.fromJson(map);
    if (record.bundleId != bundleId) {
      await vault.delete(_vaultEntitlementFile);
      _entitlementState = const EntitlementRevoked('Access verification failed');
      notifyListeners();
      return;
    }
    final status = ClockGuard.evaluate(
      record: record,
      nowWallMs: DateTime.now().millisecondsSinceEpoch,
      nowUptimeMs: _uptimeClock.elapsedMilliseconds,
      offlineGraceMs: _remotePolicy.offlineGraceMs,
    );
    switch (status) {
      case ClockValid(:final inOfflineGrace):
        _entitlementState = EntitlementPro(
          productId: record.productId,
          source: record.source,
          isLifetime: record.isLifetime,
          verifiedAtMs: record.verifiedAtWallMs,
          expiresAtMs: record.expiresAtWallMs,
          isInOfflineGrace: inOfflineGrace,
          orderIdMasked: record.orderIdMasked,
          allowedFeatures: record.allowedFeatures,
          tier: ProProductIds.tierForProduct(record.productId),
        );
      case ClockTampered():
      case ClockGraceExpired():
        _entitlementState = const EntitlementFree();
      case ClockExpired():
        await vault.delete(_vaultEntitlementFile);
        _entitlementState = const EntitlementFree();
    }
    notifyListeners();
  }

  Future<void> _persistAndActivate(
    EntitlementRecord record, {
    bool emitNotice = true,
  }) async {
    await vault.writeJson(_vaultEntitlementFile, record.toJson(), _vaultAad);
    final tier = ProProductIds.tierForProduct(record.productId);
    _entitlementState = EntitlementPro(
      productId: record.productId,
      source: record.source,
      isLifetime: record.isLifetime,
      verifiedAtMs: record.verifiedAtWallMs,
      expiresAtMs: record.expiresAtWallMs,
      isInOfflineGrace: false,
      orderIdMasked: record.orderIdMasked,
      allowedFeatures: record.allowedFeatures,
      tier: tier,
    );
    if (emitNotice) {
      _billingNotice = BillingNoticeActivated(
        productId: record.productId,
        tier: tier,
        viaVipGrant: record.source == EntitlementSource.adminVipGrant,
      );
    }
    notifyListeners();
  }

  Future<void> _handleRevoked(String reason, {bool emitNotice = true}) async {
    await vault.delete(_vaultEntitlementFile);
    _entitlementState = EntitlementRevoked(reason);
    if (emitNotice) {
      _billingNotice = BillingNoticeRevoked(reason);
    }
    notifyListeners();
  }
}
