import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:vdl_ios_native/vdl_ios_native.dart';
import 'transport_crypto_box.dart';

/// Keychain-backed AES-256-GCM + device-bound AAD vault for sensitive entitlement,
/// remote control policy, and daily quota state on iOS.
class SecureVault {
  SecureVault({
    required this.baseDir,
    this.overrideMasterKey,
  });

  final Directory baseDir;
  final Uint8List? overrideMasterKey;

  static const String _keychainMasterKeyName = 'vdl_ios_vault_master_v1';
  Uint8List? _cachedKey;

  Future<Uint8List> _getOrCreateMasterKey() async {
    if (overrideMasterKey != null) return overrideMasterKey!;
    if (_cachedKey != null) return _cachedKey!;

    final fromKeychain = await VdlIosNative.keychainRead(_keychainMasterKeyName);
    if (fromKeychain != null && fromKeychain.isNotEmpty) {
      try {
        final raw = TransportCryptoBox.decodeBase64Flexible(fromKeychain);
        if (raw.length == 32) {
          _cachedKey = raw;
          return raw;
        }
      } catch (_) {}
    }

    final fresh = TransportCryptoBox.randomBytes(32);
    await VdlIosNative.keychainWrite(
      _keychainMasterKeyName,
      TransportCryptoBox.encodeBase64Url(fresh),
    );
    _cachedKey = fresh;
    return fresh;
  }

  Future<void> writeJson(String fileName, Map<String, dynamic> data, Uint8List aad) async {
    await baseDir.create(recursive: true);
    final key = await _getOrCreateMasterKey();
    final iv = TransportCryptoBox.randomBytes(12);
    final plaintext = Uint8List.fromList(utf8.encode(jsonEncode(data)));
    final sealed = TransportCryptoBox.aes256GcmEncrypt(
      key: key,
      iv: iv,
      plaintext: plaintext,
      aad: aad,
    );
    final blob = Uint8List(1 + 12 + 16 + sealed.ciphertext.length);
    blob[0] = 1; // vault envelope v1
    blob.setRange(1, 13, iv);
    blob.setRange(13, 29, sealed.tag);
    blob.setRange(29, blob.length, sealed.ciphertext);

    final target = File('${baseDir.path}/$fileName');
    final tmp = File('${baseDir.path}/$fileName.tmp');
    await tmp.writeAsBytes(blob, flush: true);
    if (await target.exists()) await target.delete();
    await tmp.rename(target.path);
  }

  Future<Map<String, dynamic>?> readJson(String fileName, Uint8List aad) async {
    final target = File('${baseDir.path}/$fileName');
    if (!await target.exists()) return null;
    try {
      final blob = await target.readAsBytes();
      if (blob.length < 30 || blob[0] != 1) {
        await delete(fileName);
        return null;
      }
      final key = await _getOrCreateMasterKey();
      final iv = Uint8List.sublistView(blob, 1, 13);
      final tag = Uint8List.sublistView(blob, 13, 29);
      final ct = Uint8List.sublistView(blob, 29);
      final pt = TransportCryptoBox.aes256GcmDecrypt(
        key: key,
        iv: iv,
        ciphertext: ct,
        tag: tag,
        aad: aad,
      );
      return jsonDecode(utf8.decode(pt)) as Map<String, dynamic>;
    } catch (_) {
      await delete(fileName);
      return null;
    }
  }

  Future<void> delete(String fileName) async {
    try {
      final target = File('${baseDir.path}/$fileName');
      if (await target.exists()) await target.delete();
    } catch (_) {}
  }
}
