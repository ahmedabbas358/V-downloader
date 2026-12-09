import { NextResponse } from "next/server";
import { z } from "zod";
import { sha256Hex } from "@/lib/crypto";
import { verifyGooglePlayPurchase } from "@/lib/googlePlay";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import {
  createOrUpsertSubscription,
  getClientVerifyBundle,
} from "@/lib/store";
import type { ProProductId } from "@/lib/types";

const VerifySchema = z.object({
  purchaseToken: z.string().min(4).max(2048),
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
    return NextResponse.json({ verified: false, revokedReason: "Rate limited" }, { status: 429 });
  }

  const parsed = VerifySchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { verified: false, revokedReason: "Malformed receipt verification payload" },
      { status: 400 }
    );
  }

  const data = parsed.data;
  const expectedPkg = process.env.VDL_PACKAGE_NAME || "com.vdownloader.app";
  if (data.packageName !== expectedPkg) {
    return NextResponse.json(
      { verified: false, revokedReason: "Application package mismatch" },
      { status: 403 }
    );
  }
  const allowedCerts = (process.env.VDL_ALLOWED_SIGNING_CERTS || "")
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  if (
    allowedCerts.length > 0 &&
    !allowedCerts.includes(data.signingCertSha256.trim().toLowerCase())
  ) {
    return NextResponse.json(
      { verified: false, revokedReason: "APK signing certificate rejected" },
      { status: 403 }
    );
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
    return NextResponse.json({
      verified: false,
      productId: data.productId,
      isLifetime: false,
      expiresAtMs: existingSub.expiresAtMs,
      revokedReason: existingSub.cancelReason || "Subscription canceled or revoked by administrator",
    });
  }

  // 2. Check VIP Free Comp grant bound to this device
  if (data.installIdHash) {
    if (deviceEntitlement.vipGrant) {
      return NextResponse.json({
        verified: true,
        productId: "vdownloader_pro_yearly",
        isLifetime: deviceEntitlement.vipGrant.expiresAtMs == null,
        expiresAtMs: deviceEntitlement.vipGrant.expiresAtMs,
      });
    }
    if (deviceEntitlement.revokedRecord) {
      return NextResponse.json({
        verified: false,
        productId: data.productId,
        isLifetime: false,
        revokedReason: deviceEntitlement.revokedRecord.reason,
      });
    }
  }

  if (!policy.googlePlayBillingEnabled || !vault.googlePlay.enabled) {
    return NextResponse.json({
      verified: false,
      productId: data.productId,
      isLifetime: false,
      revokedReason: "Google Play Billing verification is currently locked in Admin Control Panel",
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
      return NextResponse.json({
        verified: false,
        productId: data.productId,
        isLifetime: false,
        expiresAtMs: playRes.expiresAtMs,
        revokedReason: playRes.revokedReason || "Google Play verification rejected",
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
    return NextResponse.json({
      verified: true,
      productId: data.productId,
      isLifetime: playRes.isLifetime,
      expiresAtMs: playRes.expiresAtMs,
    });
  }

  // Fail closed when Google Service Account JSON is not uploaded, unless explicit testMode is enabled
  if (!vault.googlePlay.testMode) {
    return NextResponse.json(
      {
        verified: false,
        productId: data.productId,
        isLifetime: false,
        revokedReason:
          "Google Play Service Account JSON is required for authoritative receipt verification",
      },
      { status: 503 }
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

  return NextResponse.json({
    verified: true,
    productId: data.productId,
    isLifetime: !data.isSubscription,
    expiresAtMs: fallbackExpiry,
  });
}
