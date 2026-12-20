import 'dart:async';
import 'package:vdl_ios_native/vdl_ios_native.dart';

abstract interface class StoreKitDriver {
  Future<List<StoreKitProductInfo>> fetchProducts(List<String> productIds);
  Future<StoreKitPurchaseResponse> purchaseProduct(String productId, {String? appAccountToken});
  Future<List<StoreKitTransactionInfo>> restorePurchases();
  Future<bool> manageSubscriptions();
  Stream<StoreKitTransactionInfo> transactionUpdates();
}

class NativeStoreKitDriver implements StoreKitDriver {
  const NativeStoreKitDriver();

  @override
  Future<List<StoreKitProductInfo>> fetchProducts(List<String> productIds) =>
      VdlIosNative.fetchStoreProducts(productIds);

  @override
  Future<StoreKitPurchaseResponse> purchaseProduct(String productId, {String? appAccountToken}) =>
      VdlIosNative.purchaseProduct(productId, appAccountToken: appAccountToken);

  @override
  Future<List<StoreKitTransactionInfo>> restorePurchases() => VdlIosNative.restorePurchases();

  @override
  Future<bool> manageSubscriptions() => VdlIosNative.manageSubscriptions();

  @override
  Stream<StoreKitTransactionInfo> transactionUpdates() => VdlIosNative.transactionUpdates();
}
