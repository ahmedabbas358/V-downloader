import 'dart:convert';
import 'dart:typed_data';
import 'package:pointycastle/export.dart';
import 'pro_models.dart';
import 'transport_crypto_box.dart';

class RemoteApiEndpointsConfig {
  const RemoteApiEndpointsConfig({
    this.primaryUrl = '',
    this.mirrorUrls = const [],
  });

  final String primaryUrl;
  final List<String> mirrorUrls;

  factory RemoteApiEndpointsConfig.fromJson(Map<String, dynamic>? json) {
    if (json == null) return const RemoteApiEndpointsConfig();
    return RemoteApiEndpointsConfig(
      primaryUrl: (json['primaryUrl'] ?? '').toString(),
      mirrorUrls: (json['mirrorUrls'] as List?)?.map((e) => e.toString()).toList() ?? const [],
    );
  }

  Map<String, dynamic> toJson() => {
        'primaryUrl': primaryUrl,
        'mirrorUrls': mirrorUrls,
      };
}

class RemotePricingDisplay {
  const RemotePricingDisplay({
    this.plusMonthlyUsd = r'$1.49',
    this.plusYearlyUsd = r'$9.99',
    this.proMonthlyUsd = r'$2.99',
    this.proYearlyUsd = r'$19.99',
    this.trialDays = 7,
  });

  final String plusMonthlyUsd;
  final String plusYearlyUsd;
  final String proMonthlyUsd;
  final String proYearlyUsd;
  final int trialDays;

  factory RemotePricingDisplay.fromJson(Map<String, dynamic>? json) {
    if (json == null) return const RemotePricingDisplay();
    return RemotePricingDisplay(
      plusMonthlyUsd: (json['plusMonthlyUsd'] ?? r'$1.49').toString(),
      plusYearlyUsd: (json['plusYearlyUsd'] ?? r'$9.99').toString(),
      proMonthlyUsd: (json['proMonthlyUsd'] ?? r'$2.99').toString(),
      proYearlyUsd: (json['proYearlyUsd'] ?? r'$19.99').toString(),
      trialDays: (json['trialDays'] as num?)?.toInt() ?? 7,
    );
  }

  Map<String, dynamic> toJson() => {
        'plusMonthlyUsd': plusMonthlyUsd,
        'plusYearlyUsd': plusYearlyUsd,
        'proMonthlyUsd': proMonthlyUsd,
        'proYearlyUsd': proYearlyUsd,
        'trialDays': trialDays,
      };
}

class RemoteControlPolicy {
  const RemoteControlPolicy({
    this.policyVersion = 1,
    this.updatedAtMs = 0,
    this.monetizationEnabled = false,
    this.appleStoreBillingEnabled = false,
    this.showProUpgradeUi = false,
    this.directPaymentsEnabled = false,
    this.paymentPhase = 'DIRECT_LOCAL_ONLY',
    this.requireEncryptedTransport = false,
    this.globalFreeMode = true,
    this.offlineGraceHours = 72,
    this.maintenanceMode = false,
    this.maintenanceMessageAr = '',
    this.maintenanceMessageEn = '',
    this.minRequiredVersionCode = 0,
    this.noticeMessageAr = '',
    this.noticeMessageEn = '',
    this.featureGates = const {},
    this.tierLimits = const RemoteTierLimitsConfig(),
    this.pricingDisplay = const RemotePricingDisplay(),
    this.apiEndpoints = const RemoteApiEndpointsConfig(),
  });

  final int policyVersion;
  final int updatedAtMs;
  final bool monetizationEnabled;
  final bool appleStoreBillingEnabled;
  final bool showProUpgradeUi;
  final bool directPaymentsEnabled;
  final String paymentPhase;
  final bool requireEncryptedTransport;
  final bool globalFreeMode;
  final int offlineGraceHours;
  final bool maintenanceMode;
  final String maintenanceMessageAr;
  final String maintenanceMessageEn;
  final int minRequiredVersionCode;
  final String noticeMessageAr;
  final String noticeMessageEn;
  final Map<String, bool> featureGates;
  final RemoteTierLimitsConfig tierLimits;
  final RemotePricingDisplay pricingDisplay;
  final RemoteApiEndpointsConfig apiEndpoints;

  static const RemoteControlPolicy defaultClosed = RemoteControlPolicy();

  int get offlineGraceMs => offlineGraceHours.clamp(1, 720) * 60 * 60 * 1000;

  /// Hard App Store Compliance Invariant: directPaymentsEnabled is ALWAYS false on iOS App Store builds.
  RemoteControlPolicy sanitizeForChannel(BillingChannel channel) =>
      channel == BillingChannel.appleStore ? copyWith(directPaymentsEnabled: false) : this;

