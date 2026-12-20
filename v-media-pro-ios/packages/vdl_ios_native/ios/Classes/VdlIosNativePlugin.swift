import AVFoundation
import Flutter
import Photos
import Security
import StoreKit
import UIKit

@available(iOS 15.0, *)
@objc(VdlIosNativePlugin)
public class VdlIosNativePlugin: NSObject, FlutterPlugin, FlutterStreamHandler {
  private static let methodChannelName = "vdl_ios_native/methods"
  private static let updatesChannelName = "vdl_ios_native/storekit_updates"
  private static let keychainService = "com.vdownloader.app.vault"

  private var updatesSink: FlutterEventSink?
  private var transactionListenerTask: Task<Void, Never>?

  public static func register(with registrar: FlutterPluginRegistrar) {
    let channel = FlutterMethodChannel(
      name: methodChannelName,
      binaryMessenger: registrar.messenger()
    )
    let eventChannel = FlutterEventChannel(
      name: updatesChannelName,
      binaryMessenger: registrar.messenger()
    )
    let instance = VdlIosNativePlugin()
    registrar.addMethodCallDelegate(instance, channel: channel)
    eventChannel.setStreamHandler(instance)
    instance.startTransactionListener()
  }

  deinit {
    transactionListenerTask?.cancel()
  }

  public func onListen(withArguments arguments: Any?, eventSink events: @escaping FlutterEventSink) -> FlutterError? {
    updatesSink = events
    return nil
  }

  public func onCancel(withArguments arguments: Any?) -> FlutterError? {
    updatesSink = nil
    return nil
  }

  private func startTransactionListener() {
    transactionListenerTask?.cancel()
    transactionListenerTask = Task.detached(priority: .background) { [weak self] in
      for await result in Transaction.updates {
        guard let self = self else { return }
        switch result {
        case .verified(let transaction):
          let payload = Self.serializeTransaction(transaction, jws: result.jwsRepresentation)
          await transaction.finish()
          DispatchQueue.main.async {
            self.updatesSink?(payload)
          }
        case .unverified(_, _):
          break
        }
      }
    }
  }

  public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
    let args = call.arguments as? [String: Any] ?? [:]

