import { NextResponse } from "next/server";
import { z } from "zod";
import { sha256Hex } from "@/lib/crypto";
import { verifyGooglePlayPurchase } from "@/lib/googlePlay";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import {
  createOrUpsertSubscription,
  findSubscriptionByTokenHash,
  getRawPaymentProvidersVault,
  getRemoteControlPolicy,
  resolveClientDeviceEntitlement,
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

  const tokenHash = sha256Hex(data.purchaseToken);

  // 1. Check Admin Revocation / Cancellation Ledger FIRST
  const existingSub = await findSubscriptionByTokenHash(tokenHash);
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
    const devEnt = await resolveClientDeviceEntitlement(data.installIdHash);
    if (devEnt.vipGrant) {
      return NextResponse.json({
        verified: true,
        productId: "vdownloader_pro_yearly",
        isLifetime: devEnt.vipGrant.expiresAtMs == null,
        expiresAtMs: devEnt.vipGrant.expiresAtMs,
      });
    }
    if (devEnt.revokedRecord) {
      return NextResponse.json({
        verified: false,
        productId: data.productId,
        isLifetime: false,
        revokedReason: devEnt.revokedRecord.reason,
      });
    }
  }

  const [policy, vault] = await Promise.all([
    getRemoteControlPolicy(),
    getRawPaymentProvidersVault(),
  ]);

  if (!policy.googlePlayBillingEnabled && !vault.googlePlay.enabled) {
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

  // If Google Service Account is not yet uploaded, log pending-local purchase in ledger when Play switch is ON
  const fallbackExpiry = data.isSubscription
    ? Date.now() +
      (data.productId === "vdownloader_pro_yearly" || data.productId === "vdownloader_plus_yearly"
        ? 365
        : 31) *
        86_400_000
    : null;
  await createOrUpsertSubscription(
    {
      userIdentifier: `PlayUser-${tokenHash.slice(0, 8)}`,
      installIdHash: data.installIdHash || "",
      channel: "PLAY",
      provider: "GOOGLE_PLAY",
      productId: data.productId,
      status: "ACTIVE",
      amountUsdCents: DEFAULT_PRICE_CENTS[data.productId],
      orderId: `GPA-LOCAL-${tokenHash.slice(0, 8).toUpperCase()}`,
      purchaseTokenHash: tokenHash,
      rawPurchaseToken: data.purchaseToken,
      autoRenew: data.isSubscription,
      expiresAtMs: fallbackExpiry,
      notes: "Verified before Google Service Account JSON upload",
    },
    "play-local-bridge",
    ip
  );

  return NextResponse.json({
    verified: true,
    productId: data.productId,
    isLifetime: !data.isSubscription,
    expiresAtMs: fallbackExpiry,
  });
}
