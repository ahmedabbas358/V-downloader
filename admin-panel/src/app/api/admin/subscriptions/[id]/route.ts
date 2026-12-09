import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import { revokeGooglePlaySubscriptionUpstream } from "@/lib/googlePlay";
import {
  getRawPaymentProvidersVault,
  getSubscriptionById,
  mutateSubscription,
} from "@/lib/store";

const MutateSubSchema = z.object({
  action: z.enum([
    "CANCEL_AUTO_RENEW",
    "REVOKE_IMMEDIATE",
    "REFUND_AND_REVOKE",
    "REACTIVATE",
    "EXTEND_DAYS",
    "CONVERT_VIP_FREE",
  ]),
  reason: z.string().max(300).optional(),
  extendDays: z.number().int().min(1).max(3650).optional(),
  notes: z.string().max(500).optional(),
});

export async function PATCH(
  request: Request,
  context: { params: Promise<{ id: string }> }
) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const { id } = await context.params;
  const parsed = MutateSubSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json({ error: "عملية غير صالحة" }, { status: 400 });
  }

  const existing = await getSubscriptionById(id);
  if (!existing) {
    return NextResponse.json({ error: "الاشتراك غير موجود" }, { status: 404 });
  }

  let upstreamNotice = "";
  if (
    (parsed.data.action === "REVOKE_IMMEDIATE" ||
      parsed.data.action === "REFUND_AND_REVOKE") &&
    existing.provider === "GOOGLE_PLAY" &&
    existing.rawPurchaseTokenEncrypted
  ) {
    const vault = await getRawPaymentProvidersVault();
    if (vault.googlePlay.autoRevokeOnCancel) {
      const upstream = await revokeGooglePlaySubscriptionUpstream(
        vault.googlePlay,
        existing.rawPurchaseTokenEncrypted
      );
      upstreamNotice = upstream.message;
    }
  }

  const updated = await mutateSubscription(
    id,
    parsed.data.action,
    {
      reason: parsed.data.reason,
      extendDays: parsed.data.extendDays,
      notes: parsed.data.notes,
    },
    guard.session.username,
    guard.ip
  );
  if (!updated) {
    return NextResponse.json({ error: "تعذر تحديث الاشتراك" }, { status: 404 });
  }

  const { rawPurchaseTokenEncrypted: _hidden, ...safe } = updated;
  return NextResponse.json({ subscription: safe, upstreamNotice });
}