  RemoteControlPolicy copyWith({
    bool? directPaymentsEnabled,
    RemoteApiEndpointsConfig? apiEndpoints,
  }) =>
      RemoteControlPolicy(
        policyVersion: policyVersion,
        updatedAtMs: updatedAtMs,
        monetizationEnabled: monetizationEnabled,
        appleStoreBillingEnabled: appleStoreBillingEnabled,
        showProUpgradeUi: showProUpgradeUi,
        directPaymentsEnabled: directPaymentsEnabled ?? this.directPaymentsEnabled,
        paymentPhase: paymentPhase,
        requireEncryptedTransport: requireEncryptedTransport,
        globalFreeMode: globalFreeMode,
        offlineGraceHours: offlineGraceHours,
        maintenanceMode: maintenanceMode,
        maintenanceMessageAr: maintenanceMessageAr,
        maintenanceMessageEn: maintenanceMessageEn,
        minRequiredVersionCode: minRequiredVersionCode,
        noticeMessageAr: noticeMessageAr,
        noticeMessageEn: noticeMessageEn,
        featureGates: featureGates,
        tierLimits: tierLimits,
        pricingDisplay: pricingDisplay,
        apiEndpoints: apiEndpoints ?? this.apiEndpoints,
      );

  factory RemoteControlPolicy.fromJson(Map<String, dynamic> json) {
    final gatesRaw = json['featureGates'] as Map<String, dynamic>? ?? const {};
    return RemoteControlPolicy(
      policyVersion: (json['policyVersion'] as num?)?.toInt() ?? 1,
      updatedAtMs: (json['updatedAtMs'] as num?)?.toInt() ?? 0,
      monetizationEnabled: json['monetizationEnabled'] == true,
      appleStoreBillingEnabled: json['appleStoreBillingEnabled'] == true,
      showProUpgradeUi: json['showProUpgradeUi'] == true,
      directPaymentsEnabled: json['directPaymentsEnabled'] == true,
      paymentPhase: (json['paymentPhase'] ?? 'DIRECT_LOCAL_ONLY').toString(),
      requireEncryptedTransport: json['requireEncryptedTransport'] == true,
      globalFreeMode: json['globalFreeMode'] != false,
      offlineGraceHours: (json['offlineGraceHours'] as num?)?.toInt() ?? 72,
      maintenanceMode: json['maintenanceMode'] == true,
      maintenanceMessageAr: (json['maintenanceMessageAr'] ?? '').toString(),
      maintenanceMessageEn: (json['maintenanceMessageEn'] ?? '').toString(),
      minRequiredVersionCode: (json['minRequiredVersionCode'] as num?)?.toInt() ?? 0,
      noticeMessageAr: (json['noticeMessageAr'] ?? '').toString(),
      noticeMessageEn: (json['noticeMessageEn'] ?? '').toString(),
      featureGates: gatesRaw.map((k, v) => MapEntry(k, v == true)),
      tierLimits: RemoteTierLimitsConfig.fromJson(json['tierLimits'] as Map<String, dynamic>?),
      pricingDisplay: RemotePricingDisplay.fromJson(json['pricingDisplay'] as Map<String, dynamic>?),
      apiEndpoints: RemoteApiEndpointsConfig.fromJson(json['apiEndpoints'] as Map<String, dynamic>?),
    );
  }

  Map<String, dynamic> toJson() => {
        'policyVersion': policyVersion,
        'updatedAtMs': updatedAtMs,
        'monetizationEnabled': monetizationEnabled,
        'appleStoreBillingEnabled': appleStoreBillingEnabled,
        'showProUpgradeUi': showProUpgradeUi,
        'directPaymentsEnabled': directPaymentsEnabled,
        'paymentPhase': paymentPhase,
        'requireEncryptedTransport': requireEncryptedTransport,
        'globalFreeMode': globalFreeMode,
        'offlineGraceHours': offlineGraceHours,
        'maintenanceMode': maintenanceMode,
        'maintenanceMessageAr': maintenanceMessageAr,
        'maintenanceMessageEn': maintenanceMessageEn,
        'minRequiredVersionCode': minRequiredVersionCode,
        'noticeMessageAr': noticeMessageAr,
        'noticeMessageEn': noticeMessageEn,
        'featureGates': featureGates,
        'tierLimits': tierLimits.toJson(),
        'pricingDisplay': pricingDisplay.toJson(),
        'apiEndpoints': apiEndpoints.toJson(),
      };
}

class RemoteVipGrantPayload {
  const RemoteVipGrantPayload({
    this.active = false,
    this.grantId = '',
    this.isLifetime = false,
    this.expiresAtMs,
    this.allowedFeatures = const [],
    this.label = '',
    this.tier = 'PRO',
  });

