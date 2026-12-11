import { NextResponse } from "next/server";
import { z } from "zod";
import { clientOpaqueJsonError } from "@/lib/clientErrors";
import { decryptSecret } from "@/lib/crypto";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import {
  createManualPaymentRequest,
  getRawPaymentProvidersVault,
  getRemoteControlPolicy,
  recordAuditEvent,
} from "@/lib/store";
import type { ProProductId } from "@/lib/types";

const ProductSchema = z.enum([
  "vdownloader_plus_monthly",
  "vdownloader_plus_yearly",
  "vdownloader_pro_monthly",
  "vdownloader_pro_yearly",
]);

const CheckoutRequestSchema = z.discriminatedUnion("action", [
  z.object({
    action: z.literal("get_options"),
    channel: z.enum(["PLAY", "DIRECT", "GITHUB", "FOSS"]),
    packageName: z.string().min(3).max(120),
    installIdHash: z.string().min(8).max(128).optional().default(""),
  }),
  z.object({
    action: z.literal("create_instant_session"),
    channel: z.enum(["PLAY", "DIRECT", "GITHUB", "FOSS"]),
    packageName: z.string().min(3).max(120),
    installIdHash: z.string().min(8).max(128),
    productId: ProductSchema,
    preferredProvider: z.enum(["AUTO", "STRIPE", "LEMON_SQUEEZY", "PADDLE"]).optional().default("AUTO"),
    customerEmail: z.string().email().max(180).optional(),
  }),
  z.object({
    action: z.literal("submit_manual_payment"),
    channel: z.enum(["PLAY", "DIRECT", "GITHUB", "FOSS"]),
    packageName: z.string().min(3).max(120),
    installIdHash: z.string().min(8).max(128),
    productId: ProductSchema,
    payerName: z.string().min(2).max(120),
    payerContact: z.string().min(3).max(160),
    methodLabel: z.string().min(2).max(80),
    referenceCode: z.string().min(2).max(120),
    amountUsdCents: z.number().int().min(0).max(500000).optional(),
    currency: z.string().min(3).max(6).optional().default("USD"),
    notes: z.string().max(300).optional(),
  }),
]);

const DEFAULT_PRICE_CENTS: Record<ProProductId, number> = {
  vdownloader_plus_monthly: 149,
  vdownloader_plus_yearly: 999,
  vdownloader_pro_monthly: 299,
  vdownloader_pro_yearly: 1999,
};

function resolveOriginUrl(request: Request, primaryUrl?: string): string {
  if (primaryUrl && primaryUrl.startsWith("https://")) return primaryUrl.replace(/\/+$/, "");
  const fwdProto = request.headers.get("x-forwarded-proto")?.split(",")[0]?.trim() || "https";
  const fwdHost = request.headers.get("x-forwarded-host")?.split(",")[0]?.trim();
  if (fwdHost) return `${fwdProto}://${fwdHost}`;
  return new URL(request.url).origin;
}

/**
 * Direct-channel instant checkout & local payment submission API.
 * Strictly blocks PLAY builds (Play Billing is exclusively handled by Google Play Billing v7).
 */
