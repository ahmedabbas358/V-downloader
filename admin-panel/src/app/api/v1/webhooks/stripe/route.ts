import { NextResponse } from "next/server";
import { sha256Hex } from "@/lib/crypto";
import { verifyStripeWebhookSignature } from "@/lib/googlePlay";
import { extractClientIp } from "@/lib/rateLimit";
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
 * Stripe Webhook Receiver (DIRECT channel ONLY — never used by Google Play flavor).
 */
export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rawBody = await request.text();
  const sigHeader = request.headers.get("stripe-signature");
  const vault = await getRawPaymentProvidersVault();

  if (!verifyStripeWebhookSignature(rawBody, sigHeader, vault.stripe)) {
    return NextResponse.json({ error: "Invalid Stripe signature" }, { status: 400 });
  }

  let event: {
    type?: string;
    data?: {
      object?: {
        id?: string;
        customer_email?: string;
        amount_total?: number;
        currency?: string;
        metadata?: Record<string, string>;
        subscription?: string;
        payment_intent?: string;
        invoice?: string;
      };
    };
  };
  try {
    event = JSON.parse(rawBody);
  } catch {
    return NextResponse.json({ error: "Invalid JSON" }, { status: 400 });
  }

  const obj = event.data?.object;
  if (event.type === "checkout.session.completed" && obj) {
    const rawProductId = obj.metadata?.productId || "vdownloader_pro_yearly";
    const productId: ProProductId = VALID_PRODUCT_IDS.has(rawProductId as ProProductId)
      ? (rawProductId as ProProductId)
      : "vdownloader_pro_yearly";
    const isYearly = productId === "vdownloader_pro_yearly" || productId === "vdownloader_plus_yearly";
    const expiresAtMs = Date.now() + (isYearly ? 365 : 31) * 86_400_000;
    const orderRef = obj.subscription || obj.payment_intent || obj.id || "";
    const dedupHash = orderRef ? sha256Hex(`stripe:${orderRef}`) : "";
    await createOrUpsertSubscription(
      {
        userIdentifier: obj.customer_email || obj.id || "stripe-customer",
        installIdHash: obj.metadata?.installIdHash || "",
        channel: "DIRECT",
        provider: "STRIPE",
        productId,
        status: "ACTIVE",
        amountUsdCents: obj.amount_total ?? 1999,
        currency: (obj.currency || "USD").toUpperCase(),
        orderId: orderRef,
        purchaseTokenHash: dedupHash,
        autoRenew: Boolean(obj.subscription),
        expiresAtMs,
      },
      "stripe-webhook",
      ip
    );
  } else if (
    (event.type === "customer.subscription.deleted" || event.type === "charge.refunded") &&
    obj?.id
  ) {
    const subs = await listSubscriptions();
    const candidateIds = new Set(
      [obj.id, obj.subscription, obj.payment_intent, obj.invoice, obj.metadata?.orderId].filter(
        Boolean
      )
    );
    const target = subs.find((s) => candidateIds.has(s.orderId));
    if (target) {
      await mutateSubscription(
        target.id,
        event.type === "charge.refunded" ? "REFUND_AND_REVOKE" : "REVOKE_IMMEDIATE",
        { reason: `Stripe webhook: ${event.type}` },
        "stripe-webhook",
        ip
      );
    }
  } else {
    await recordAuditEvent({
      actor: "stripe-webhook",
      ipAddress: ip,
      action: "STRIPE_WEBHOOK_EVENT",
      targetType: "webhook",
      targetId: event.type || "unknown",
      summary: `استلام حدث Stripe Webhook: ${event.type || "unknown"}`,
    });
  }

  return NextResponse.json({ received: true });
}
