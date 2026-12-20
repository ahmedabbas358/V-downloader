import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

class StoreKitProductInfo {
  const StoreKitProductInfo({
    required this.productId,
    required this.displayName,
    required this.description,
    required this.displayPrice,
    required this.isSubscription,
    required this.trialDays,
  });

  final String productId;
  final String displayName;
  final String description;
  final String displayPrice;
  final bool isSubscription;
  final int trialDays;

  factory StoreKitProductInfo.fromMap(Map<dynamic, dynamic> map) {
    return StoreKitProductInfo(
      productId: (map['productId'] ?? '').toString(),
      displayName: (map['displayName'] ?? '').toString(),
      description: (map['description'] ?? '').toString(),
      displayPrice: (map['displayPrice'] ?? '').toString(),
      isSubscription: map['isSubscription'] == true,
      trialDays: (map['trialDays'] as num?)?.toInt() ?? 0,
    );
  }
}

class StoreKitTransactionInfo {
  const StoreKitTransactionInfo({
    required this.productId,
    required this.transactionId,
    required this.originalTransactionId,
    required this.purchaseDateMs,
    required this.jwsRepresentation,
    this.expiresAtMs,
    this.isRevoked = false,
  });

  final String productId;
  final String transactionId;
  final String originalTransactionId;
  final int purchaseDateMs;
  final String jwsRepresentation;
  final int? expiresAtMs;
  final bool isRevoked;

  factory StoreKitTransactionInfo.fromMap(Map<dynamic, dynamic> map) {
    return StoreKitTransactionInfo(
      productId: (map['productId'] ?? '').toString(),
      transactionId: (map['transactionId'] ?? '').toString(),
      originalTransactionId: (map['originalTransactionId'] ?? '').toString(),
      purchaseDateMs: (map['purchaseDateMs'] as num?)?.toInt() ?? 0,
      jwsRepresentation: (map['jwsRepresentation'] ?? '').toString(),
      expiresAtMs: (map['expiresAtMs'] as num?)?.toInt(),
      isRevoked: map['isRevoked'] == true,
    );
  }
}

class StoreKitPurchaseResponse {
  const StoreKitPurchaseResponse({
    required this.status,
    this.transaction,
    this.message = '',
  });

  final String status; // purchased | canceled | pending | unavailable | failed
  final StoreKitTransactionInfo? transaction;
  final String message;
}

class VdlIosNative {
  VdlIosNative._();

  static const MethodChannel _methods = MethodChannel('vdl_ios_native/methods');
  static const EventChannel _updates = EventChannel('vdl_ios_native/storekit_updates');

  static bool get _isIosRuntime => !kIsWeb && defaultTargetPlatform == TargetPlatform.iOS;

  static Stream<StoreKitTransactionInfo> transactionUpdates() {
    if (!_isIosRuntime) return const Stream.empty();
    return _updates.receiveBroadcastStream().where((e) => e is Map).map(
          (e) => StoreKitTransactionInfo.fromMap(e as Map<dynamic, dynamic>),
        );
  }

  static Future<String> getVendorIdentifier() async {
    if (!_isIosRuntime) return '';
    try {
      return (await _methods.invokeMethod<String>('getVendorIdentifier')) ?? '';
    } catch (_) {
      return '';
    }
  }

  static Future<bool> keychainWrite(String key, String value) async {
    if (!_isIosRuntime) return false;
    try {
      return (await _methods.invokeMethod<bool>('keychainWrite', {
            'key': key,
            'value': value,
          })) ??
          false;
    } catch (_) {
      return false;
    }
  }

  static Future<String?> keychainRead(String key) async {
    if (!_isIosRuntime) return null;
    try {
      return await _methods.invokeMethod<String>('keychainRead', {'key': key});
    } catch (_) {
      return null;
    }
  }

  static Future<bool> keychainDelete(String key) async {
    if (!_isIosRuntime) return false;
    try {
      return (await _methods.invokeMethod<bool>('keychainDelete', {'key': key})) ?? false;
    } catch (_) {
      return false;
    }
  }

  static Future<List<StoreKitProductInfo>> fetchStoreProducts(List<String> productIds) async {
    if (!_isIosRuntime) return const [];
    try {
      final raw = await _methods.invokeListMethod<dynamic>('fetchStoreProducts', {
        'productIds': productIds,
      });
      return (raw ?? const [])
          .whereType<Map<dynamic, dynamic>>()
          .map(StoreKitProductInfo.fromMap)
          .toList();
    } catch (_) {
      return const [];
    }
  }

  static Future<StoreKitPurchaseResponse> purchaseProduct(
    String productId, {
    String? appAccountToken,
  }) async {
    if (!_isIosRuntime) {
      return const StoreKitPurchaseResponse(
        status: 'unavailable',
        message: 'Store billing is only available on iOS devices.',
      );
    }
    try {
      final map = await _methods.invokeMapMethod<dynamic, dynamic>('purchaseProduct', {
        'productId': productId,
        'appAccountToken': appAccountToken ?? '',
      });
      if (map == null) {
        return const StoreKitPurchaseResponse(
          status: 'failed',
          message: 'Unable to complete purchase',
        );
      }
      final status = (map['status'] ?? 'failed').toString();
      return StoreKitPurchaseResponse(
        status: status,
        transaction: status == 'purchased' ? StoreKitTransactionInfo.fromMap(map) : null,
        message: (map['message'] ?? '').toString(),
      );
    } catch (_) {
      return const StoreKitPurchaseResponse(
        status: 'failed',
        message: 'Unable to complete purchase',
      );
    }
  }

  static Future<List<StoreKitTransactionInfo>> restorePurchases() async {
    if (!_isIosRuntime) return const [];
    try {
      final raw = await _methods.invokeListMethod<dynamic>('restorePurchases');
      return (raw ?? const [])
          .whereType<Map<dynamic, dynamic>>()
          .map(StoreKitTransactionInfo.fromMap)
          .toList();
    } catch (_) {
      return const [];
    }
  }

  static Future<bool> manageSubscriptions() async {
    if (!_isIosRuntime) return false;
    try {
      return (await _methods.invokeMethod<bool>('manageSubscriptions')) ?? false;
    } catch (_) {
      return false;
    }
  }

  static Future<bool> saveToPhotos(String filePath, {bool isVideo = true}) async {
    if (!_isIosRuntime) return false;
    try {
      return (await _methods.invokeMethod<bool>('saveToPhotos', {
            'filePath': filePath,
            'isVideo': isVideo,
          })) ??
          false;
    } catch (_) {
      return false;
    }
  }

  static Future<String?> trimMediaNative({
    required String inputPath,
    required String outputPath,
    required double startSeconds,
    required double endSeconds,
  }) async {
    if (!_isIosRuntime) return null;
    try {
      final map = await _methods.invokeMapMethod<dynamic, dynamic>('trimMediaNative', {
        'inputPath': inputPath,
        'outputPath': outputPath,
        'startSeconds': startSeconds,
        'endSeconds': endSeconds,
      });
      if (map != null && map['ok'] == true) {
        return (map['outputPath'] ?? outputPath).toString();
      }
      return null;
    } catch (_) {
      return null;
    }
  }
}
