import { NextResponse } from "next/server";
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
    const productId = (obj.metadata?.productId || "vdownloader_pro_yearly") as ProProductId;
    const isLifetime = productId === "vdownloader_pro_lifetime";
    const expiresAtMs = isLifetime
      ? null
      : Date.now() + (productId === "vdownloader_pro_yearly" ? 365 : 31) * 86_400_000;
    await createOrUpsertSubscription(
      {
        userIdentifier: obj.customer_email || obj.id || "stripe-customer",
        installIdHash: obj.metadata?.installIdHash || "",
        channel: "DIRECT",
        provider: "STRIPE",
        productId,
        status: "ACTIVE",
        amountUsdCents: obj.amount_total ?? 1499,
        currency: (obj.currency || "USD").toUpperCase(),
        orderId: obj.subscription || obj.id || "",
        autoRenew: !isLifetime,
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
    const target = subs.find((s) => s.orderId === obj.id || s.orderId === obj.subscription);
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