  final bool active;
  final String grantId;
  final bool isLifetime;
  final int? expiresAtMs;
  final List<String> allowedFeatures;
  final String label;
  final String tier;

  factory RemoteVipGrantPayload.fromJson(Map<String, dynamic> json) => RemoteVipGrantPayload(
        active: json['active'] == true,
        grantId: (json['grantId'] ?? '').toString(),
        isLifetime: json['isLifetime'] == true,
        expiresAtMs: (json['expiresAtMs'] as num?)?.toInt(),
        allowedFeatures: (json['allowedFeatures'] as List?)?.map((e) => e.toString()).toList() ?? const [],
        label: (json['label'] ?? '').toString(),
        tier: (json['tier'] ?? 'PRO').toString(),
      );
}

class RemoteSubscriptionGrantPayload {
  const RemoteSubscriptionGrantPayload({
    this.subscriptionId = '',
    this.productId = '',
    this.provider = '',
    this.status = '',
    this.expiresAtMs,
    this.updatedAtMs = 0,
  });

  final String subscriptionId;
  final String productId;
  final String provider;
  final String status;
  final int? expiresAtMs;
  final int updatedAtMs;

  factory RemoteSubscriptionGrantPayload.fromJson(Map<String, dynamic> json) =>
      RemoteSubscriptionGrantPayload(
        subscriptionId: (json['subscriptionId'] ?? '').toString(),
        productId: (json['productId'] ?? '').toString(),
        provider: (json['provider'] ?? '').toString(),
        status: (json['status'] ?? '').toString(),
        expiresAtMs: (json['expiresAtMs'] as num?)?.toInt(),
        updatedAtMs: (json['updatedAtMs'] as num?)?.toInt() ?? 0,
      );
}

class RemoteRevocationPayload {
  const RemoteRevocationPayload({
    this.isRevoked = false,
    this.reason = '',
    this.revokedAtMs = 0,
  });

  final bool isRevoked;
  final String reason;
  final int revokedAtMs;

  factory RemoteRevocationPayload.fromJson(Map<String, dynamic> json) => RemoteRevocationPayload(
        isRevoked: json['isRevoked'] == true,
        reason: (json['reason'] ?? '').toString(),
        revokedAtMs: (json['revokedAtMs'] as num?)?.toInt() ?? 0,
      );
}

class ClientSyncPayload {
  const ClientSyncPayload({
    required this.policy,
    required this.serverTimeMs,
    this.vipGrant,
    this.subscriptionGrant,
    this.revoked,
    this.apiEndpoints,
  });

  final RemoteControlPolicy policy;
  final int serverTimeMs;
  final RemoteVipGrantPayload? vipGrant;
  final RemoteSubscriptionGrantPayload? subscriptionGrant;
  final RemoteRevocationPayload? revoked;
  final RemoteApiEndpointsConfig? apiEndpoints;

  factory ClientSyncPayload.fromJson(Map<String, dynamic> json) => ClientSyncPayload(
        policy: RemoteControlPolicy.fromJson(json['policy'] as Map<String, dynamic>? ?? const {}),
        serverTimeMs: (json['serverTimeMs'] as num?)?.toInt() ?? 0,
        vipGrant: json['vipGrant'] is Map<String, dynamic>
            ? RemoteVipGrantPayload.fromJson(json['vipGrant'] as Map<String, dynamic>)
            : null,
        subscriptionGrant: json['subscriptionGrant'] is Map<String, dynamic>
            ? RemoteSubscriptionGrantPayload.fromJson(
                json['subscriptionGrant'] as Map<String, dynamic>,
              )
            : null,
        revoked: json['revoked'] is Map<String, dynamic>
            ? RemoteRevocationPayload.fromJson(json['revoked'] as Map<String, dynamic>)
            : null,
        apiEndpoints: json['apiEndpoints'] is Map<String, dynamic>
            ? RemoteApiEndpointsConfig.fromJson(json['apiEndpoints'] as Map<String, dynamic>)
            : null,
      );
}

/// Pure-Dart cryptographic verifier for `VDLP1.<b64url(json)>.<b64url(derSig)>`
/// signed by Admin Control Panel with ECDSA P-256 (`SHA256withECDSA`).
class RemotePolicyEnvelopeVerifier {
  RemotePolicyEnvelopeVerifier._();

  static const String _prefix = 'VDLP1';

