import { z } from "zod";
import { clientOpaqueJsonError, sanitizeClientErrorText } from "@/lib/clientErrors";
import { sha256Hex } from "@/lib/crypto";
import { verifyGooglePlayPurchase } from "@/lib/googlePlay";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import {
  createOrUpsertSubscription,
  getClientVerifyBundle,
  getRemoteControlPolicy,
  recordAuditEvent,
} from "@/lib/store";
import { decodeIncomingClientRequest } from "@/lib/transportCrypto";
import type { ProProductId } from "@/lib/types";

const VerifySchema = z.object({
  channel: z.enum(["PLAY", "APPLE_STORE"]).optional().default("PLAY"),
  purchaseToken: z.string().min(4).max(8192),
  productId: z.enum([
    "vdownloader_plus_monthly",
    "vdownloader_plus_yearly",
    "vdownloader_pro_monthly",
    "vdownloader_pro_yearly",
  ]),
  isSubscription: z.boolean(),
  packageName: z.string().min(1).max(128),
  signingCertSha256: z.string().max(128).default(""),
  appVersionCode: z.number().int().min(0).default(0),
  installIdHash: z.string().max(128).optional(),
});

const DEFAULT_PRICE_CENTS: Record<ProProductId, number> = {
  vdownloader_plus_monthly: 149,
  vdownloader_plus_yearly: 999,
  vdownloader_pro_monthly: 299,
  vdownloader_pro_yearly: 1999,
};

