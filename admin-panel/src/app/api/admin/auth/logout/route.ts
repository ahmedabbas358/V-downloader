import { NextResponse } from "next/server";
import { assertSameOrigin, clearSessionCookie } from "@/lib/auth";
import { requireAdmin } from "@/lib/adminGuard";
import { recordAuditEvent, updateAdminSecurityState } from "@/lib/store";

export async function POST(request: Request) {
  if (!assertSameOrigin(request)) {
    return NextResponse.json({ error: "CSRF origin rejected" }, { status: 403 });
  }
  const guard = await requireAdmin(request, { requireSameOrigin: true });
  let revokeAll = false;
  try {
    const body = (await request.json()) as { allSessions?: boolean };
    revokeAll = Boolean(body?.allSessions);
  } catch {
    // empty body is fine
  }

  if (guard.ok) {
    if (revokeAll) {
      await updateAdminSecurityState(
        (cur) => ({ ...cur, sessionEpoch: cur.sessionEpoch + 1 }),
        {
          actor: guard.session.username,
          ipAddress: guard.ip,
          action: "ADMIN_SESSIONS_REVOKED",
          targetType: "auth",
          targetId: "all",
          summary: "إنهاء وإبطال جميع جلسات المشرف النشطة",
        }
      );
    } else {
      await recordAuditEvent({
        actor: guard.session.username,
        ipAddress: guard.ip,
        action: "ADMIN_LOGOUT",
        targetType: "auth",
        targetId: "session",
        summary: `تسجيل خروج المشرف (${guard.session.username})`,
      });
    }
  }

  const res = NextResponse.json({ ok: true });
  clearSessionCookie(res);
  return res;
}
