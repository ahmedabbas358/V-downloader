import { z } from "zod";
import { clientOpaqueJsonError } from "@/lib/clientErrors";
import { checkRateLimit, extractClientIp } from "@/lib/rateLimit";
import {
  ManualPaymentConflictError,
  createLockedTransferOrder,
  createManualPaymentRequest,
  getRawPaymentProvidersVault,
  getRemoteControlPolicy,
  listClientTransferOrders,
  resolveServerAuthoritativePriceCents,
} from "@/lib/store";
import { decodeIncomingClientRequest } from "@/lib/transportCrypto";

const ProductSchema = z.enum([
  "vdownloader_plus_monthly",
  "vdownloader_plus_yearly",
  "vdownloader_pro_monthly",
  "vdownloader_pro_yearly",
]);

const CheckoutRequestSchema = z.discriminatedUnion("action", [
  z.object({
    action: z.literal("get_options"),
    channel: z.enum(["PLAY", "APPLE_STORE", "DIRECT", "GITHUB", "FOSS"]),
    packageName: z.string().min(3).max(120),
    installIdHash: z.string().min(8).max(128).optional().default(""),
  }),
  z.object({
    action: z.literal("create_transfer_order"),
    channel: z.enum(["PLAY", "APPLE_STORE", "DIRECT", "GITHUB", "FOSS"]),
    packageName: z.string().min(3).max(120),
    installIdHash: z.string().min(8).max(128),
    productId: ProductSchema,
    methodId: z.string().min(1).max(60),
  }),
  z.object({
    action: z.literal("submit_manual_payment"),
    channel: z.enum(["PLAY", "APPLE_STORE", "DIRECT", "GITHUB", "FOSS"]),
    packageName: z.string().min(3).max(120),
    installIdHash: z.string().min(8).max(128),
    orderCode: z.string().max(40).optional(),
    methodId: z.string().max(60).optional(),
    productId: ProductSchema,
    payerName: z.string().min(2).max(120),
    payerContact: z.string().min(3).max(160),
    methodLabel: z.string().min(2).max(80),
    referenceCode: z.string().min(3).max(120),
    currency: z.string().min(3).max(6).optional().default("USD"),
    notes: z.string().max(300).optional(),
  }),
  z.object({
    action: z.literal("get_order_status"),
    channel: z.enum(["PLAY", "APPLE_STORE", "DIRECT", "GITHUB", "FOSS"]),
    packageName: z.string().min(3).max(120),
    installIdHash: z.string().min(8).max(128),
  }),
]);

/**
 * Encrypted Cardless Direct Payment Engine (DIRECT/GitHub/FOSS flavors ONLY).
 * Zero credit card forms or secrets exposed. Strictly blocked for PLAY flavor (`403`).
 */