  static ClientSyncPayload? verifyEnvelope({
    required String envelope,
    required String publicKeySpkiBase64,
  }) {
    if (publicKeySpkiBase64.trim().isEmpty) return null;
    final parts = envelope.trim().split('.');
    if (parts.length != 3 || parts[0] != _prefix) return null;

    try {
      final payloadBytes = TransportCryptoBox.decodeBase64Flexible(parts[1]);
      final sigDer = TransportCryptoBox.decodeBase64Flexible(parts[2]);
      final pubKey = TransportCryptoBox.decodeP256SpkiPublicKey(publicKeySpkiBase64);

      final signingInput = Uint8List.fromList(utf8.encode('${parts[0]}.${parts[1]}'));
      if (!_verifyEcdsaSha256Der(pubKey, signingInput, sigDer)) {
        return null;
      }
      final map = jsonDecode(utf8.decode(payloadBytes)) as Map<String, dynamic>;
      return ClientSyncPayload.fromJson(map);
    } catch (_) {
      return null;
    }
  }

  static bool _verifyEcdsaSha256Der(ECPublicKey pubKey, Uint8List message, Uint8List derSig) {
    final parsed = _decodeDerSignature(derSig);
    if (parsed == null) return false;
    final digest = TransportCryptoBox.sha256Bytes(message);
    final signer = ECDSASigner()..init(false, PublicKeyParameter<ECPublicKey>(pubKey));
    return signer.verifySignature(digest, ECSignature(parsed.$1, parsed.$2));
  }

  static (BigInt, BigInt)? _decodeDerSignature(Uint8List der) {
    var pos = 0;
    if (der.length < 8 || der[pos++] != 0x30) return null;
    var seqLen = der[pos++];
    if ((seqLen & 0x80) != 0) {
      final numBytes = seqLen & 0x7F;
      if (numBytes == 0 || pos + numBytes > der.length) return null;
      seqLen = 0;
      for (var i = 0; i < numBytes; i++) {
        seqLen = (seqLen << 8) | der[pos++];
      }
    }
    if (pos + seqLen > der.length) return null;

    BigInt? readInt() {
      if (pos + 2 > der.length || der[pos++] != 0x02) return null;
      final len = der[pos++];
      if (len <= 0 || pos + len > der.length) return null;
      var v = BigInt.zero;
      for (var i = 0; i < len; i++) {
        v = (v << 8) | BigInt.from(der[pos++]);
      }
      return v;
    }

    final r = readInt();
    final s = readInt();
    if (r == null || s == null || r <= BigInt.zero || s <= BigInt.zero) return null;
    return (r, s);
  }

  static String formatSupportDeviceId(String installIdHash) {
    final hex = installIdHash.replaceAll(RegExp(r'[^a-zA-Z0-9]'), '').toUpperCase();
    if (hex.length < 12) return 'VDL-UNSET';
    return 'VDL-${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}';
  }
}

class EndpointFailoverResolver {
  EndpointFailoverResolver._();

  static String toBaseOrigin(String endpointOrUrl) {
    final clean = endpointOrUrl.trim().replaceAll(RegExp(r'/+$'), '');
    if (!clean.toLowerCase().startsWith('https://')) return '';
    for (final suffix in ['/api/v1/client/verify', '/api/v1/client/sync', '/api/v1/client/checkout']) {
      if (clean.endsWith(suffix)) {
        return clean.substring(0, clean.length - suffix.length);
      }
    }
    return clean;
  }

  static String toVerifyEndpoint(String originOrUrl) {
    final origin = toBaseOrigin(originOrUrl);
    return origin.isEmpty ? '' : '$origin/api/v1/client/verify';
  }

  static String toSyncEndpoint(String originOrUrl) {
    final origin = toBaseOrigin(originOrUrl);
    return origin.isEmpty ? '' : '$origin/api/v1/client/sync';
  }

  static List<String> resolveOrderedVerifyEndpoints({
    required String primaryVerifyEndpoint,
    String backupEndpointsCsv = '',
    RemoteApiEndpointsConfig? remoteApiEndpoints,
    String? stickyHealthyBaseUrl,
  }) {
    final ordered = <String>{};
    void addCandidate(String? raw) {
      if (raw == null || raw.isEmpty) return;
      final v = toVerifyEndpoint(raw);
      if (v.isNotEmpty) ordered.add(v);
    }

    addCandidate(stickyHealthyBaseUrl);
    addCandidate(remoteApiEndpoints?.primaryUrl);
    if (remoteApiEndpoints != null) {
      for (final m in remoteApiEndpoints.mirrorUrls) {
        addCandidate(m);
      }
    }
    addCandidate(primaryVerifyEndpoint);
    for (final item in backupEndpointsCsv.split(RegExp(r'[,;\n]'))) {
      addCandidate(item);
    }
    return ordered.toList();
  }
}
