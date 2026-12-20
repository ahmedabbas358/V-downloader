import 'dart:convert';
import 'dart:math';
import 'dart:typed_data';
import 'package:crypto/crypto.dart' as std_crypto;
import 'package:pointycastle/export.dart';

/// Pure-Dart hybrid end-to-end transport encryption box (`VDLE1` / `VDLR1`)
/// matching `admin-panel/src/lib/transportCrypto.ts` bit-for-bit:
///
/// - Ephemeral ECDH P-256 (`secp256r1`) key agreement per request
/// - RFC 5869 HKDF-SHA256 key derivation (`VDLE1-REQ|route` & `VDLR1-RESP|route|nonce`)
/// - AES-256-GCM authenticated encryption (12-byte IV, 16-byte tag) with route AAD
/// - Timestamp + cryptographic nonce inside encrypted request body
class TransportCryptoBox {
  TransportCryptoBox._();

  static const String headerClientId = 'X-VDL-Client';
  static const String clientHeaderValue = 'v3';
  static const String headerEncVersion = 'X-VDL-Enc';

  static const String _reqPrefix = 'VDLE1';
  static const String _respPrefix = 'VDLR1';
  static const int _gcmIvBytes = 12;
  static const int _gcmTagBits = 128;
  static const int _nonceBytes = 16;

  /// Fixed ASN.1 X.509 SPKI DER header for uncompressed EC P-256 (`prime256v1`).
  static final Uint8List _p256SpkiPrefix = Uint8List.fromList([
    0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x02, 0x01,
    0x06, 0x08, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00,
  ]);

  static final Random _rng = Random.secure();

  static Uint8List randomBytes(int length) {
    final out = Uint8List(length);
    for (var i = 0; i < length; i++) {
      out[i] = _rng.nextInt(256);
    }
    return out;
  }

  static String encodeBase64Url(Uint8List bytes) =>
      base64UrlEncode(bytes).replaceAll('=', '');

  static Uint8List decodeBase64Flexible(String input) {
    final clean = input
        .trim()
        .replaceAll('-', '+')
        .replaceAll('_', '/')
        .replaceAll(RegExp(r'\s+'), '');
    final padLen = (4 - (clean.length % 4)) % 4;
    return base64Decode(clean + ('=' * padLen));
  }

  static Uint8List sha256Bytes(Uint8List input) =>
      Uint8List.fromList(std_crypto.sha256.convert(input).bytes);

  static String sha256Hex(Uint8List input) =>
      std_crypto.sha256.convert(input).toString();

  /// Pure RFC 5869 HKDF-SHA256 (bit-for-bit parity with Node.js & Kotlin).
  static Uint8List hkdfSha256(
    Uint8List ikm,
    Uint8List salt,
    Uint8List info, {
    int length = 32,
  }) {
    final effectiveSalt = salt.isNotEmpty ? salt : Uint8List(32);
    final prk = Uint8List.fromList(
      std_crypto.Hmac(std_crypto.sha256, effectiveSalt).convert(ikm).bytes,
    );

    final out = BytesBuilder(copy: false);
    var prev = Uint8List(0);
    var counter = 1;
    while (out.length < length) {
      final hmacInput = BytesBuilder(copy: false)
        ..add(prev)
        ..add(info)
        ..addByte(counter);
      prev = Uint8List.fromList(
        std_crypto.Hmac(std_crypto.sha256, prk).convert(hmacInput.toBytes()).bytes,
      );
      out.add(prev);
      counter++;
    }
    return Uint8List.fromList(out.toBytes().sublist(0, length));
  }

