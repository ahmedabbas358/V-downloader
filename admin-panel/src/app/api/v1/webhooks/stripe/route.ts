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
        client_reference_id?: string;
        customer_email?: string;
        customer_details?: { email?: string };
        amount_total?: number;
        amount_paid?: number;
        currency?: string;
        metadata?: Record<string, string>;
        subscription?: string;
        payment_intent?: string;
        invoice?: string;
        status?: string;
        current_period_end?: number;
      };
    };
  };
  try {
    event = JSON.parse(rawBody);
  } catch {
    return NextResponse.json({ error: "Invalid JSON" }, { status: 400 });
  }

  const obj = event.data?.object;
  if (
    (event.type === "checkout.session.completed" ||
      event.type === "invoice.paid" ||
      event.type === "customer.subscription.created" ||
      event.type === "customer.subscription.updated") &&
    obj
  ) {
    const subStatus = (obj.status || "").toLowerCase();
    const isCanceledUpstream =
      event.type === "customer.subscription.updated" &&
      (subStatus === "canceled" || subStatus === "unpaid");

    const rawProductId = obj.metadata?.productId || "vdownloader_pro_yearly";
    const productId: ProProductId = VALID_PRODUCT_IDS.has(rawProductId as ProProductId)
      ? (rawProductId as ProProductId)
      : "vdownloader_pro_yearly";
    const isYearly = productId === "vdownloader_pro_yearly" || productId === "vdownloader_plus_yearly";
    const expiresAtMs = obj.current_period_end
      ? obj.current_period_end * 1000
      : Date.now() + (isYearly ? 365 : 31) * 86_400_000;
    const orderRef = obj.subscription || obj.payment_intent || obj.id || "";
    const dedupHash = orderRef ? sha256Hex(`stripe:${orderRef}`) : "";

    if (isCanceledUpstream) {
      const subs = await listSubscriptions();
      const target = subs.find((s) => s.orderId === orderRef || s.purchaseTokenHash === dedupHash);
      if (target) {
        await mutateSubscription(
          target.id,
          "CANCEL_AUTO_RENEW",
          { reason: `Stripe status: ${subStatus}` },
          "stripe-webhook",
          ip
        );
      }
    } else {
      await createOrUpsertSubscription(
        {
          userIdentifier:
            obj.customer_email || obj.customer_details?.email || obj.id || "stripe-customer",
          installIdHash: obj.metadata?.installIdHash || obj.client_reference_id || "",
          channel: "DIRECT",
          provider: "STRIPE",
          productId,
          status: subStatus === "trialing" ? "TRIALING" : "ACTIVE",
          amountUsdCents: obj.amount_total ?? obj.amount_paid ?? 1999,
          currency: (obj.currency || "USD").toUpperCase(),
          orderId: orderRef,
          purchaseTokenHash: dedupHash,
          autoRenew: Boolean(obj.subscription || event.type.startsWith("customer.subscription")),
          expiresAtMs,
        },
        "stripe-webhook",
        ip
      );
    }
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
