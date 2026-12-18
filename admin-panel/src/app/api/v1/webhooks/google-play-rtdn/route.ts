import crypto from "node:crypto";
import { NextResponse } from "next/server";
import { decryptSecret, sha256Hex } from "@/lib/crypto";
import { extractClientIp } from "@/lib/rateLimit";
import {
  findSubscriptionByTokenHash,
  getRawPaymentProvidersVault,
  mutateSubscription,
  recordAuditEvent,
} from "@/lib/store";

const MAX_SEEN_RTDN_IDS = 5_000;
const RTDN_DEDUP_TTL_MS = 24 * 60 * 60 * 1000;
const seenRtdnMessageIds = new Map<string, number>();

function isDuplicateRtdnMessage(messageId: string): boolean {
  const now = Date.now();
  if (seenRtdnMessageIds.size > MAX_SEEN_RTDN_IDS) {
    for (const [k, exp] of seenRtdnMessageIds.entries()) {
      if (exp <= now) seenRtdnMessageIds.delete(k);
    }
    if (seenRtdnMessageIds.size > MAX_SEEN_RTDN_IDS) {
      const oldest = seenRtdnMessageIds.keys().next().value;
      if (oldest) seenRtdnMessageIds.delete(oldest);
    }
  }
  const prevExp = seenRtdnMessageIds.get(messageId);
  if (prevExp && prevExp > now) return true;
  seenRtdnMessageIds.set(messageId, now + RTDN_DEDUP_TTL_MS);
  return false;
}

/**
 * Google Play Real-Time Developer Notifications (RTDN) Cloud Pub/Sub Push Endpoint.
 * Automatically updates subscription cancellations, revocations, expirations, and renewals.
 */
export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const vault = await getRawPaymentProvidersVault();

  if (!vault.googlePlay.rtdnBearerTokenEnc) {
    return NextResponse.json(
      { error: "RTDN webhook bearer token is not configured" },
      { status: 503 }
    );
  }

  let expectedToken = "";
  try {
    expectedToken = decryptSecret(vault.googlePlay.rtdnBearerTokenEnc);
  } catch {
    return NextResponse.json({ error: "RTDN token decryption failed" }, { status: 500 });
  }
  const authHeader = request.headers.get("authorization") || "";
  const provided = authHeader.replace(/^Bearer\s+/i, "").trim();
  const a = crypto.createHash("sha256").update(provided).digest();
  const b = crypto.createHash("sha256").update(expectedToken).digest();
  if (!provided || !expectedToken || !crypto.timingSafeEqual(a, b)) {
    return NextResponse.json({ error: "Unauthorized RTDN webhook" }, { status: 401 });
  }

  const envelope = (await request.json().catch(() => null)) as {
    message?: { data?: string; messageId?: string };
  } | null;
  const rawB64 = envelope?.message?.data;
  if (!rawB64) {
    return NextResponse.json({ error: "Missing Pub/Sub message.data" }, { status: 400 });
  }
  const msgId = typeof envelope?.message?.messageId === "string" ? envelope.message.messageId.trim() : "";
  if (msgId && isDuplicateRtdnMessage(msgId)) {
    return NextResponse.json({ received: true, deduplicated: true });
  }

  let decoded: {
    packageName?: string;
    subscriptionNotification?: {
      notificationType?: number;
      purchaseToken?: string;
      subscriptionId?: string;
    };
  };
  try {
    decoded = JSON.parse(Buffer.from(rawB64, "base64").toString("utf8"));
  } catch {
    return NextResponse.json({ error: "Unreadable RTDN base64 payload" }, { status: 400 });
  }

  const expectedPkg = vault.googlePlay.packageName || process.env.VDL_PACKAGE_NAME || "com.vdownloader.app";
  if (decoded.packageName && decoded.packageName !== expectedPkg) {
    return NextResponse.json({ error: "Package mismatch" }, { status: 403 });
  }

  const subNotif = decoded.subscriptionNotification;
  if (subNotif?.purchaseToken) {
    const tokenHash = sha256Hex(subNotif.purchaseToken);
    const existing = await findSubscriptionByTokenHash(tokenHash);
    const type = subNotif.notificationType ?? 0;

    if (existing) {
      const isYearly =
        existing.productId === "vdownloader_pro_yearly" ||
        existing.productId === "vdownloader_plus_yearly";
      // RTDN codes: 1=RECOVERED, 2=RENEWED, 3=CANCELED, 4=PURCHASED, 5=ON_HOLD, 6=IN_GRACE_PERIOD, 7=RESTARTED, 10=PAUSED, 12=REVOKED, 13=EXPIRED
      if (type === 3 || type === 10) {
        await mutateSubscription(
          existing.id,
          "CANCEL_AUTO_RENEW",
          { reason: `Google Play RTDN: Subscription ${type === 10 ? "paused" : "canceled"} by user` },
          "google-rtdn",
          ip
        );
      } else if (type === 5 || type === 12 || type === 13) {
        await mutateSubscription(
          existing.id,
          "REVOKE_IMMEDIATE",
          {
            reason: `Google Play RTDN: Subscription ${
              type === 12 ? "revoked" : type === 5 ? "on hold" : "expired"
            }`,
          },
          "google-rtdn",
          ip
        );
      } else if (type === 2) {
        await mutateSubscription(
          existing.id,
          "EXTEND_DAYS",
          { extendDays: isYearly ? 365 : 31, notes: "Google Play RTDN renewal" },
          "google-rtdn",
          ip
        );
      } else if (type === 1 || type === 4 || type === 6 || type === 7) {
        await mutateSubscription(existing.id, "REACTIVATE", {}, "google-rtdn", ip);
      }
    } else {
      await recordAuditEvent({
        actor: "google-rtdn",
        ipAddress: ip,
        action: "GOOGLE_RTDN_RECEIVED",
        targetType: "webhook",
        targetId: subNotif.subscriptionId || "unknown",
        summary: `استلام إشعار Google Play RTDN (النوع ${type})`,
      });
    }
  }

  return NextResponse.json({ received: true });
}