  static ECPublicKey decodeP256SpkiPublicKey(String spkiBase64) {
    final clean = spkiBase64
        .replaceAll('-----BEGIN PUBLIC KEY-----', '')
        .replaceAll('-----END PUBLIC KEY-----', '')
        .replaceAll(RegExp(r'\s+'), '');
    final der = decodeBase64Flexible(clean);
    Uint8List pointBytes;
    if (der.length == 91 && _startsWithSpkiPrefix(der)) {
      pointBytes = Uint8List.sublistView(der, 26);
    } else if (der.length == 65 && der[0] == 0x04) {
      pointBytes = der;
    } else {
      throw ArgumentError('Unsupported P-256 SPKI length: ${der.length}');
    }
    final domain = ECCurve_secp256r1();
    final point = domain.curve.decodePoint(pointBytes);
    if (point == null) throw ArgumentError('Invalid EC point');
    return ECPublicKey(point, domain);
  }

  static Uint8List encodeP256PublicKeySpki(ECPublicKey pubKey) {
    final q = pubKey.Q;
    if (q == null) throw ArgumentError('Missing EC Q point');
    final encodedPoint = q.getEncoded(false); // 65 bytes (0x04 + X32 + Y32)
    final out = Uint8List(_p256SpkiPrefix.length + encodedPoint.length);
    out.setRange(0, _p256SpkiPrefix.length, _p256SpkiPrefix);
    out.setRange(_p256SpkiPrefix.length, out.length, encodedPoint);
    return out;
  }

  static bool _startsWithSpkiPrefix(Uint8List der) {
    if (der.length < _p256SpkiPrefix.length) return false;
    for (var i = 0; i < _p256SpkiPrefix.length; i++) {
      if (der[i] != _p256SpkiPrefix[i]) return false;
    }
    return true;
  }

  static SecureRandom _fortunaRandom() {
    final fortuna = FortunaRandom();
    fortuna.seed(KeyParameter(randomBytes(32)));
    return fortuna;
  }

  static AsymmetricKeyPair<ECPublicKey, ECPrivateKey> generateP256KeyPair() {
    final domain = ECCurve_secp256r1();
    final gen = ECKeyGenerator()
      ..init(ParametersWithRandom(ECKeyGeneratorParameters(domain), _fortunaRandom()));
    final pair = gen.generateKeyPair();
    return AsymmetricKeyPair<ECPublicKey, ECPrivateKey>(
      pair.publicKey,
      pair.privateKey,
    );
  }

  static Uint8List computeEcdhSharedSecret(ECPrivateKey priv, ECPublicKey pub) {
    final agreement = ECDHBasicAgreement()..init(priv);
    final big = agreement.calculateAgreement(pub);
    return bigIntToFixedBytes(big, 32);
  }

  static Uint8List bigIntToFixedBytes(BigInt value, int size) {
    final out = Uint8List(size);
    var v = value;
    for (var i = size - 1; i >= 0; i--) {
      out[i] = (v & BigInt.from(0xff)).toInt();
      v >>= 8;
    }
    return out;
  }

  static ({Uint8List ciphertext, Uint8List tag}) aes256GcmEncrypt({
    required Uint8List key,
    required Uint8List iv,
    required Uint8List plaintext,
    required Uint8List aad,
  }) {
    final cipher = GCMBlockCipher(AESEngine())
      ..init(true, AEADParameters(KeyParameter(key), _gcmTagBits, iv, aad));
    final out = cipher.process(plaintext);
    final ctLen = out.length - 16;
    return (
      ciphertext: Uint8List.sublistView(out, 0, ctLen),
      tag: Uint8List.sublistView(out, ctLen),
    );
  }

  static Uint8List aes256GcmDecrypt({
    required Uint8List key,
    required Uint8List iv,
    required Uint8List ciphertext,
    required Uint8List tag,
    required Uint8List aad,
  }) {
    final combined = Uint8List(ciphertext.length + tag.length)
      ..setRange(0, ciphertext.length, ciphertext)
      ..setRange(ciphertext.length, ciphertext.length + tag.length, tag);
    final cipher = GCMBlockCipher(AESEngine())
      ..init(false, AEADParameters(KeyParameter(key), _gcmTagBits, iv, aad));
    return cipher.process(combined);
  }

