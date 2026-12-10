import { NextResponse } from "next/server";
import { z } from "zod";
import {
  assertSameOrigin,
  attachSessionCookie,
  createSessionToken,
  verifyAdminCredentials,
  verifyTotpCode,
} from "@/lib/auth";
import { decryptSecret } from "@/lib/crypto";
import { checkRateLimit, extractClientIp, resetRateLimit } from "@/lib/rateLimit";
import { getAdminSecurityState, recordAuditEvent } from "@/lib/store";

const LoginSchema = z.object({
  username: z.string().min(1).max(64),
  password: z.string().min(1).max(256),
  totpCode: z.string().max(12).optional(),
});

export async function POST(request: Request) {
  if (!assertSameOrigin(request)) {
    return NextResponse.json({ error: "CSRF origin rejected" }, { status: 403 });
  }
  const ip = extractClientIp(request.headers);
  const rlKey = `admin-login:${ip}`;
  const rl = checkRateLimit(rlKey, 5, 15 * 60 * 1000);
  if (!rl.allowed) {
    return NextResponse.json(
      {
        error: `تم تجاوز عدد محاولات الدخول. يرجى المحاولة بعد ${rl.retryAfterSec} ثانية.`,
        retryAfterSec: rl.retryAfterSec,
      },
      { status: 429, headers: { "Retry-After": String(rl.retryAfterSec) } }
    );
  }

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return NextResponse.json({ error: "Invalid JSON payload" }, { status: 400 });
  }

  const parsed = LoginSchema.safeParse(body);
  if (!parsed.success) {
    return NextResponse.json({ error: "يرجى إدخال اسم المستخدم وكلمة المرور" }, { status: 400 });
  }

  try {
    const security = await getAdminSecurityState();
    const creds = verifyAdminCredentials(
      parsed.data.username,
      parsed.data.password,
      security.passwordHashOverride
    );
    if (!creds.ok) {
      await recordAuditEvent({
        actor: parsed.data.username,
        ipAddress: ip,
        action: "ADMIN_LOGIN_FAILED",
        targetType: "auth",
        targetId: "session",
        summary: `محاولة دخول فاشلة للحساب (${parsed.data.username})`,
      });
      return NextResponse.json(
        { error: "بيانات الدخول غير صحيحة" },
        { status: 401 }
      );
    }

    if (security.totpEnabled && security.totpSecretEnc) {
      const code = parsed.data.totpCode?.trim() || "";
      if (!code) {
        // Valid primary credentials; do not penalize rate-limit while asking for 2FA step
        resetRateLimit(rlKey);
        return NextResponse.json(
          { error: "أدخل رمز التحقق الثنائي (2FA) لإتمام الدخول", requiresTotp: true },
          { status: 401 }
        );
      }
      let secret = "";
      try {
        secret = decryptSecret(security.totpSecretEnc);
      } catch {
        return NextResponse.json(
          { error: "تعذر فك تشفير مفتاح 2FA؛ يرجى التحقق من ADMIN_MASTER_ENCRYPTION_KEY" },
          { status: 500 }
        );
      }
      if (!verifyTotpCode(secret, code)) {
        await recordAuditEvent({
          actor: parsed.data.username.trim(),
          ipAddress: ip,
          action: "ADMIN_TOTP_FAILED",
          targetType: "auth",
          targetId: "totp",
          summary: `رمز تحقق ثنائي خاطئ للحساب (${parsed.data.username.trim()})`,
        });
        return NextResponse.json(
          { error: "رمز التحقق الثنائي غير صحيح", requiresTotp: true },
          { status: 401 }
        );
      }
    }

    resetRateLimit(rlKey);
    const token = createSessionToken(parsed.data.username.trim(), security.sessionEpoch);
    await recordAuditEvent({
      actor: parsed.data.username.trim(),
      ipAddress: ip,
      action: "ADMIN_LOGIN_SUCCESS",
      targetType: "auth",
      targetId: "session",
      summary: `تسجيل دخول ناجح للمشرف (${parsed.data.username.trim()})`,
    });

    const res = NextResponse.json({
      ok: true,
      username: parsed.data.username.trim(),
      totpEnabled: security.totpEnabled,
    });
    attachSessionCookie(res, token);
    return res;
  } catch (err) {
    console.error("Admin login internal error:", err);
    return NextResponse.json(
      { error: "تعذر الوصول إلى خزينة الأمان السحابية. يرجى إعادة المحاولة." },
      { status: 500 }
    );
  }
}
