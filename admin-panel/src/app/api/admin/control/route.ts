import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import { getRemoteControlPolicy, updateRemoteControlPolicy } from "@/lib/store";

const PolicyPatchSchema = z.object({
  monetizationEnabled: z.boolean().optional(),
  googlePlayBillingEnabled: z.boolean().optional(),
  showProUpgradeUi: z.boolean().optional(),
  directPaymentsEnabled: z.boolean().optional(),
  globalFreeMode: z.boolean().optional(),
  offlineGraceHours: z.number().int().min(1).max(720).optional(),
  noticeMessageAr: z.string().max(400).optional(),
  noticeMessageEn: z.string().max(400).optional(),
  featureGates: z
    .object({
      ULTRA_HD_4K: z.boolean().optional(),
      SMART_PLAYLIST_SYNC: z.boolean().optional(),
      UNLIMITED_CONCURRENCY: z.boolean().optional(),
      PRO_SUBTITLE_SUITE: z.boolean().optional(),
      CINEMA_THEMES: z.boolean().optional(),
      MEDIA_TRIMMER: z.boolean().optional(),
      CUSTOM_COMMANDS: z.boolean().optional(),
    })
    .optional(),
  pricingDisplay: z
    .object({
      monthlyUsd: z.string().min(1).max(20).optional(),
      yearlyUsd: z.string().min(1).max(20).optional(),
      lifetimeUsd: z.string().min(1).max(20).optional(),
      trialDays: z.number().int().min(0).max(90).optional(),
    })
    .optional(),
});

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;
  const policy = await getRemoteControlPolicy();
  return NextResponse.json({ policy });
}

export async function PATCH(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = PolicyPatchSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { error: "قيم سياسة التحكم غير صالحة", issues: parsed.error.issues },
      { status: 400 }
    );
  }

  const current = await getRemoteControlPolicy();
  const patch = parsed.data;
  const updated = await updateRemoteControlPolicy(
    {
      ...patch,
      featureGates: patch.featureGates
        ? { ...current.featureGates, ...patch.featureGates }
        : undefined,
      pricingDisplay: patch.pricingDisplay
        ? { ...current.pricingDisplay, ...patch.pricingDisplay }
        : undefined,
    },
    guard.session.username,
    guard.ip
  );

  return NextResponse.json({ policy: updated });
}
