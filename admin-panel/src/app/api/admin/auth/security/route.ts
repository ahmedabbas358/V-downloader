import { NextResponse } from "next/server";
import { z } from "zod";
import {
  attachSessionCookie,
  buildTotpOtpAuthUri,
  createSessionToken,
  generateTotpSecret,
  hashPassword,
  verifyTotpCode,
} from "@/lib/auth";
import { encryptSecret } from "@/lib/crypto";
import { requireAdmin } from "@/lib/adminGuard";
import { updateAdminSecurityState } from "@/lib/store";

const SecurityActionSchema = z.discriminatedUnion("action", [
  z.object({ action: z.literal("GENERATE_TOTP") }),
  z.object({
    action: z.literal("ENABLE_TOTP"),
    secret: z.string().min(16),
    code: z.string().regex(/^\d{6}$/),
  }),
  z.object({ action: z.literal("DISABLE_TOTP") }),
  z.object({
    action: z.literal("CHANGE_PASSWORD"),
    newPassword: z.string().min(12).max(128),
  }),
]);

export async function POST(request: Request) {
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  if (!guard.ok) return guard.response;

  const parsed = SecurityActionSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return NextResponse.json(
      { error: "بيانات الأمان غير صالحة (كلمة المرور يجب أن تكون 12 حرفاً على الأقل)" },
      { status: 400 }
    );
  }

  const data = parsed.data;
  if (data.action === "GENERATE_TOTP") {
    const secret = generateTotpSecret();
    return NextResponse.json({
      secret,
      otpAuthUri: buildTotpOtpAuthUri(secret, guard.session.username),
    });
  }

  if (data.action === "ENABLE_TOTP") {
    if (!verifyTotpCode(data.secret, data.code)) {
      return NextResponse.json({ error: "رمز التحقق المكون من 6 أرقام غير مطابق" }, { status: 400 });
    }
    await updateAdminSecurityState(
      (cur) => ({
        ...cur,
        totpEnabled: true,
        totpSecretEnc: encryptSecret(data.secret),
      }),
      {
        actor: guard.session.username,
        ipAddress: guard.ip,
        action: "TOTP_ENABLED",
        targetType: "security",
        targetId: "totp",
        summary: "تفعيل المصادقة الثنائية (2FA TOTP) لحساب المشرف",
      }
    );
    return NextResponse.json({ ok: true, totpEnabled: true });
  }

  if (data.action === "DISABLE_TOTP") {
    await updateAdminSecurityState(
      (cur) => ({ ...cur, totpEnabled: false, totpSecretEnc: "" }),
      {
        actor: guard.session.username,
        ipAddress: guard.ip,
        action: "TOTP_DISABLED",
        targetType: "security",
        targetId: "totp",
        summary: "تعطيل المصادقة الثنائية (2FA TOTP)",
      }
    );
    return NextResponse.json({ ok: true, totpEnabled: false });
  }

  // CHANGE_PASSWORD rotates session epoch & refreshes current cookie seamlessly
  const newHash = hashPassword(data.newPassword);
  const updated = await updateAdminSecurityState(
    (cur) => ({
      ...cur,
      passwordHashOverride: newHash,
      sessionEpoch: cur.sessionEpoch + 1,
    }),
    {
      actor: guard.session.username,
      ipAddress: guard.ip,
      action: "ADMIN_PASSWORD_CHANGED",
      targetType: "security",
      targetId: "password",
      summary: "تغيير كلمة مرور المشرف وتدوير جميع الجلسات",
    }
  );
  const res = NextResponse.json({ ok: true });
  attachSessionCookie(res, createSessionToken(guard.session.username, updated.sessionEpoch));
  return res;
}
