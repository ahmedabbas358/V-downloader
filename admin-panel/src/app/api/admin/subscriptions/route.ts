import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import { createOrUpsertSubscription, listSubscriptions } from "@/lib/store";

const CreateSubSchema = z.object({
  userIdentifier: z.string().min(1).max(160),
  installIdHash: z.string().max(128).optional(),
  channel: z.enum(["PLAY", "DIRECT", "FOSS"]).default("DIRECT"),
  provider: z
    .enum(["GOOGLE_PLAY", "STRIPE", "LEMON_SQUEEZY", "PADDLE", "MANUAL", "VIP_COMP"])
    .default("MANUAL"),
  productId: z.enum([
    "vdownloader_plus_monthly",
    "vdownloader_plus_yearly",
    "vdownloader_pro_monthly",
    "vdownloader_pro_yearly",
  ]),
  status: z
    .enum(["ACTIVE", "TRIALING", "CANCELED", "REVOKED", "EXPIRED", "REFUNDED", "PENDING"])
    .default("ACTIVE"),
  amountUsdCents: z.number().int().min(0).max(100_000_000).default(0),
  currency: z.string().min(3).max(6).default("USD"),
  orderId: z.string().max(100).optional(),
  durationDays: z.number().int().min(1).max(3650).nullable().optional(),
  notes: z.string().max(500).optional(),
});

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;

  const url = new URL(request.url);
  const q = (url.searchParams.get("q") || "").trim().toLowerCase();
  const status = url.searchParams.get("status") || "";
  const channel = url.searchParams.get("channel") || "";

  let items = await listSubscriptions();
  if (q) {
    items = items.filter(
      (s) =>
        s.userIdentifier.toLowerCase().includes(q) ||
        s.orderId.toLowerCase().includes(q) ||
        s.installIdHash.toLowerCase().includes(q)
    );
  }
  if (status && status !== "ALL") items = items.filter((s) => s.status === status);
  if (channel && channel !== "ALL") items = items.filter((s) => s.channel === channel);

  return NextResponse.json({
    subscriptions: items.map(({ rawPurchaseTokenEncrypted: _hidden, ...safe }) => safe),
  });
}

export async function POST(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = CreateSubSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { error: "بيانات الاشتراك غير صالحة", issues: parsed.error.issues },
      { status: 400 }
    );
  }
  const d = parsed.data;
  const now = Date.now();
  const isYearly = d.productId === "vdownloader_pro_yearly" || d.productId === "vdownloader_plus_yearly";
  const defaultDays = isYearly ? 365 : 30;
  const expiresAtMs = now + (d.durationDays ?? defaultDays) * 24 * 60 * 60 * 1000;

  const created = await createOrUpsertSubscription(
    {
      userIdentifier: d.userIdentifier,
      installIdHash: d.installIdHash,
      channel: d.channel,
      provider: d.provider,
      productId: d.productId,
      status: d.status,
      amountUsdCents: d.amountUsdCents,
      currency: d.currency,
      orderId: d.orderId,
      expiresAtMs,
      notes: d.notes,
    },
    guard.session.username,
    guard.ip
  );

  const { rawPurchaseTokenEncrypted: _hidden, ...safe } = created;
  return NextResponse.json({ subscription: safe }, { status: 201 });
}
