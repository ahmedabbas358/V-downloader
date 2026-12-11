import { NextResponse } from "next/server";
import { sha256Hex } from "@/lib/crypto";
import { extractClientIp } from "@/lib/rateLimit";
import { verifyLemonSqueezySignature } from "@/lib/webhookVerify";
import {
  createOrUpsertSubscription,
  getRawPaymentProvidersVault,
  listSubscriptions,
  mutateSubscription,
  recordAuditEvent,
} from "@/lib/store";
import type { ProProductId } from "@/lib/types";

const VALID_PRODUCT_IDS = new Set<ProProductId>([
  "vdownloader_plus_monthly",
  "vdownloader_plus_yearly",
  "vdownloader_pro_monthly",
  "vdownloader_pro_yearly",
]);

/**
 * Lemon Squeezy Webhook Receiver (DIRECT channel ONLY — never used by Google Play flavor).
 */
export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rawBody = await request.text();
  const sigHeader = request.headers.get("x-signature");
  const vault = await getRawPaymentProvidersVault();

  if (!verifyLemonSqueezySignature(rawBody, sigHeader, vault.lemonSqueezy.webhookSecretEnc)) {
    return NextResponse.json({ error: "Invalid signature" }, { status: 400 });
  }

  let payload: {
    meta?: {
      event_name?: string;
      custom_data?: Record<string, string>;
    };
    data?: {
      id?: string;
      attributes?: {
        user_email?: string;
        user_name?: string;
        status?: string;
        renews_at?: string | null;
        ends_at?: string | null;
        total?: number;
        subtotal?: number;
        currency?: string;
        order_id?: number | string;
        subscription_id?: number | string;
      };
    };
  };
  try {
    payload = JSON.parse(rawBody);
  } catch {
    return NextResponse.json({ error: "Invalid JSON" }, { status: 400 });
  }

  const eventName = payload.meta?.event_name || "";
  const custom = payload.meta?.custom_data || {};
  const attrs = payload.data?.attributes || {};
  const rawProductId = custom.product_id || "vdownloader_pro_yearly";
  const productId: ProProductId = VALID_PRODUCT_IDS.has(rawProductId as ProProductId)
    ? (rawProductId as ProProductId)
    : "vdownloader_pro_yearly";
  const installIdHash = custom.install_id_hash || custom.installIdHash || "";
  const orderRef = String(attrs.subscription_id || attrs.order_id || payload.data?.id || "");
  const dedupHash = orderRef ? sha256Hex(`lemonsqueezy:${orderRef}`) : "";

  if (
    eventName === "order_created" ||
    eventName === "subscription_created" ||
    eventName === "subscription_updated" ||
    eventName === "subscription_payment_success"
  ) {
    const isYearly = productId === "vdownloader_pro_yearly" || productId === "vdownloader_plus_yearly";
    const parsedEnd = attrs.renews_at || attrs.ends_at;
    const expiresAtMs = parsedEnd
      ? Date.parse(parsedEnd)
      : Date.now() + (isYearly ? 365 : 31) * 86_400_000;
    const status = attrs.status === "on_trial" ? "TRIALING" : "ACTIVE";

    await createOrUpsertSubscription(
      {
        userIdentifier: attrs.user_email || attrs.user_name || orderRef || "ls-customer",
        installIdHash,
        channel: "DIRECT",
        provider: "LEMON_SQUEEZY",
        productId,
        status,
        amountUsdCents: attrs.total ?? attrs.subtotal ?? 1999,
        currency: (attrs.currency || "USD").toUpperCase(),
        orderId: orderRef,
        purchaseTokenHash: dedupHash,
        autoRenew: eventName.startsWith("subscription_"),
        expiresAtMs: Number.isFinite(expiresAtMs) ? expiresAtMs : null,
      },
      "lemonsqueezy-webhook",
      ip
    );
  } else if (
    eventName === "subscription_cancelled" ||
    eventName === "subscription_expired" ||
    eventName === "subscription_payment_refunded" ||
    eventName === "order_refunded"
  ) {
    const subs = await listSubscriptions();
    const target = subs.find(
      (s) => s.provider === "LEMON_SQUEEZY" && (s.orderId === orderRef || s.purchaseTokenHash === dedupHash)
    );
    if (target) {
      const action = eventName.includes("refund")
        ? "REFUND_AND_REVOKE"
        : eventName === "subscription_expired"
          ? "REVOKE_IMMEDIATE"
          : "CANCEL_AUTO_RENEW";
      await mutateSubscription(
        target.id,
        action,
        { reason: `Lemon Squeezy event: ${eventName}` },
        "lemonsqueezy-webhook",
        ip
      );
    }
  } else {
    await recordAuditEvent({
      actor: "lemonsqueezy-webhook",
      ipAddress: ip,
      action: "LEMONSQUEEZY_WEBHOOK_EVENT",
      targetType: "webhook",
      targetId: eventName || "unknown",
      summary: `استلام حدث Lemon Squeezy: ${eventName || "unknown"}`,
    });
  }

  return NextResponse.json({ received: true });
}
