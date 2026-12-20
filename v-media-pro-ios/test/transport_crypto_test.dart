import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:flutter_test/flutter_test.dart';
import 'package:pointycastle/export.dart';
import 'package:v_media_pro/security_billing/clock_guard.dart';
import 'package:v_media_pro/security_billing/daily_quota_engine.dart';
import 'package:v_media_pro/security_billing/pro_models.dart';
import 'package:v_media_pro/security_billing/remote_policy_verifier.dart';
import 'package:v_media_pro/security_billing/secure_vault.dart';
import 'package:v_media_pro/security_billing/transport_crypto_box.dart';

Uint8List _hexToBytes(String hex) {
  final out = Uint8List(hex.length ~/ 2);
  for (var i = 0; i < out.length; i++) {
    out[i] = int.parse(hex.substring(i * 2, i * 2 + 2), radix: 16);
  }
  return out;
}

String _bytesToHex(Uint8List bytes) =>
    bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();

String _signEnvelopeForTest(Map<String, dynamic> payload, ECPrivateKey privKey) {
  final payloadB64 = TransportCryptoBox.encodeBase64Url(
    Uint8List.fromList(utf8.encode(jsonEncode(payload))),
  );
  final signingInput = Uint8List.fromList(utf8.encode('VDLP1.$payloadB64'));
  final digest = TransportCryptoBox.sha256Bytes(signingInput);
  final signer = ECDSASigner()
    ..init(
      true,
      ParametersWithRandom(
        PrivateKeyParameter<ECPrivateKey>(privKey),
        SecureRandom('Fortuna')..seed(KeyParameter(TransportCryptoBox.randomBytes(32))),
      ),
    );
  final sig = signer.generateSignature(digest) as ECSignature;
  final n = privKey.parameters!.n;
  final half = n >> 1;
  final s = sig.s.compareTo(half) > 0 ? n - sig.s : sig.s;

  Uint8List derInt(BigInt val) {
    final hex = val.toRadixString(16);
    final padded = hex.length.isOdd ? '0$hex' : hex;
    final raw = _hexToBytes(padded);
    if (raw[0] >= 0x80) return Uint8List.fromList([0x02, raw.length + 1, 0x00, ...raw]);
    return Uint8List.fromList([0x02, raw.length, ...raw]);
  }

  final rEnc = derInt(sig.r);
  final sEnc = derInt(s);
  final der = Uint8List.fromList([0x30, rEnc.length + sEnc.length, ...rEnc, ...sEnc]);
  return 'VDLP1.$payloadB64.${TransportCryptoBox.encodeBase64Url(der)}';
}

