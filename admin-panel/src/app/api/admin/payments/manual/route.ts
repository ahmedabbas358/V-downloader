import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import {
  createManualPaymentRequest,
  ManualPaymentConflictError,
  reviewManualPaymentRequest,
} from "@/lib/store";

const CreateManualSchema = z.object({
  payerName: z.string().min(1).max(120),
  payerContact: z.string().min(1).max(160),
  installIdHash: z.string().max(128).optional(),
  methodLabel: z.string().min(1).max(100),
  referenceCode: z.string().min(1).max(100),
  productId: z.enum([
    "vdownloader_plus_monthly",
    "vdownloader_plus_yearly",
    "vdownloader_pro_monthly",
    "vdownloader_pro_yearly",
  ]),
  amountUsdCents: z.number().int().min(0).max(100_000_000),
  currency: z.string().min(3).max(6).default("USD"),
  notes: z.string().max(500).optional(),
});

const ReviewManualSchema = z.object({
  id: z.string().min(1),
  decision: z.enum(["APPROVE", "REJECT"]),
  rejectionReason: z.string().max(140).optional(),
});

export async function POST(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = CreateManualSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json({ error: "بيانات التحويل اليدوي غير صالحة" }, { status: 400 });
  }
  try {
    const created = await createManualPaymentRequest(
      parsed.data,
      guard.session.username,
      guard.ip
    );
    return NextResponse.json({ request: created }, { status: 201 });
  } catch (err) {
    if (err instanceof ManualPaymentConflictError) {
      return NextResponse.json({ error: err.message }, { status: 409 });
    }
    throw err;
  }
}

export async function PATCH(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = ReviewManualSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json({ error: "قرار المراجعة غير صالح" }, { status: 400 });
  }
  try {
    const reviewed = await reviewManualPaymentRequest(
      parsed.data.id,
      parsed.data.decision,
      guard.session.username,
      guard.ip,
      parsed.data.rejectionReason ?? ""
    );
    if (!reviewed) {
      return NextResponse.json({ error: "الطلب غير موجود" }, { status: 404 });
    }
    return NextResponse.json({ request: reviewed });
  } catch (err) {
    if (err instanceof ManualPaymentConflictError) {
      return NextResponse.json({ error: err.message }, { status: 409 });
    }
    throw err;
  }
}
