import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import { createCompGrant, listCompGrants } from "@/lib/store";

const CreateCompSchema = z.object({
  recipientName: z.string().min(1).max(120),
  recipientEmail: z.string().max(160).optional(),
  installIdHash: z.string().max(128).optional(),
  scope: z.enum(["ALL_PRO_FEATURES", "CUSTOM_FEATURES"]).default("ALL_PRO_FEATURES"),
  allowedFeatures: z
    .array(
      z.enum([
        "FULL_HD_1080",
        "ULTRA_HD_4K",
        "SMART_PLAYLIST_SYNC",
        "UNLIMITED_CONCURRENCY",
        "PRO_SUBTITLE_SUITE",
        "CINEMA_THEMES",
        "MEDIA_TRIMMER",
        "CUSTOM_COMMANDS",
      ])
    )
    .default([]),
  grantType: z.enum(["FOREVER_VIP", "TIME_LIMITED", "PROMO_TESTER"]).default("FOREVER_VIP"),
  durationDays: z.number().int().min(1).max(3650).nullable().optional(),
  reason: z.string().max(300).optional(),
});

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;
  const comps = await listCompGrants();
  return NextResponse.json({ comps });
}

export async function POST(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = CreateCompSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { error: "بيانات المنحة المجانية غير صالحة", issues: parsed.error.issues },
      { status: 400 }
    );
  }

  if (
    parsed.data.scope === "CUSTOM_FEATURES" &&
    parsed.data.allowedFeatures.length === 0
  ) {
    return NextResponse.json(
      { error: "يجب اختيار ميزة واحدة على الأقل عند تحديد نطاق الميزات المخصّصة" },
      { status: 400 }
    );
  }
  if (parsed.data.grantType !== "FOREVER_VIP" && !parsed.data.durationDays) {
    return NextResponse.json(
      { error: "يجب تحديد مدة الصلاحية بالأيام للمنح المؤقتة والتجريبية" },
      { status: 400 }
    );
  }

  const grant = await createCompGrant(parsed.data, guard.session.username, guard.ip);
  return NextResponse.json({ grant }, { status: 201 });
}
