import { NextResponse } from "next/server";
import { assertSameOrigin, getActiveAdminSession, type AdminSession } from "./auth";
import { extractClientIp } from "./rateLimit";
import { getAdminSecurityState } from "./store";

export type AdminGuardResult =
  | { ok: true; session: AdminSession; ip: string }
  | { ok: false; response: NextResponse };

export async function requireAdmin(
  request: Request,
  options: { requireSameOrigin?: boolean } = {}
): Promise<AdminGuardResult> {
  const ip = extractClientIp(request.headers);
  if (options.requireSameOrigin && !assertSameOrigin(request)) {
    return {
      ok: false,
      response: NextResponse.json({ error: "CSRF origin check failed" }, { status: 403 }),
    };
  }
  const security = await getAdminSecurityState();
  const session = await getActiveAdminSession(security.sessionEpoch);
  if (!session) {
    return {
      ok: false,
      response: NextResponse.json({ error: "Authentication required" }, { status: 401 }),
    };
  }
  return { ok: true, session, ip };
}