    switch call.method {
    case "getVendorIdentifier":
      let vendorId = UIDevice.current.identifierForVendor?.uuidString ?? ""
      result(vendorId)

    case "keychainWrite":
      guard let key = args["key"] as? String, let value = args["value"] as? String else {
        result(FlutterError(code: "INVALID_ARGS", message: "Missing key/value", details: nil))
        return
      }
      result(writeKeychain(key: key, value: value))

    case "keychainRead":
      guard let key = args["key"] as? String else {
        result(nil)
        return
      }
      result(readKeychain(key: key))

    case "keychainDelete":
      guard let key = args["key"] as? String else {
        result(false)
        return
      }
      result(deleteKeychain(key: key))

    case "fetchStoreProducts":
      let ids = args["productIds"] as? [String] ?? []
      Task {
        do {
          let products = try await Product.products(for: ids)
          let mapped: [[String: Any]] = products.map { p in
            var trialDays = 0
            if let intro = p.subscription?.introductoryOffer, intro.paymentMode == .freeTrial {
              let period = intro.period
              let mult: Int
              switch period.unit {
              case .day: mult = 1
              case .week: mult = 7
              case .month: mult = 30
              case .year: mult = 365
              @unknown default: mult = 7
              }
              trialDays = period.value * mult
            }
            return [
              "productId": p.id,
              "displayName": p.displayName,
              "description": p.description,
              "displayPrice": p.displayPrice,
              "isSubscription": p.type == .autoRenewable || p.type == .nonRenewable,
              "trialDays": trialDays,
            ]
          }
          DispatchQueue.main.async { result(mapped) }
        } catch {
          DispatchQueue.main.async {
            result(FlutterError(code: "STOREKIT_CATALOG", message: "Unable to load store plans", details: nil))
          }
        }
      }

    case "purchaseProduct":
      guard let productId = args["productId"] as? String else {
        result(["status": "failed", "message": "Invalid plan selection"])
        return
      }
      let accountTokenStr = args["appAccountToken"] as? String ?? ""
      Task {
        do {
          let products = try await Product.products(for: [productId])
          guard let product = products.first else {
            DispatchQueue.main.async {
              result(["status": "unavailable", "message": "Selected plan is temporarily unavailable."])
            }
            return
          }
          var options: Set<Product.PurchaseOption> = []
          if let uuid = UUID(uuidString: accountTokenStr) {
            options.insert(.appAccountToken(uuid))
          }
          let purchaseResult = try await product.purchase(options: options)
          switch purchaseResult {
          case .success(let verification):
            switch verification {
            case .verified(let transaction):
              let payload = Self.serializeTransaction(transaction, jws: verification.jwsRepresentation)
              await transaction.finish()
              var response = payload
              response["status"] = "purchased"
              DispatchQueue.main.async { result(response) }
            case .unverified(_, _):
              DispatchQueue.main.async {
                result(["status": "failed", "message": "Purchase verification failed"])
              }
            }
          case .userCancelled:
            DispatchQueue.main.async { result(["status": "canceled"]) }
          case .pending:
            DispatchQueue.main.async { result(["status": "pending"]) }
          @unknown default:
            DispatchQueue.main.async {
              result(["status": "failed", "message": "Unable to complete purchase"])
            }
          }
        } catch {
          DispatchQueue.main.async {
            result(["status": "failed", "message": "Unable to complete purchase"])
          }
        }
      }

    case "restorePurchases":
      Task {
        try? await AppStore.sync()
        var activeList: [[String: Any]] = []
        for await entitlement in Transaction.currentEntitlements {
          if case .verified(let transaction) = entitlement {
            if transaction.revocationDate == nil {
              activeList.append(
                Self.serializeTransaction(transaction, jws: entitlement.jwsRepresentation)
              )
            }
          }
        }
        DispatchQueue.main.async { result(activeList) }
      }

    case "manageSubscriptions":
      DispatchQueue.main.async {
        if let scene = UIApplication.shared.connectedScenes.first(where: { $0.activationState == .foregroundActive }) as? UIWindowScene {
          Task {
            try? await AppStore.showManageSubscriptions(in: scene)
            DispatchQueue.main.async { result(true) }
          }
        } else {
          result(false)
        }
      }

    case "saveToPhotos":
      guard let filePath = args["filePath"] as? String else {
        result(false)
        return
      }
      let isVideo = args["isVideo"] as? Bool ?? true
      let fileUrl = URL(fileURLWithPath: filePath)
      guard FileManager.default.fileExists(atPath: fileUrl.path) else {
        result(false)
        return
      }
      PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
        guard status == .authorized || status == .limited else {
          DispatchQueue.main.async { result(false) }
          return
        }
        PHPhotoLibrary.shared().performChanges({
          if isVideo {
            PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: fileUrl)
          } else {
            PHAssetChangeRequest.creationRequestForAssetFromImage(atFileURL: fileUrl)
          }
        }) { success, _ in
          DispatchQueue.main.async { result(success) }
        }
      }

    case "trimMediaNative":
      guard
        let inputPath = args["inputPath"] as? String,
        let outputPath = args["outputPath"] as? String,
        let startSec = args["startSeconds"] as? Double,
        let endSec = args["endSeconds"] as? Double
      else {
        result(["ok": false, "error": "Invalid trim parameters"])
        return
      }
      trimWithAVFoundation(
        inputPath: inputPath,
        outputPath: outputPath,
        startSec: startSec,
        endSec: endSec,
        completion: result
      )

    default:
      result(FlutterMethodNotImplemented)
    }
  }

  private static func serializeTransaction(_ tx: Transaction, jws: String) -> [String: Any] {
    var dict: [String: Any] = [
      "productId": tx.productID,
      "transactionId": String(tx.id),
      "originalTransactionId": String(tx.originalID),
      "purchaseDateMs": Int64(tx.purchaseDate.timeIntervalSince1970 * 1000.0),
      "jwsRepresentation": jws,
      "isRevoked": tx.revocationDate != nil,
    ]
    if let exp = tx.expirationDate {
      dict["expiresAtMs"] = Int64(exp.timeIntervalSince1970 * 1000.0)
    }
    return dict
  }

  private func writeKeychain(key: String, value: String) -> Bool {
    guard let data = value.data(using: .utf8) else { return false }
    let query: [String: Any] = [
      kSecClass as String: kSecClassGenericPassword,
      kSecAttrService as String: Self.keychainService,
      kSecAttrAccount as String: key,
    ]
    SecItemDelete(query as CFDictionary)
    var addQuery = query
    addQuery[kSecValueData as String] = data
    addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
    return SecItemAdd(addQuery as CFDictionary, nil) == errSecSuccess
  }

  private func readKeychain(key: String) -> String? {
    let query: [String: Any] = [
      kSecClass as String: kSecClassGenericPassword,
      kSecAttrService as String: Self.keychainService,
      kSecAttrAccount as String: key,
      kSecReturnData as String: true,
      kSecMatchLimit as String: kSecMatchLimitOne,
    ]
    var item: CFTypeRef?
    let status = SecItemCopyMatching(query as CFDictionary, &item)
    guard status == errSecSuccess, let data = item as? Data else { return nil }
    return String(data: data, encoding: .utf8)
  }

  private func deleteKeychain(key: String) -> Bool {
    let query: [String: Any] = [
      kSecClass as String: kSecClassGenericPassword,
      kSecAttrService as String: Self.keychainService,
      kSecAttrAccount as String: key,
    ]
    let status = SecItemDelete(query as CFDictionary)
    return status == errSecSuccess || status == errSecItemNotFound
  }

  private func trimWithAVFoundation(
    inputPath: String,
    outputPath: String,
    startSec: Double,
    endSec: Double,
    completion: @escaping FlutterResult
  ) {
    let inputUrl = URL(fileURLWithPath: inputPath)
    let outputUrl = URL(fileURLWithPath: outputPath)
    try? FileManager.default.removeItem(at: outputUrl)

    let asset = AVAsset(url: inputUrl)
    let preset = AVAssetExportPresetPassthrough
    guard let exporter = AVAssetExportSession(asset: asset, presetName: preset) else {
      completion(["ok": false, "error": "Unsupported media asset"])
      return
    }
    let ext = outputUrl.pathExtension.lowercased()
    exporter.outputFileType = ext == "m4a" ? .m4a : (ext == "mov" ? .mov : .mp4)
    exporter.outputURL = outputUrl
    exporter.timeRange = CMTimeRange(
      start: CMTime(seconds: max(0.0, startSec), preferredTimescale: 600),
      end: CMTime(seconds: max(startSec + 0.1, endSec), preferredTimescale: 600)
    )
    exporter.exportAsynchronously {
      DispatchQueue.main.async {
        if exporter.status == .completed {
          completion(["ok": true, "outputPath": outputPath])
        } else {
          completion(["ok": false, "error": exporter.error?.localizedDescription ?? "Export failed"])
        }
      }
    }
  }
}