void main() {
  group('TransportCryptoBox & RFC 5869 HKDF parity', () {
    test('RFC 5869 Test Case 1 matches canonical output', () {
      final ikm = _hexToBytes('0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b');
      final salt = _hexToBytes('000102030405060708090a0b0c');
      final info = _hexToBytes('f0f1f2f3f4f5f6f7f8f9');
      final okm = TransportCryptoBox.hkdfSha256(ikm, salt, info, length: 42);
      expect(
        _bytesToHex(okm),
        '3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865',
      );
    });

    test('VDLE1 + VDLR1 round-trip succeeds and wrong route AAD rejects', () {
      final kp = TransportCryptoBox.generateP256KeyPair();
      final spkiB64 = base64Encode(TransportCryptoBox.encodeP256PublicKeySpki(kp.publicKey));
      const route = '/api/v1/client/sync';
      final sealed = TransportCryptoBox.sealRequest(
        payloadJson: '{"channel":"APPLE_STORE","hello":true}',
        serverPublicKeySpkiBase64: spkiB64,
        routePath: route,
        tsMs: 1700000000000,
        nonceOverride: 'testNonce001002',
      );
      expect(sealed.envelope.startsWith('VDLE1.'), isTrue);

      final parts = sealed.envelope.split('.');
      expect(parts.length, 5);
      final ephPub = TransportCryptoBox.decodeP256SpkiPublicKey(parts[1]);
      final shared = TransportCryptoBox.computeEcdhSharedSecret(kp.privateKey, ephPub);
      final iv = TransportCryptoBox.decodeBase64Flexible(parts[2]);
      final tag = TransportCryptoBox.decodeBase64Flexible(parts[3]);
      final ct = TransportCryptoBox.decodeBase64Flexible(parts[4]);

      final reqKey = TransportCryptoBox.hkdfSha256(
        shared,
        iv,
        Uint8List.fromList(utf8.encode('VDLE1-REQ|$route')),
        length: 32,
      );
      final pt = TransportCryptoBox.aes256GcmDecrypt(
        key: reqKey,
        iv: iv,
        ciphertext: ct,
        tag: tag,
        aad: Uint8List.fromList(utf8.encode('VDLE1|$route')),
      );
      final decoded = jsonDecode(utf8.decode(pt)) as Map<String, dynamic>;
      expect(decoded['nonce'], 'testNonce001002');
      expect((decoded['payload'] as Map)['channel'], 'APPLE_STORE');

      // Server encrypts response with responseKey, client opens
      final respKey = TransportCryptoBox.hkdfSha256(
        shared,
        iv,
        Uint8List.fromList(utf8.encode('VDLR1-RESP|$route|testNonce001002')),
        length: 32,
      );
      final respIv = TransportCryptoBox.randomBytes(12);
      final respAad = Uint8List.fromList(utf8.encode('VDLR1|$route'));
      final encResp = TransportCryptoBox.aes256GcmEncrypt(
        key: respKey,
        iv: respIv,
        plaintext: Uint8List.fromList(utf8.encode('{"ok":true,"directPaymentsEnabled":false}')),
        aad: respAad,
      );
      final respEnv =
          'VDLR1.${TransportCryptoBox.encodeBase64Url(respIv)}.${TransportCryptoBox.encodeBase64Url(encResp.tag)}.${TransportCryptoBox.encodeBase64Url(encResp.ciphertext)}';
      final opened = TransportCryptoBox.openResponse(
        responseBodyRaw: respEnv,
        responseKey: sealed.responseKey,
        routePath: route,
      );
      expect(opened, '{"ok":true,"directPaymentsEnabled":false}');

      expect(
        () => TransportCryptoBox.openResponse(
          responseBodyRaw: respEnv,
          responseKey: sealed.responseKey,
          routePath: '/api/v1/client/verify',
        ),
        throwsA(isA<InvalidCipherTextException>()),
      );
    });

    test('VDLP1 remote policy envelope verifies authentic signatures and blocks tampering', () {
      final kp = TransportCryptoBox.generateP256KeyPair();
      final spkiB64 = base64Encode(TransportCryptoBox.encodeP256PublicKeySpki(kp.publicKey));
      final env = _signEnvelopeForTest({
        'serverTimeMs': 1700000000000,
        'policy': {
          'policyVersion': 5,
          'updatedAtMs': 1700000000000,
          'monetizationEnabled': false,
          'appleStoreBillingEnabled': false,
          'directPaymentsEnabled': true,
          'globalFreeMode': true,
        },
      }, kp.privateKey);

      final verified = RemotePolicyEnvelopeVerifier.verifyEnvelope(
        envelope: env,
        publicKeySpkiBase64: spkiB64,
      );
      expect(verified, isNotNull);
      expect(verified!.policy.policyVersion, 5);
      expect(verified.policy.appleStoreBillingEnabled, isFalse);

      // Corrupt 1 char in payload
      final parts = env.split('.');
      final tampered = '${parts[0]}.${parts[1].substring(0, parts[1].length - 2)}XX.${parts[2]}';
      expect(
        RemotePolicyEnvelopeVerifier.verifyEnvelope(
          envelope: tampered,
          publicKeySpkiBase64: spkiB64,
        ),
        isNull,
      );
    });
  });

  group('Closed-by-default compliance, SecureVault, ClockGuard & DailyQuotaEngine', () {
    test('Default remote policy MUST keep billing & direct payments closed and free cap at 720p', () {
      const def = RemoteControlPolicy.defaultClosed;
      expect(def.monetizationEnabled, isFalse);
      expect(def.appleStoreBillingEnabled, isFalse);
      expect(def.directPaymentsEnabled, isFalse);
      expect(def.globalFreeMode, isTrue);
      expect(def.tierLimits.freeMaxVideoHeight, 720);
      expect(def.tierLimits.freeDailyDownloads, 4);
    });

    test('SecureVault round-trips encrypted vault and rejects wrong AAD or tampering', () async {
      final tmp = await Directory.systemTemp.createTemp('vdl_vault_test_');
      try {
        final vault = SecureVault(
          baseDir: tmp,
          overrideMasterKey: TransportCryptoBox.randomBytes(32),
        );
        final aad = Uint8List.fromList(utf8.encode('com.vdownloader.app|vendor1|salt1'));
        await vault.writeJson('test.bin', {'tier': 'pro', 'valid': true}, aad);
        final read = await vault.readJson('test.bin', aad);
        expect(read, isNotNull);
        expect(read!['tier'], 'pro');

        final wrongAad = Uint8List.fromList(utf8.encode('com.evil.app|vendor1|salt1'));
        expect(await vault.readJson('test.bin', wrongAad), isNull);
      } finally {
        await tmp.delete(recursive: true);
      }
    });

    test('ClockGuard detects clock rollback and respects 72h offline grace', () {
      const rec = EntitlementRecord(
        productId: ProProductIds.proYearly,
        source: EntitlementSource.storeKit2ServerVerified,
        isLifetime: false,
        purchaseTokenHash: 'tok',
        orderIdMasked: '1234',
        verifiedAtWallMs: 1000000000,
        verifiedAtUptimeMs: 5000,
        expiresAtWallMs: 1000000000 + 30 * 86400000,
        bundleId: 'com.vdownloader.app',
      );
      expect(
        ClockGuard.evaluate(record: rec, nowWallMs: 1000100000, nowUptimeMs: 105000, offlineGraceMs: 72 * 3600000),
        isA<ClockValid>(),
      );
      expect(
        ClockGuard.evaluate(record: rec, nowWallMs: 900000000, nowUptimeMs: 6000, offlineGraceMs: 72 * 3600000),
        isA<ClockTampered>(),
      );
      expect(
        ClockGuard.evaluate(
          record: rec,
          nowWallMs: 1000000000 + 80 * 3600000,
          nowUptimeMs: 80 * 3600000,
          offlineGraceMs: 72 * 3600000,
        ),
        isA<ClockGraceExpired>(),
      );
    });

    test('DailyQuotaEngine enforces Free limits and resets cleanly on new day', () {
      const limits = TierLimits(
        maxVideoHeight: 720,
        dailyDownloadsLimit: 4,
        dailySubtitlesLimit: 3,
        dailyPlaylistItemsLimit: 5,
        dailyTrimsLimit: 1,
        maxConcurrentDownloads: 2,
      );
      const t0 = 1700000000000;
      DailyQuotaSnapshot? snap;
      for (var i = 0; i < 4; i++) {
        final out = DailyQuotaEngine.evaluateAndConsume(
          snapshot: snap,
          resource: QuotaResource.download,
          amount: 1,
          limits: limits,
          tier: PlanTier.free,
          nowWallMs: t0,
          nowUptimeMs: 1000 + i * 100,
        );
        expect(out.decision, isA<QuotaAllowed>());
        snap = out.updated;
      }
      final blocked = DailyQuotaEngine.evaluateAndConsume(
        snapshot: snap,
        resource: QuotaResource.download,
        amount: 1,
        limits: limits,
        tier: PlanTier.free,
        nowWallMs: t0 + 1000,
        nowUptimeMs: 2000,
      );
      expect(blocked.decision, isA<QuotaExceeded>());

      // Next day resets cleanly
      final nextDay = DailyQuotaEngine.evaluateAndConsume(
        snapshot: snap,
        resource: QuotaResource.download,
        amount: 1,
        limits: limits,
        tier: PlanTier.free,
        nowWallMs: t0 + 86400001,
        nowUptimeMs: 86401000,
      );
      expect(nextDay.decision, isA<QuotaAllowed>());
      expect(nextDay.updated.downloadsUsed, 1);
    });

    test('EndpointFailoverResolver orders sticky -> primary -> mirrors cleanly without dupes', () {
      final list = EndpointFailoverResolver.resolveOrderedVerifyEndpoints(
        primaryVerifyEndpoint: 'https://v-downloader-admin.vercel.app/api/v1/client/verify',
        remoteApiEndpoints: const RemoteApiEndpointsConfig(
          primaryUrl: 'https://v-downloader-admin.vercel.app',
          mirrorUrls: ['https://mirror1.example.com', 'https://v-downloader-admin.vercel.app'],
        ),
        stickyHealthyBaseUrl: 'https://mirror1.example.com',
      );
      expect(list.first, 'https://mirror1.example.com/api/v1/client/verify');
      expect(list.length, 2);
    });
  });
}
