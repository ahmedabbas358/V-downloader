import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import { getRemoteControlPolicy, updateRemoteControlPolicy } from "@/lib/store";

const PolicyPatchSchema = z.object({
  monetizationEnabled: z.boolean().optional(),
  googlePlayBillingEnabled: z.boolean().optional(),
  appleStoreBillingEnabled: z.boolean().optional(),
  showProUpgradeUi: z.boolean().optional(),
  directPaymentsEnabled: z.boolean().optional(),
  paymentPhase: z.enum(["DIRECT_LOCAL_ONLY", "DUAL_CHANNEL", "GOOGLE_PLAY_PRIMARY"]).optional(),
  requireEncryptedTransport: z.boolean().optional(),
  globalFreeMode: z.boolean().optional(),
  offlineGraceHours: z.number().int().min(1).max(720).optional(),
  maintenanceMode: z.boolean().optional(),
  maintenanceMessageAr: z.string().max(400).optional(),
  maintenanceMessageEn: z.string().max(400).optional(),
  minRequiredVersionCode: z.number().int().min(0).max(9999999).optional(),
  noticeMessageAr: z.string().max(400).optional(),
  noticeMessageEn: z.string().max(400).optional(),
  apiEndpoints: z
    .object({
      primaryUrl: z.string().max(300).optional(),
      mirrorUrls: z.array(z.string().max(300)).max(8).optional(),
    })
    .optional(),
  featureGates: z
    .object({
      FULL_HD_1080: z.boolean().optional(),
      ULTRA_HD_4K: z.boolean().optional(),
      SMART_PLAYLIST_SYNC: z.boolean().optional(),
      UNLIMITED_CONCURRENCY: z.boolean().optional(),
      PRO_SUBTITLE_SUITE: z.boolean().optional(),
      CINEMA_THEMES: z.boolean().optional(),
      MEDIA_TRIMMER: z.boolean().optional(),
      CUSTOM_COMMANDS: z.boolean().optional(),
    })
    .optional(),
  tierLimits: z
    .object({
      freeMaxVideoHeight: z.number().int().min(360).max(720).optional(),
      freeDailyDownloads: z.number().int().min(1).max(50).optional(),
      freeDailySubtitles: z.number().int().min(1).max(50).optional(),
      freeDailyPlaylistItems: z.number().int().min(1).max(50).optional(),
      freeDailyTrims: z.number().int().min(0).max(20).optional(),
      freeMaxConcurrency: z.number().int().min(1).max(2).optional(),
      plusMaxVideoHeight: z.number().int().min(720).max(1080).optional(),
      plusDailyDownloads: z.number().int().min(5).max(200).optional(),
      plusDailySubtitles: z.number().int().min(5).max(200).optional(),
      plusDailyPlaylistItems: z.number().int().min(10).max(300).optional(),
      plusDailyTrims: z.number().int().min(2).max(50).optional(),
      plusMaxConcurrency: z.number().int().min(1).max(5).optional(),
      proDailyDownloads: z.number().int().min(50).max(5000).optional(),
      proDailySubtitles: z.number().int().min(50).max(5000).optional(),
      proDailyPlaylistItems: z.number().int().min(100).max(5000).optional(),
      proDailyTrims: z.number().int().min(20).max(1000).optional(),
      proMaxConcurrency: z.number().int().min(2).max(10).optional(),
    })
    .optional(),
  pricingDisplay: z
    .object({
      plusMonthlyUsd: z.string().min(1).max(20).optional(),
      plusYearlyUsd: z.string().min(1).max(20).optional(),
      proMonthlyUsd: z.string().min(1).max(20).optional(),
      proYearlyUsd: z.string().min(1).max(20).optional(),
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

  const patch = parsed.data;
  const updated = await updateRemoteControlPolicy(
    patch as Parameters<typeof updateRemoteControlPolicy>[0],
    guard.session.username,
    guard.ip
  );

  return NextResponse.json({ policy: updated });
}
