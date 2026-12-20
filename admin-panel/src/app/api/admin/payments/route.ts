import { NextResponse } from "next/server";
import { z } from "zod";
import { requireAdmin } from "@/lib/adminGuard";
import {
  getMaskedPaymentProviders,
  listManualPayments,
  updatePaymentProviderConfig,
} from "@/lib/store";

const UpdateProviderSchema = z.object({
  provider: z.enum(["googlePlay", "appleStore", "stripe", "lemonSqueezy", "paddle", "manualLocal"]),
  config: z.record(z.unknown()),
});

export async function GET(request: Request) {
  const guard = await requireAdmin(request);
  if (!guard.ok) return guard.response;
  const [providers, manualPayments] = await Promise.all([
    getMaskedPaymentProviders(),
    listManualPayments(),
  ]);
  return NextResponse.json({ providers, manualPayments });
}

export async function PATCH(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = UpdateProviderSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json({ error: "بيانات بوابة الدفع غير صالحة" }, { status: 400 });
  }

  // Validate Google Service Account JSON syntax if provided
  if (
    parsed.data.provider === "googlePlay" &&
    typeof parsed.data.config.serviceAccountJson === "string" &&
    parsed.data.config.serviceAccountJson.trim()
  ) {
    try {
      const sa = JSON.parse(parsed.data.config.serviceAccountJson) as {
        client_email?: string;
        private_key?: string;
      };
      if (!sa.client_email || !sa.private_key) {
        return NextResponse.json(
          { error: "ملف Google Service Account JSON يجب أن يحتوي على client_email و private_key" },
          { status: 400 }
        );
      }
    } catch {
      return NextResponse.json(
        { error: "صيغة ملف Google Service Account JSON غير صالحة" },
        { status: 400 }
      );
    }
  }

  const providers = await updatePaymentProviderConfig(
    parsed.data.provider,
    parsed.data.config,
    guard.session.username,
    guard.ip
  );
  return NextResponse.json({ providers });
}