export async function POST(request: Request) {
  const ip = extractClientIp(request.headers);
  const rl = checkRateLimit(`client-checkout:${ip}`, 30, 60_000);
  if (!rl.allowed) {
    return clientOpaqueJsonError(429, "RATE_LIMITED");
  }

  const [policy, vault] = await Promise.all([
    getRemoteControlPolicy(),
    getRawPaymentProvidersVault(),
  ]);

  const decoded = await decodeIncomingClientRequest<unknown>(
    request,
    "/api/v1/client/checkout",
    policy.requireEncryptedTransport
  );
  if (!decoded.ok) {
    return clientOpaqueJsonError(403, "CLIENT_REJECTED");
  }

  const parsed = CheckoutRequestSchema.safeParse(decoded.data);
  if (!parsed.success) {
    return decoded.toResponse({ ok: false, code: "BAD_REQUEST", error: "Invalid request parameters" }, 400);
  }

  const data = parsed.data;
  const expectedPkg = process.env.VDL_PACKAGE_NAME || "com.vdownloader.app";
  if (
    data.packageName !== expectedPkg ||
    data.channel === "PLAY" ||
    data.channel === "APPLE_STORE"
  ) {
    return decoded.toResponse({ ok: false, code: "CLIENT_REJECTED", error: "Client verification failed" }, 403);
  }

  if (data.action === "get_options") {
    const enabledRails = (vault.manualLocal.transferMethods ?? []).filter((m) => m.enabled);
    const manualOpen = Boolean(policy.directPaymentsEnabled && vault.manualLocal.enabled);
    return decoded.toResponse({
      ok: true,
      directPaymentsEnabled: policy.directPaymentsEnabled,
      paymentPhase: policy.paymentPhase ?? "DIRECT_LOCAL_ONLY",
      pricingDisplay: policy.pricingDisplay,
      methods: {
        stripeEnabled: false,
        lemonSqueezyEnabled: false,
        paddleEnabled: false,
        manualEnabled: manualOpen,
        manualMethodsLabel: manualOpen ? vault.manualLocal.methodsLabel : "",
        manualInstructionsAr: manualOpen ? vault.manualLocal.instructionsAr : "",
        manualInstructionsEn: manualOpen ? vault.manualLocal.instructionsEn : "",
        transferMethods: manualOpen ? enabledRails : [],
      },
    });
  }

  if (data.action === "get_order_status") {
    const orders = await listClientTransferOrders(data.installIdHash);
    return decoded.toResponse({ ok: true, orders });
  }

  if (!policy.directPaymentsEnabled || !vault.manualLocal.enabled) {
    return decoded.toResponse({ ok: false, code: "CHECKOUT_DISABLED", error: "Direct checkout is currently unavailable" }, 403);
  }

  const deviceRl = checkRateLimit(`direct-device:${data.installIdHash.slice(0, 24)}`, 12, 60 * 60_000);
  if (!deviceRl.allowed) {
    return decoded.toResponse({ ok: false, code: "RATE_LIMITED", error: "Too many requests; please wait briefly" }, 429);
  }

  if (data.action === "create_transfer_order") {
    const order = await createLockedTransferOrder(
      {
        installIdHash: data.installIdHash,
        productId: data.productId,
        methodId: data.methodId,
      },
      "direct-client",
      ip
    );
    const selectedRail = (vault.manualLocal.transferMethods ?? []).find(
      (r) => r.enabled && r.id === order.methodId
    );
    return decoded.toResponse({
      ok: true,
      mode: "TRANSFER_ORDER",
      orderCode: order.orderCode,
      requestId: order.id,
      productId: order.productId,
      amountUsdCents: order.amountUsdCents,
      currency: order.currency,
      expiresAtMs: order.expiresAtMs,
      rail: selectedRail ?? null,
    });
  }

  // submit_manual_payment: strictly enforces server-side price + anti-double-spend reference hash
  try {
    const authoritativeCents = resolveServerAuthoritativePriceCents(policy, data.productId);
    const reqRecord = await createManualPaymentRequest(
      {
        orderCode: data.orderCode,
        payerName: data.payerName,
        payerContact: data.payerContact,
        installIdHash: data.installIdHash,
        methodId: data.methodId,
        methodLabel: data.methodLabel,
        referenceCode: data.referenceCode,
        productId: data.productId,
        amountUsdCents: authoritativeCents,
        currency: data.currency,
        notes: data.notes,
        authoritativePriceFromServer: true,
      },
      "direct-client",
      ip
    );
    return decoded.toResponse({
      ok: true,
      mode: "MANUAL_PENDING",
      requestId: reqRecord.id,
      orderCode: reqRecord.orderCode || "",
      referenceCode: reqRecord.referenceCode,
    });
  } catch (err) {
    if (err instanceof ManualPaymentConflictError) {
      return decoded.toResponse(
        {
          ok: false,
          code: "DUPLICATE_REFERENCE",
          error: "This transfer reference was already submitted or expired",
        },
        409
      );
    }
    return decoded.toResponse(
      { ok: false, code: "CHECKOUT_UNAVAILABLE", error: "Unable to record transfer right now" },
      500
    );
  }
}
