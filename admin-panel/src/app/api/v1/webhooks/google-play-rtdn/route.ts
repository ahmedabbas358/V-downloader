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

/**
 * Google Play Real-Time Developer Notifications (RTDN) Cloud Pub/Sub Push Endpoint.
 * Automatically updates subscription cancellations, revocations, expirations, and renewals.
 */
export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const vault = await getRawPaymentProvidersVault();

  if (vault.googlePlay.rtdnBearerTokenEnc) {
    const expectedToken = decryptSecret(vault.googlePlay.rtdnBearerTokenEnc);
    const authHeader = request.headers.get("authorization") || "";
    const provided = authHeader.replace(/^Bearer\s+/i, "").trim();
    const a = crypto.createHash("sha256").update(provided).digest();
    const b = crypto.createHash("sha256").update(expectedToken).digest();
    if (!provided || !crypto.timingSafeEqual(a, b)) {
      return NextResponse.json({ error: "Unauthorized RTDN webhook" }, { status: 401 });
    }
  }

  const envelope = (await request.json().catch(() => null)) as {
    message?: { data?: string };
  } | null;
  const rawB64 = envelope?.message?.data;
  if (!rawB64) {
    return NextResponse.json({ error: "Missing Pub/Sub message.data" }, { status: 400 });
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

  const subNotif = decoded.subscriptionNotification;
  if (subNotif?.purchaseToken) {
    const tokenHash = sha256Hex(subNotif.purchaseToken);
    const existing = await findSubscriptionByTokenHash(tokenHash);
    const type = subNotif.notificationType ?? 0;

    if (existing) {
      // Google RTDN codes: 3=CANCELED, 12=REVOKED, 13=EXPIRED, 2=RENEWED, 4=PURCHASED
      if (type === 3) {
        await mutateSubscription(
          existing.id,
          "CANCEL_AUTO_RENEW",
          { reason: "Google Play RTDN: Subscription canceled by user" },
          "google-rtdn",
          ip
        );
      } else if (type === 12 || type === 13) {
        await mutateSubscription(
          existing.id,
          "REVOKE_IMMEDIATE",
          { reason: `Google Play RTDN: Subscription ${type === 12 ? "revoked" : "expired"}` },
          "google-rtdn",
          ip
        );
      } else if (type === 2 || type === 4) {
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