  static SealedTransportRequest sealRequest({
    required String payloadJson,
    required String serverPublicKeySpkiBase64,
    required String routePath,
    int? tsMs,
    String? nonceOverride,
  }) {
    if (serverPublicKeySpkiBase64.trim().isEmpty) {
      throw StateError('Server public key is required');
    }
    final serverPub = decodeP256SpkiPublicKey(serverPublicKeySpkiBase64);
    final ephPair = generateP256KeyPair();
    final sharedSecret = computeEcdhSharedSecret(ephPair.privateKey, serverPub);
    final iv = randomBytes(_gcmIvBytes);
    final nonce = (nonceOverride != null && nonceOverride.length >= 12)
        ? nonceOverride
        : encodeBase64Url(randomBytes(_nonceBytes));
    final ts = tsMs ?? DateTime.now().millisecondsSinceEpoch;

    final reqKey = hkdfSha256(
      sharedSecret,
      iv,
      Uint8List.fromList(utf8.encode('$_reqPrefix-REQ|$routePath')),
    );
    final responseKey = hkdfSha256(
      sharedSecret,
      iv,
      Uint8List.fromList(utf8.encode('$_respPrefix-RESP|$routePath|$nonce')),
    );

    final innerPlaintext = Uint8List.fromList(
      utf8.encode('{"ts":$ts,"nonce":"$nonce","payload":$payloadJson}'),
    );
    final sealed = aes256GcmEncrypt(
      key: reqKey,
      iv: iv,
      plaintext: innerPlaintext,
      aad: Uint8List.fromList(utf8.encode('$_reqPrefix|$routePath')),
    );
    final ephSpki = encodeP256PublicKeySpki(ephPair.publicKey);
    final envelope = [
      _reqPrefix,
      encodeBase64Url(ephSpki),
      encodeBase64Url(iv),
      encodeBase64Url(sealed.tag),
      encodeBase64Url(sealed.ciphertext),
    ].join('.');

    return SealedTransportRequest(
      envelope: envelope,
      bodyJson: jsonEncode({'e': envelope}),
      responseKey: responseKey,
      nonce: nonce,
    );
  }

  static String openResponse({
    required String responseBodyRaw,
    required Uint8List responseKey,
    required String routePath,
  }) {
    final trimmed = responseBodyRaw.trim();
    final String envelope;
    if (trimmed.startsWith('$_respPrefix.')) {
      envelope = trimmed;
    } else {
      final map = jsonDecode(trimmed) as Map<String, dynamic>;
      envelope = (map['r'] ?? '').toString().trim();
    }
    final parts = envelope.split('.');
    if (parts.length != 4 || parts[0] != _respPrefix) {
      throw const FormatException('Malformed VDLR1 envelope');
    }
    final iv = decodeBase64Flexible(parts[1]);
    final tag = decodeBase64Flexible(parts[2]);
    final ct = decodeBase64Flexible(parts[3]);
    if (iv.length != _gcmIvBytes || tag.length != 16) {
      throw const FormatException('Invalid VDLR1 parameters');
    }
    final pt = aes256GcmDecrypt(
      key: responseKey,
      iv: iv,
      ciphertext: ct,
      tag: tag,
      aad: Uint8List.fromList(utf8.encode('$_respPrefix|$routePath')),
    );
    return utf8.decode(pt);
  }

  static String openResponseStrict({
    required String responseBodyRaw,
    required Uint8List? responseKey,
    required String routePath,
  }) {
    if (responseKey == null) return responseBodyRaw;
    return openResponse(
      responseBodyRaw: responseBodyRaw,
      responseKey: responseKey,
      routePath: routePath,
    );
  }
}

class SealedTransportRequest {
  const SealedTransportRequest({
    required this.envelope,
    required this.bodyJson,
    required this.responseKey,
    required this.nonce,
  });

  final String envelope;
  final String bodyJson;
  final Uint8List responseKey;
  final String nonce;
}