export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rl = checkRateLimit(`client-checkout:${ip}`, 30, 60_000);
  if (!rl.allowed) {
    return clientOpaqueJsonError(429, "RATE_LIMITED");
  }

  const parsed = CheckoutRequestSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return clientOpaqueJsonError(400, "BAD_REQUEST");
  }

  const data = parsed.data;
  const expectedPkg = process.env.VDL_PACKAGE_NAME || "com.vdownloader.app";
  if (data.packageName !== expectedPkg || data.channel === "PLAY") {
    return clientOpaqueJsonError(403, "CLIENT_REJECTED");
  }

  const [policy, vault] = await Promise.all([
    getRemoteControlPolicy(),
    getRawPaymentProvidersVault(),
  ]);

  if (data.action === "get_options") {
    return NextResponse.json({
      ok: true,
      directPaymentsEnabled: policy.directPaymentsEnabled,
      methods: {
        stripeEnabled: Boolean(
          policy.directPaymentsEnabled && vault.stripe.enabled && vault.stripe.secretKeyEnc
        ),
        lemonSqueezyEnabled: Boolean(
          policy.directPaymentsEnabled &&
            vault.lemonSqueezy.enabled &&
            vault.lemonSqueezy.apiKeyEnc &&
            vault.lemonSqueezy.storeId
        ),
        paddleEnabled: Boolean(
          policy.directPaymentsEnabled &&
            vault.paddle.enabled &&
            (vault.paddle.apiKeyEnc || vault.paddle.checkoutBaseUrl)
        ),
        manualEnabled: Boolean(policy.directPaymentsEnabled && vault.manualLocal.enabled),
        manualMethodsLabel: vault.manualLocal.enabled ? vault.manualLocal.methodsLabel : "",
        manualInstructionsAr: vault.manualLocal.enabled ? vault.manualLocal.instructionsAr : "",
        manualInstructionsEn: vault.manualLocal.enabled ? vault.manualLocal.instructionsEn : "",
      },
    });
  }

  if (!policy.directPaymentsEnabled) {
    return clientOpaqueJsonError(403, "CHECKOUT_DISABLED");
  }

  if (data.action === "submit_manual_payment") {
    if (!vault.manualLocal.enabled) {
      return clientOpaqueJsonError(403, "CHECKOUT_DISABLED");
    }
    const reqRecord = await createManualPaymentRequest(
      {
        payerName: data.payerName,
        payerContact: data.payerContact,
        installIdHash: data.installIdHash,
        methodLabel: data.methodLabel,
        referenceCode: data.referenceCode,
        productId: data.productId,
        amountUsdCents: data.amountUsdCents ?? DEFAULT_PRICE_CENTS[data.productId],
        currency: data.currency,
        notes: data.notes,
      },
      "direct-client",
      ip
    );
    return NextResponse.json({
      ok: true,
      mode: "MANUAL_PENDING",
      requestId: reqRecord.id,
      referenceCode: reqRecord.referenceCode,
    });
  }

  // Instant Gateway Session creation
  const origin = resolveOriginUrl(request, policy.apiEndpoints?.primaryUrl);
  const successUrl = `${origin}/checkout-complete?status=success`;
  const cancelUrl = `${origin}/checkout-complete?status=canceled`;
  const pref = data.preferredProvider;

  // 1. Try Stripe Checkout Session
  if (
    (pref === "AUTO" || pref === "STRIPE") &&
    vault.stripe.enabled &&
    vault.stripe.secretKeyEnc
  ) {
    const priceIdByProduct: Record<ProProductId, string> = {
      vdownloader_plus_monthly: vault.stripe.plusMonthlyPriceId || vault.stripe.monthlyPriceId,
      vdownloader_plus_yearly: vault.stripe.plusYearlyPriceId || vault.stripe.yearlyPriceId,
      vdownloader_pro_monthly: vault.stripe.monthlyPriceId,
      vdownloader_pro_yearly: vault.stripe.yearlyPriceId,
    };
    const priceId = priceIdByProduct[data.productId];
    if (priceId) {
      try {
        const stripeSecret = decryptSecret(vault.stripe.secretKeyEnc);
        const body = new URLSearchParams({
          mode: "subscription",
          success_url: successUrl,
          cancel_url: cancelUrl,
          client_reference_id: data.installIdHash,
          "line_items[0][price]": priceId,
          "line_items[0][quantity]": "1",
          "metadata[installIdHash]": data.installIdHash,
          "metadata[productId]": data.productId,
          "subscription_data[metadata][installIdHash]": data.installIdHash,
          "subscription_data[metadata][productId]": data.productId,
        });
        if (data.customerEmail) {
          body.set("customer_email", data.customerEmail);
        }
        const stripeRes = await fetch("https://api.stripe.com/v1/checkout/sessions", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${stripeSecret}`,
            "Content-Type": "application/x-www-form-urlencoded",
          },
          body: body.toString(),
          signal: AbortSignal.timeout(10_000),
        });
        const stripeJson = (await stripeRes.json()) as { id?: string; url?: string };
        if (stripeRes.ok && stripeJson.url) {
          return NextResponse.json({
            ok: true,
            mode: "REDIRECT",
            provider: "STRIPE",
            checkoutUrl: stripeJson.url,
            sessionId: stripeJson.id || "",
          });
        }
        await recordAuditEvent({
          actor: "client-checkout",
          ipAddress: ip,
          action: "STRIPE_SESSION_FAILED",
          targetType: "payment_provider",
          targetId: "stripe",
          summary: `تعذر إنشاء جلسة Stripe (${stripeRes.status})`,
        });
      } catch {
        await recordAuditEvent({
          actor: "client-checkout",
          ipAddress: ip,
          action: "STRIPE_SESSION_ERROR",
          targetType: "payment_provider",
          targetId: "stripe",
          summary: "خطأ اتصال أثناء إنشاء جلسة Stripe Checkout",
        });
      }
    }
  }

  // 2. Try Lemon Squeezy Checkout
  if (
    (pref === "AUTO" || pref === "LEMON_SQUEEZY") &&
    vault.lemonSqueezy.enabled &&
    vault.lemonSqueezy.apiKeyEnc &&
    vault.lemonSqueezy.storeId
  ) {
    const variantMap: Record<ProProductId, string> = {
      vdownloader_plus_monthly:
        vault.lemonSqueezy.plusMonthlyVariantId || vault.lemonSqueezy.monthlyVariantId,
      vdownloader_plus_yearly:
        vault.lemonSqueezy.plusYearlyVariantId || vault.lemonSqueezy.yearlyVariantId,
      vdownloader_pro_monthly: vault.lemonSqueezy.monthlyVariantId,
      vdownloader_pro_yearly: vault.lemonSqueezy.yearlyVariantId,
    };
    const variantId = variantMap[data.productId];
    if (variantId) {
      try {
        const apiKey = decryptSecret(vault.lemonSqueezy.apiKeyEnc);
        const lsRes = await fetch("https://api.lemonsqueezy.com/v1/checkouts", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${apiKey}`,
            Accept: "application/vnd.api+json",
            "Content-Type": "application/vnd.api+json",
          },
          body: JSON.stringify({
            data: {
              type: "checkouts",
              attributes: {
                checkout_data: {
                  email: data.customerEmail || undefined,
                  custom: {
                    install_id_hash: data.installIdHash,
                    product_id: data.productId,
                  },
                },
              },
              relationships: {
                store: { data: { type: "stores", id: vault.lemonSqueezy.storeId } },
                variant: { data: { type: "variants", id: variantId } },
              },
            },
          }),
          signal: AbortSignal.timeout(10_000),
        });
        const lsJson = (await lsRes.json()) as {
          data?: { id?: string; attributes?: { url?: string } };
        };
        const url = lsJson.data?.attributes?.url;
        if (lsRes.ok && url) {
          return NextResponse.json({
            ok: true,
            mode: "REDIRECT",
            provider: "LEMON_SQUEEZY",
            checkoutUrl: url,
            sessionId: lsJson.data?.id || "",
          });
        }
      } catch {
        await recordAuditEvent({
          actor: "client-checkout",
          ipAddress: ip,
          action: "LEMONSQUEEZY_SESSION_ERROR",
          targetType: "payment_provider",
          targetId: "lemonSqueezy",
          summary: "خطأ أثناء إنشاء رابط دفع Lemon Squeezy",
        });
      }
    }
  }

  // 3. Try Paddle Billing / Checkout link
  if ((pref === "AUTO" || pref === "PADDLE") && vault.paddle.enabled) {
    const priceMap: Record<ProProductId, string> = {
      vdownloader_plus_monthly: vault.paddle.plusMonthlyPriceId || vault.paddle.monthlyPriceId || "",
      vdownloader_plus_yearly: vault.paddle.plusYearlyPriceId || vault.paddle.yearlyPriceId || "",
      vdownloader_pro_monthly: vault.paddle.monthlyPriceId || "",
      vdownloader_pro_yearly: vault.paddle.yearlyPriceId || "",
    };
    const priceId = priceMap[data.productId];
    if (vault.paddle.apiKeyEnc && priceId) {
      try {
        const paddleKey = decryptSecret(vault.paddle.apiKeyEnc);
        const paddleRes = await fetch("https://api.paddle.com/transactions", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${paddleKey}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            items: [{ price_id: priceId, quantity: 1 }],
            custom_data: {
              install_id_hash: data.installIdHash,
              product_id: data.productId,
            },
          }),
          signal: AbortSignal.timeout(10_000),
        });
        const paddleJson = (await paddleRes.json()) as {
          data?: { id?: string; checkout?: { url?: string } };
        };
        const checkoutUrl = paddleJson.data?.checkout?.url;
        if (paddleRes.ok && checkoutUrl) {
          return NextResponse.json({
            ok: true,
            mode: "REDIRECT",
            provider: "PADDLE",
            checkoutUrl,
            sessionId: paddleJson.data?.id || "",
          });
        }
      } catch {
        await recordAuditEvent({
          actor: "client-checkout",
          ipAddress: ip,
          action: "PADDLE_SESSION_ERROR",
          targetType: "payment_provider",
          targetId: "paddle",
          summary: "خطأ أثناء إنشاء معاملة Paddle",
        });
      }
    } else if (vault.paddle.checkoutBaseUrl && vault.paddle.checkoutBaseUrl.startsWith("https://")) {
      const target = new URL(vault.paddle.checkoutBaseUrl);
      if (priceId) target.searchParams.set("price_id", priceId);
      target.searchParams.set("product_id", data.productId);
      target.searchParams.set("install_id_hash", data.installIdHash);
      return NextResponse.json({
        ok: true,
        mode: "REDIRECT",
        provider: "PADDLE",
        checkoutUrl: target.toString(),
        sessionId: "",
      });
    }
  }

  return clientOpaqueJsonError(503, "CHECKOUT_UNAVAILABLE");
}
