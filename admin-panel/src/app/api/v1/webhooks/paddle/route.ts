import { NextResponse } from "next/server";
import { sha256Hex } from "@/lib/crypto";
import { extractClientIp } from "@/lib/rateLimit";
import { verifyPaddleWebhookSignature } from "@/lib/webhookVerify";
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
 * Paddle Billing Webhook Receiver (DIRECT channel ONLY — never used by Google Play flavor).
 */
export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rawBody = await request.text();
  const sigHeader = request.headers.get("paddle-signature");
  const vault = await getRawPaymentProvidersVault();

  if (!verifyPaddleWebhookSignature(rawBody, sigHeader, vault.paddle.webhookSecretEnc)) {
    return NextResponse.json({ error: "Invalid Paddle signature" }, { status: 400 });
  }

  let event: {
    event_type?: string;
    data?: {
      id?: string;
      status?: string;
      customer_id?: string;
      subscription_id?: string;
      transaction_id?: string;
      currency_code?: string;
      custom_data?: Record<string, string>;
      next_billed_at?: string | null;
      current_billing_period?: { ends_at?: string | null };
      details?: { totals?: { grand_total?: string | number } };
    };
  };
  try {
    event = JSON.parse(rawBody);
  } catch {
    return NextResponse.json({ error: "Invalid JSON" }, { status: 400 });
  }

  const eventType = event.event_type || "";
  const d = event.data || {};
  const custom = d.custom_data || {};
  const rawProductId = custom.product_id || custom.productId || "vdownloader_pro_yearly";
  const productId: ProProductId = VALID_PRODUCT_IDS.has(rawProductId as ProProductId)
    ? (rawProductId as ProProductId)
    : "vdownloader_pro_yearly";
  const orderRef = d.subscription_id || d.id || "";
  const dedupHash = orderRef ? sha256Hex(`paddle:${orderRef}`) : "";

  if (
    eventType === "transaction.completed" ||
    eventType === "subscription.activated" ||
    eventType === "subscription.updated"
  ) {
    const isYearly = productId === "vdownloader_pro_yearly" || productId === "vdownloader_plus_yearly";
    const endIso = d.current_billing_period?.ends_at || d.next_billed_at;
    const expiresAtMs = endIso
      ? Date.parse(endIso)
      : Date.now() + (isYearly ? 365 : 31) * 86_400_000;
    const amountRaw = Number(d.details?.totals?.grand_total ?? 1999);
    await createOrUpsertSubscription(
      {
        userIdentifier: d.customer_id || orderRef || "paddle-customer",
        installIdHash: custom.install_id_hash || custom.installIdHash || "",
        channel: "DIRECT",
        provider: "PADDLE",
        productId,
        status: d.status === "trialing" ? "TRIALING" : "ACTIVE",
        amountUsdCents: Number.isFinite(amountRaw) ? amountRaw : 1999,
        currency: (d.currency_code || "USD").toUpperCase(),
        orderId: orderRef,
        purchaseTokenHash: dedupHash,
        autoRenew: true,
        expiresAtMs: Number.isFinite(expiresAtMs) ? expiresAtMs : null,
      },
      "paddle-webhook",
      ip
    );
  } else if (
    eventType === "subscription.canceled" ||
    eventType === "adjustment.created"
  ) {
    const subs = await listSubscriptions();
    const target = subs.find(
      (s) =>
        s.provider === "PADDLE" &&
        (s.orderId === orderRef ||
          (d.transaction_id && s.orderId === d.transaction_id) ||
          s.purchaseTokenHash === dedupHash)
    );
    if (target) {
      await mutateSubscription(
        target.id,
        eventType === "adjustment.created" ? "REFUND_AND_REVOKE" : "CANCEL_AUTO_RENEW",
        { reason: `Paddle webhook: ${eventType}` },
        "paddle-webhook",
        ip
      );
    }
  } else {
    await recordAuditEvent({
      actor: "paddle-webhook",
      ipAddress: ip,
      action: "PADDLE_WEBHOOK_EVENT",
      targetType: "webhook",
      targetId: eventType || "unknown",
      summary: `استلام حدث Paddle Webhook: ${eventType || "unknown"}`,
    });
  }

  return NextResponse.json({ received: true });
}