export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rl = checkRateLimit(`client-verify:${ip}`, 60, 60_000);
  if (!rl.allowed) {
    return clientOpaqueJsonError(429, "RATE_LIMITED", { verified: false });
  }

  const currentPolicy = await getRemoteControlPolicy();
  const decoded = await decodeIncomingClientRequest<unknown>(
    request,
    "/api/v1/client/verify",
    currentPolicy.requireEncryptedTransport
  );
  if (!decoded.ok) {
    return clientOpaqueJsonError(403, "CLIENT_REJECTED", { verified: false });
  }

  const parsed = VerifySchema.safeParse(decoded.data);
  if (!parsed.success) {
    return decoded.toResponse({ verified: false, code: "BAD_REQUEST", error: "Invalid request parameters" }, 400);
  }

  const data = parsed.data;
  const expectedPkg = process.env.VDL_PACKAGE_NAME || "com.vdownloader.app";
  if (data.packageName !== expectedPkg) {
    await recordAuditEvent({
      actor: "client-verify",
      ipAddress: ip,
      action: "VERIFY_PACKAGE_REJECTED",
      targetType: "client",
      targetId: data.installIdHash?.slice(0, 12) || "unknown",
      summary: `رفض تحقق بسبب اختلاف الحزمة (${data.packageName})`,
    });
    return decoded.toResponse({ verified: false, code: "CLIENT_REJECTED", error: "Client verification failed" }, 403);
  }
  const allowedCerts = (process.env.VDL_ALLOWED_SIGNING_CERTS || "")
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  if (
    allowedCerts.length > 0 &&
    !allowedCerts.includes(data.signingCertSha256.trim().toLowerCase())
  ) {
    await recordAuditEvent({
      actor: "client-verify",
      ipAddress: ip,
      action: "VERIFY_CERT_REJECTED",
      targetType: "client",
      targetId: data.installIdHash?.slice(0, 12) || "unknown",
      summary: "رفض تحقق بسبب عدم تطابق شهادة التوقيع",
    });
    return decoded.toResponse({ verified: false, code: "CLIENT_REJECTED", error: "Client verification failed" }, 403);
  }

  const tokenHash = sha256Hex(data.purchaseToken);
  const { existingSub, deviceEntitlement, policy, providers: vault } =
    await getClientVerifyBundle(tokenHash, data.installIdHash);

  // 1. Check Admin Revocation / Cancellation Ledger FIRST
  if (
    existingSub &&
    (existingSub.status === "REVOKED" ||
      existingSub.status === "REFUNDED" ||
      existingSub.status === "EXPIRED")
  ) {
    return decoded.toResponse({
      verified: false,
      code: "SUBSCRIPTION_INACTIVE",
      productId: data.productId,
      isLifetime: false,
      expiresAtMs: existingSub.expiresAtMs,
      revokedReason: sanitizeClientErrorText(
        existingSub.cancelReason,
        "Subscription is no longer active"
      ),
    });
  }

  // 2. Check VIP Free Comp grant bound to this device
  if (data.installIdHash) {
    if (deviceEntitlement.vipGrant) {
      return decoded.toResponse({
        verified: true,
        productId: "vdownloader_pro_yearly",
        isLifetime: deviceEntitlement.vipGrant.expiresAtMs == null,
        expiresAtMs: deviceEntitlement.vipGrant.expiresAtMs,
      });
    }
    if (deviceEntitlement.revokedRecord) {
      return decoded.toResponse({
        verified: false,
        code: "SUBSCRIPTION_INACTIVE",
        productId: data.productId,
        isLifetime: false,
        revokedReason: sanitizeClientErrorText(
          deviceEntitlement.revokedRecord.reason,
          "Access is no longer active"
        ),
      });
    }
  }

  if (data.channel === "APPLE_STORE") {
    const apVault = vault.appleStore;
    if (!policy.appleStoreBillingEnabled || !apVault?.enabled) {
      return decoded.toResponse({
        verified: false,
        code: "BILLING_UNAVAILABLE",
        productId: data.productId,
        isLifetime: false,
        revokedReason: "In-app billing is currently unavailable",
      });
    }
    if (!apVault.testMode && (!apVault.issuerId || !apVault.keyId || !apVault.privateKeyP8Enc)) {
      return decoded.toResponse(
        {
          verified: false,
          code: "BILLING_UNAVAILABLE",
          productId: data.productId,
          isLifetime: false,
          revokedReason: "Billing verification is temporarily unavailable",
        },
        503
      );
    }

    // Parse StoreKit 2 JWS compact payload when provided (`header.payload.sig`)
    let parsedAppleExpiresMs: number | null = null;
    let parsedAppleTxId = "";
    const parts = data.purchaseToken.split(".");
    if (parts.length === 3) {
      try {
        const claims = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8")) as {
          bundleId?: string;
          productId?: string;
          transactionId?: string | number;
          originalTransactionId?: string | number;
          expiresDate?: number;
          revocationDate?: number;
        };
        if (claims.revocationDate) {
          return decoded.toResponse({
            verified: false,
            code: "SUBSCRIPTION_INACTIVE",
            productId: data.productId,
            isLifetime: false,
            revokedReason: "Purchase was revoked",
          });
        }
        if (claims.bundleId && claims.bundleId !== expectedPkg) {
          return decoded.toResponse({
            verified: false,
            code: "CLIENT_REJECTED",
            productId: data.productId,
            isLifetime: false,
            revokedReason: "Client verification failed",
          }, 403);
        }
        if (typeof claims.expiresDate === "number") {
          parsedAppleExpiresMs = claims.expiresDate;
          if (parsedAppleExpiresMs <= Date.now()) {
            return decoded.toResponse({
              verified: false,
              code: "SUBSCRIPTION_INACTIVE",
              productId: data.productId,
              isLifetime: false,
              expiresAtMs: parsedAppleExpiresMs,
              revokedReason: "Subscription has expired",
            });
          }
        }
        parsedAppleTxId = String(claims.originalTransactionId || claims.transactionId || "");
      } catch {
        // Fallback below when opaque test transaction token is passed in testMode
      }
    }

    const fallbackExpiry =
      parsedAppleExpiresMs ??
      (data.isSubscription
        ? Date.now() +
          (data.productId === "vdownloader_pro_yearly" || data.productId === "vdownloader_plus_yearly"
            ? 365
            : 31) *
            86_400_000
        : null);

    await createOrUpsertSubscription(
      {
        userIdentifier: parsedAppleTxId ? `Apple-${parsedAppleTxId}` : `AppleUser-${tokenHash.slice(0, 8)}`,
        installIdHash: data.installIdHash || "",
        channel: "APPLE_STORE",
        provider: "APPLE_STORE",
        productId: data.productId,
        status: apVault.testMode ? "TRIALING" : "ACTIVE",
        amountUsdCents: apVault.testMode ? 0 : DEFAULT_PRICE_CENTS[data.productId],
        orderId: parsedAppleTxId || `IOS-${tokenHash.slice(0, 10).toUpperCase()}`,
        purchaseTokenHash: tokenHash,
        rawPurchaseToken: data.purchaseToken,
        autoRenew: data.isSubscription,
        expiresAtMs: fallbackExpiry,
      },
      "apple-storekit-verifier",
      ip
    );
    return decoded.toResponse({
      verified: true,
      productId: data.productId,
      isLifetime: !data.isSubscription,
      expiresAtMs: fallbackExpiry,
    });
  }

  if (!policy.googlePlayBillingEnabled || !vault.googlePlay.enabled) {
    return decoded.toResponse({
      verified: false,
      code: "BILLING_UNAVAILABLE",
      productId: data.productId,
      isLifetime: false,
      revokedReason: "In-app billing is currently unavailable",
    });
  }

  // 3. Authoritative Google Play Developer API v3 Verification when Service Account is configured
  const playRes = await verifyGooglePlayPurchase(vault.googlePlay, {
    purchaseToken: data.purchaseToken,
    productId: data.productId,
    isSubscription: data.isSubscription,
    packageName: data.packageName,
  });

  if (playRes.configured) {
    if (!playRes.verified) {
      await recordAuditEvent({
        actor: "google-play-verifier",
        ipAddress: ip,
        action: "VERIFY_PLAY_REJECTED",
        targetType: "client",
        targetId: tokenHash.slice(0, 12),
        summary: `رفض إيصال Play: ${playRes.revokedReason || "invalid"}`,
      });
      return decoded.toResponse({
        verified: false,
        code: "PURCHASE_REJECTED",
        productId: data.productId,
        isLifetime: false,
        expiresAtMs: playRes.expiresAtMs,
        revokedReason: "Purchase could not be confirmed",
      });
    }
    if (playRes.expiresAtMs != null && playRes.expiresAtMs <= Date.now()) {
      return decoded.toResponse({
        verified: false,
        code: "SUBSCRIPTION_INACTIVE",
        productId: data.productId,
        isLifetime: false,
        expiresAtMs: playRes.expiresAtMs,
        revokedReason: "Subscription has expired",
      });
    }
    await createOrUpsertSubscription(
      {
        userIdentifier: playRes.orderId || `PlayUser-${tokenHash.slice(0, 8)}`,
        installIdHash: data.installIdHash || "",
        channel: "PLAY",
        provider: "GOOGLE_PLAY",
        productId: data.productId,
        status: "ACTIVE",
        amountUsdCents: DEFAULT_PRICE_CENTS[data.productId],
        orderId: playRes.orderId || `GPA.${tokenHash.slice(0, 10).toUpperCase()}`,
        purchaseTokenHash: tokenHash,
        rawPurchaseToken: data.purchaseToken,
        autoRenew: data.isSubscription,
        expiresAtMs: playRes.expiresAtMs,
      },
      "google-play-verifier",
      ip
    );
    return decoded.toResponse({
      verified: true,
      productId: data.productId,
      isLifetime: playRes.isLifetime,
      expiresAtMs: playRes.expiresAtMs,
    });
  }

  // Fail closed when Google Service Account JSON is not uploaded, unless explicit testMode is enabled
  if (!vault.googlePlay.testMode) {
    await recordAuditEvent({
      actor: "client-verify",
      ipAddress: ip,
      action: "VERIFY_CONFIG_MISSING",
      targetType: "payment_provider",
      targetId: "googlePlay",
      summary: "محاولة تحقق Play بدون ملف Service Account JSON وفي وضع غير تجريبي",
    });
    return decoded.toResponse(
      {
        verified: false,
        code: "BILLING_UNAVAILABLE",
        productId: data.productId,
        isLifetime: false,
        revokedReason: "Billing verification is temporarily unavailable",
      },
      503
    );
  }

  const fallbackExpiry = data.isSubscription
    ? Date.now() +
      (data.productId === "vdownloader_pro_yearly" || data.productId === "vdownloader_plus_yearly"
        ? 365
        : 31) *
        86_400_000
    : null;
  await createOrUpsertSubscription(
    {
      userIdentifier: `PlayTestUser-${tokenHash.slice(0, 8)}`,
      installIdHash: data.installIdHash || "",
      channel: "PLAY",
      provider: "GOOGLE_PLAY",
      productId: data.productId,
      status: "TRIALING",
      amountUsdCents: 0,
      orderId: `GPA-TEST-${tokenHash.slice(0, 8).toUpperCase()}`,
      purchaseTokenHash: tokenHash,
      rawPurchaseToken: data.purchaseToken,
      autoRenew: data.isSubscription,
      expiresAtMs: fallbackExpiry,
      notes: "Test Mode verification (non-revenue, before Google Service Account JSON upload)",
    },
    "play-test-bridge",
    ip
  );

  return decoded.toResponse({
    verified: true,
    productId: data.productId,
    isLifetime: !data.isSubscription,
    expiresAtMs: fallbackExpiry,
  });
}
